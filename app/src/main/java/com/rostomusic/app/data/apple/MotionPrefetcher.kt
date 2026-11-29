package com.rostomusic.app.data.apple

import android.content.Context
import android.os.BatteryManager
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.rostomusic.app.data.db.Song
import com.rostomusic.app.data.repo.LibraryRepository
import com.rostomusic.app.data.settings.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Once animated covers are on, every album and artist of the library is looked up on Apple Music in
 * the background, and each animation (with its first-frame picture and the artist's photo) is saved
 * on the phone. A page or the player then shows them at once, without the network. It runs again
 * after each scan (only what is new costs anything), follows "Wi-Fi only", waits while the battery is
 * low, and picks up where it stopped.
 */
@Singleton
class MotionPrefetcher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val library: LibraryRepository,
    private val settings: SettingsStore,
    private val motion: MotionArtwork,
    private val apple: AppleMusic,
) {
    /** Where the background download stands. */
    data class Progress(
        val running: Boolean = false,
        val done: Int = 0,
        val total: Int = 0,
        /** Albums and artists that have an animation. */
        val animated: Int = 0,
        val waiting: Waiting? = null,
        val stopped: Boolean = false,
    )

    enum class Waiting { WIFI, NETWORK, BATTERY }

    /** One saved animation (album or artist) or picture, for the "Animations enregistrées" page. */
    data class Saved(val artist: Boolean, val name: String, val sub: String, val albumId: Long, val preview: String?, val photo: String?, val bytes: Long)

    private val indexFile = java.io.File(context.filesDir, "motion_index.json")
    private val _saved = MutableStateFlow(readIndex())
    val saved: StateFlow<List<Saved>> = _saved

    private fun readIndex(): List<Saved> = runCatching {
        val a = org.json.JSONArray(indexFile.readText())
        List(a.length()) { i ->
            val o = a.getJSONObject(i)
            Saved(o.optBoolean("artist"), o.optString("name"), o.optString("sub"), o.optLong("album"),
                o.optString("preview").ifEmpty { null }, o.optString("photo").ifEmpty { null }, o.optLong("bytes"))
        }
    }.getOrDefault(emptyList())

    private fun remember(item: Saved) {
        _saved.update { list -> list.filterNot { it.artist == item.artist && it.name == item.name && it.sub == item.sub } + item }
        val a = org.json.JSONArray()
        _saved.value.forEach {
            a.put(org.json.JSONObject().put("artist", it.artist).put("name", it.name).put("sub", it.sub).put("album", it.albumId)
                .put("preview", it.preview.orEmpty()).put("photo", it.photo.orEmpty()).put("bytes", it.bytes))
        }
        runCatching { indexFile.writeText(a.toString()) }
    }

    /** After "Vider": nothing is listed any more (each pass lists again what it saves). */
    fun forget() {
        _saved.value = emptyList()
        indexFile.delete()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _progress = MutableStateFlow(Progress())
    val progress: StateFlow<Progress> = _progress
    private val stopped = MutableStateFlow(false)
    private var started = false

    @OptIn(FlowPreview::class)
    fun start() {
        if (started) return
        started = true
        scope.launch {
            settings.flow.map { it.motionCacheMb }.distinctUntilChanged().collect { motion.setLimitMb(it) }
        }
        scope.launch {
            combine(
                settings.flow.map { it.motionArtwork }.distinctUntilChanged(),
                // A scan that changes the albums or artists starts a new pass.
                library.songs.map { songs -> songs.map { it.album to it.albumArtist.ifBlank { it.artist } }.toSet() }.distinctUntilChanged().debounce(3_000),
                stopped,
            ) { on, _, stop -> on to stop }
                .collectLatest { (on, stop) ->
                    if (!on) { _progress.value = Progress(); return@collectLatest }
                    if (stop) { _progress.update { it.copy(running = false, waiting = null, stopped = true) }; return@collectLatest }
                    run()
                }
        }
    }

    /** Stops the download until [resume] (or the next start of the app). */
    fun stop() { stopped.value = true }

    fun resume() { stopped.value = false }

    /**
     * 1.13.2 saved some videos with every variant (300 MB and more): once, those are removed so the
     * next pass saves them again in their single light variant. The others stay.
     */
    private suspend fun dropGiants() {
        val flag = java.io.File(context.filesDir, "motion_giants_v1")
        if (flag.exists()) return
        for (s in _saved.value.filter { it.bytes > 50L shl 20 }) {
            val v = if (s.artist) apple.peekArtistVideo(s.name) else apple.peekAlbumVideo(s.name, s.sub, s.sub)
            v?.let { motion.remove(it.url) }
            remember(s.copy(bytes = 0))
            com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "« ${s.name} » : version géante (${s.bytes shr 20} Mo) effacée")
        }
        runCatching { flag.createNewFile() }
    }

    private suspend fun run() {
        dropGiants()
        val songs = library.songs.value
        // One song per album stands for it (the album's lookup uses its tags).
        val albums: List<Song> = songs.filter { it.album.isNotBlank() }
            .groupBy { it.album.lowercase() + "|" + it.albumArtist.ifBlank { it.artist }.lowercase() }
            .values.map { group -> group.minWith(compareBy({ it.disc }, { it.track })) }
        val artists = library.artists.value.map { it.name }.filter { it.isNotBlank() }.distinct()
        _progress.value = Progress(running = true, total = albums.size + artists.size)
        for (song in albums) {
            ready()
            val t = System.currentTimeMillis()
            val video = runCatching { motion.album(song) }.getOrNull()
            pace(t)
            save(video)?.let { remember(Saved(false, song.album, song.albumArtist.ifBlank { song.artist }, song.albumId, video?.preview, null, it)) }
            step(video != null)
        }
        for (name in artists) {
            ready()
            val t = System.currentTimeMillis()
            val video = runCatching { motion.artist(name) }.getOrNull()
            pace(t)
            val photo = apple.peekArtistPhoto(name)
            val bytes = save(video)
            if (bytes != null || photo != null) remember(Saved(true, name, "", 0, video?.preview, photo, bytes ?: 0))
            if (photo != null) runCatching { context.imageLoader.execute(ImageRequest.Builder(context).data(photo).memoryCachePolicy(CachePolicy.DISABLED).build()) }
            step(video != null)
        }
        _progress.update { it.copy(running = false, waiting = null) }
    }

    /** Waits between lookups that went to Apple (an answer saved on the phone comes back at once). */
    private suspend fun pace(startedAt: Long) {
        if (System.currentTimeMillis() - startedAt > 80) delay(PACE_MS)
    }

    private fun step(animated: Boolean) = _progress.update { it.copy(done = it.done + 1, animated = it.animated + if (animated) 1 else 0) }

    /** The video and its first-frame picture, on the phone. A failure is retried on the next pass. */
    /** The size the video takes on the phone, or null when there is none or it could not be saved. */
    private suspend fun save(video: MotionVideo?): Long? {
        if (video == null) return null
        video.preview?.let { url ->
            val request = ImageRequest.Builder(context).data(url).memoryCachePolicy(CachePolicy.DISABLED).build()
            runCatching { context.imageLoader.execute(request) }
        }
        // Saved on an earlier pass: nothing to fetch, nothing to write in the journal.
        val known = _saved.value.firstOrNull { it.preview == video.preview && it.bytes > 0 }?.bytes
        // Saved as one MP4 already; a stream saved before the MP4 files is copied into one below.
        if (known != null && motion.hasMp4(video)) return known
        val before = motion.usedBytes()
        val ok = runCatching { motion.download(video) }.isSuccess
        return if (ok) motion.mp4Size(video) ?: (motion.usedBytes() - before).takeIf { it > 0 } ?: known ?: 0 else null
    }

    /** Waits for an allowed network and enough battery. */
    private suspend fun ready() {
        while (true) {
            val s = settings.flow.first()
            val waiting = when {
                !motion.online(false) -> Waiting.NETWORK
                !motion.online(s.motionWifiOnly) -> Waiting.WIFI
                batteryLow() -> Waiting.BATTERY
                else -> null
            }
            _progress.update { it.copy(waiting = waiting) }
            if (waiting == null) return
            delay(30_000)
        }
    }

    private fun batteryLow(): Boolean {
        val bm = context.getSystemService(BatteryManager::class.java) ?: return false
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return level in 0 until 15 && !bm.isCharging
    }

    private companion object {
        // About one album or artist per second and a half: Apple refuses bursts, and a refusal
        // would leave covers without their animation until the next try.
        const val PACE_MS = 1_500L
    }
}
