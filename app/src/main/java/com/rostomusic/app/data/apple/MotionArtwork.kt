package com.rostomusic.app.data.apple

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.SimpleCache
import com.rostomusic.app.data.settings.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Where animated covers and banners come from: the user's own `cover.mp4` next to the album's songs
 * first, then Apple Music. Videos are kept in a disk cache once played, so a cover seen once plays
 * again without the network.
 */
@OptIn(UnstableApi::class)
@Singleton
class MotionArtwork @Inject constructor(
    @ApplicationContext private val context: Context,
    private val apple: AppleMusic,
    private val settings: SettingsStore,
    private val tags: com.rostomusic.app.data.tags.TagEditor,
) {
    /** Room chosen in the settings; the least recently shown videos go first when it is full. */
    private val evictor = AdjustableEvictor(1000L shl 20)

    /** Videos being saved right now (see [download] and [saveSoon]). */
    private val saving: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    private val gate = kotlinx.coroutines.sync.Semaphore(2)
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    /**
     * Animated covers kept on the phone (app files, so Android does not clear them on its own),
     * downloaded ahead by [MotionPrefetcher] or kept once played.
     */
    val cache: SimpleCache by lazy {
        // 1.12.0 and before kept 200 MB in the cache folder, which Android may empty: dropped once.
        File(context.cacheDir, "motion").takeIf { it.exists() }?.deleteRecursively()
        SimpleCache(File(context.filesDir, "motion"), evictor, StandaloneDatabaseProvider(context))
    }

    /** For each saved video, the variant saved (played as is, so nothing is fetched again). */
    private val variants = context.getSharedPreferences("motion_variants_avc", Context.MODE_PRIVATE).also {
        // 1.12.1 to 1.12.4 saved HEVC variants, which some phones cannot decode at this size: forgotten.
        context.deleteSharedPreferences("motion_variants")
    }

    /** Variants that stalled once for a video ("3,5"): never saved again for it. */
    private val badVariants = context.getSharedPreferences("motion_bad_variants", Context.MODE_PRIVATE)

    /** Saved covers as one MP4 file each (see [toMp4]); its date tells which was shown last. */
    private val mp4Dir: File by lazy { File(context.filesDir, "motion-mp4").apply { mkdirs() } }
    private fun mp4(url: String) = File(mp4Dir, java.security.MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) } + ".mp4")
    private fun mp4Bytes(): Long = mp4Dir.listFiles()?.sumOf { it.length() } ?: 0L
    private val converting = kotlinx.coroutines.sync.Mutex()
    /** Failed to convert since the app started: not tried again before the next start. */
    private val mp4Failed: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** Size of [video]'s MP4 file, or null without one. */
    fun mp4Size(video: MotionVideo): Long? = if (hasMp4(video)) mp4(video.url).length() else null

    /** True once [video] is kept as an MP4 file. */
    fun hasMp4(video: MotionVideo): Boolean = video.url.startsWith("http") && mp4(video.url).exists()

    /** What to play for [video]: its MP4 file when there is one, else only its saved variant, else the whole stream. */
    fun mediaItem(video: MotionVideo): androidx.media3.common.MediaItem {
        if (video.url.startsWith("http")) mp4(video.url).takeIf { it.exists() }?.let { f ->
            f.setLastModified(System.currentTimeMillis())
            return androidx.media3.common.MediaItem.fromUri(Uri.fromFile(f))
        }
        val b = androidx.media3.common.MediaItem.Builder().setUri(video.url)
        variants.getInt(video.url, -1).takeIf { it >= 0 }?.let { b.setStreamKeys(streamKeys(it)) }
        return b.build()
    }

    /** Already on the phone: its playlist is in the cache and its variant is known. */
    fun isSaved(video: MotionVideo): Boolean = hasMp4(video) || variants.contains(video.url) && cache.getCachedSpans(video.url).isNotEmpty()

    /** Removes a video, its MP4 file and every variant of it from the phone. */
    suspend fun remove(url: String) = withContext(Dispatchers.IO) {
        dropStream(url)
        mp4(url).delete()
        variants.edit().remove(url).apply()
    }

    /** The stream's playlists and segments only (the MP4 and the variant choice stay). */
    private fun dropStream(url: String) {
        runCatching { androidx.media3.exoplayer.hls.offline.HlsDownloader(androidx.media3.common.MediaItem.fromUri(url), dataSource).remove() }
    }

    private fun streamKeys(i: Int) = listOf(androidx.media3.common.StreamKey(androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist.GROUP_INDEX_VARIANT, i))

    /** Sets the room for videos (0: no limit); videos beyond it are dropped, oldest first. */
    fun setLimitMb(mb: Int) {
        evictor.limit = if (mb <= 0) Long.MAX_VALUE else mb.toLong() shl 20
        evictor.trim(cache)
        trimMp4()
    }

    /** MP4 files beyond the room left by the cache go, the least recently shown first. */
    private fun trimMp4() {
        val files = mp4Dir.listFiles()?.filter { it.extension == "mp4" }?.sortedBy { it.lastModified() } ?: return
        var total = usedBytes()
        for (f in files) {
            if (total <= evictor.limit) break
            total -= f.length()
            f.delete()
        }
    }

    /** Space the videos take on the phone (stream cache and MP4 files). */
    fun usedBytes(): Long = runCatching { cache.cacheSpace }.getOrDefault(0L) + mp4Bytes()

    /** Deletes every saved video (they are downloaded again when needed). */
    suspend fun clear() = withContext(Dispatchers.IO) {
        for (key in cache.keys.toList()) runCatching { cache.removeResource(key) }
        mp4Dir.listFiles()?.forEach { it.delete() }
        variants.edit().clear().apply()
    }

    /**
     * Saves [video] on the phone in the one quality the covers play in (see [pickVariant]), so it then
     * plays without the network. Already saved parts are skipped. Throws on network failure.
     */
    suspend fun download(video: MotionVideo) = withContext(Dispatchers.IO) {
        if (!video.url.startsWith("http")) return@withContext
        // One download per video at a time: its first showing and the background pass may ask together.
        if (!saving.add(video.url)) return@withContext
        try {
            if (!hasMp4(video) && video.url !in mp4Failed) {
                fetch(video)
                toMp4(video)
            } else if (!isSaved(video)) fetch(video)
        } finally {
            saving.remove(video.url)
        }
    }

    /**
     * Copies the saved variant of [video] into one MP4 file (no re-encoding), then drops its stream from the
     * cache. On any failure the stream stays as it was and plays as before.
     */
    @OptIn(UnstableApi::class)
    private suspend fun toMp4(video: MotionVideo) = converting.withLock {
        val out = mp4(video.url)
        if (out.exists() || video.url in mp4Failed) return@withLock
        val part = File(out.path + ".part").apply { delete() }
        val short = video.url.substringAfterLast('/').take(40)
        val error: String? = try {
            kotlinx.coroutines.withTimeout(120_000) {
                withContext(Dispatchers.Main) {
                    kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                        val transformer = androidx.media3.transformer.Transformer.Builder(context)
                            .setAssetLoaderFactory(
                                androidx.media3.transformer.DefaultAssetLoaderFactory(
                                    context, androidx.media3.transformer.DefaultDecoderFactory(context), androidx.media3.common.util.Clock.DEFAULT,
                                    androidx.media3.exoplayer.source.DefaultMediaSourceFactory(dataSource), androidx.media3.datasource.DataSourceBitmapLoader(context),
                                ),
                            )
                            .addListener(object : androidx.media3.transformer.Transformer.Listener {
                                override fun onCompleted(composition: androidx.media3.transformer.Composition, result: androidx.media3.transformer.ExportResult) {
                                    if (cont.isActive) cont.resumeWith(Result.success(null))
                                }
                                override fun onError(composition: androidx.media3.transformer.Composition, result: androidx.media3.transformer.ExportResult, exception: androidx.media3.transformer.ExportException) {
                                    if (cont.isActive) cont.resumeWith(Result.success(exception.errorCodeName))
                                }
                            })
                            .build()
                        val item = androidx.media3.transformer.EditedMediaItem.Builder(mediaItem(video)).setRemoveAudio(true).build()
                        transformer.start(item, part.path)
                        cont.invokeOnCancellation { android.os.Handler(android.os.Looper.getMainLooper()).post { transformer.cancel() } }
                    }
                }
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            "délai dépassé"
        } catch (e: kotlinx.coroutines.CancellationException) {
            part.delete()
            throw e
        } catch (e: Exception) {
            e.message ?: e.javaClass.simpleName
        }
        if (error == null && part.length() > 0 && part.renameTo(out)) {
            dropStream(video.url)
            com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "$short : enregistrée en MP4 (${out.length() / 1024} Ko)")
            trimMp4()
        } else {
            part.delete()
            mp4Failed += video.url
            com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "$short : conversion MP4 échouée (${error ?: "fichier vide"}), le flux enregistré reste")
        }
    }

    /**
     * Saves [video] in the background the first time a page or the player shows it, so it plays from the
     * phone afterwards (offline too), without waiting for the background pass over the whole library.
     * Follows "Wi-Fi only"; a failure is tried again the next time the video is shown.
     */
    fun saveSoon(video: MotionVideo) {
        if (!video.url.startsWith("http") || video.url in saving) return
        scope.launch {
            // Two at a time: a grid of covers would otherwise start a download per tile at once.
            gate.withPermit {
                // Its saved copy stalled while Apple's stream played: dropped, then saved again below.
                if (MotionHealth.badCopy.remove(video.url) && isSaved(video)) {
                    // Its variant is not saved again: the next save picks another one.
                    val bad = variants.getInt(video.url, -1)
                    if (bad >= 0) badVariants.edit().putString(video.url, (badVariants.getString(video.url, "").orEmpty().split(',').filter { it.isNotEmpty() } + "$bad").distinct().joinToString(",")).apply()
                    com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "${video.url.substringAfterLast('/').take(40)} : copie du téléphone abîmée (variante $bad), supprimée")
                    remove(video.url)
                }
                // Not saved yet, or saved as a stream before the MP4 files: saved, then copied into one.
                if (!hasMp4(video) && online(settings.flow.first().motionWifiOnly)) runCatching { download(video) }
            }
        }
    }

    private suspend fun fetch(video: MotionVideo) {
        val uri = Uri.parse(video.url)
        val master = dataSource.createDataSource().let { ds ->
            val spec = androidx.media3.datasource.DataSpec(uri)
            try {
                androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser().parse(uri, androidx.media3.datasource.DataSourceInputStream(ds, spec))
            } finally {
                ds.close()
            }
        }
        val item = androidx.media3.common.MediaItem.Builder().setUri(uri)
        (master as? androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist)?.let { m ->
            val bad = badVariants.getString(video.url, "").orEmpty().split(',').mapNotNull { it.toIntOrNull() }.toSet()
            val allowed = m.variants.indices.filter { it !in bad }
            pickVariant(allowed.map { m.variants[it].format.let { f -> Triple(f.width, f.height, f.bitrate) to f.codecs } }, hevc = false)?.let { allowed[it] }?.let { i ->
                item.setStreamKeys(streamKeys(i))
                // The cover then plays this very variant, the one on the phone.
                variants.edit().putInt(video.url, i).apply()
            }
        }
        val downloader = androidx.media3.exoplayer.hls.offline.HlsDownloader(item.build(), dataSource)
        val short = video.url.substringAfterLast('/').take(40)
        com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "Téléchargement $short (variante ${variants.getInt(video.url, -1)})")
        try {
            kotlinx.coroutines.runInterruptible { downloader.download(null) }
            com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "Enregistrée $short")
        } catch (e: Exception) {
            if (e !is kotlinx.coroutines.CancellationException) com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "Échec $short : ${e.message ?: e.javaClass.simpleName}")
            throw e
        } finally {
            downloader.cancel()
        }
    }

    /** Reads through [cache]; HLS playlists and segments alike. */
    val dataSource: CacheDataSource.Factory by lazy {
        CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(DefaultDataSource.Factory(context))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /**
     * The animated cover of [song]'s album, or null (turned off, none found, or mobile data with
     * "Wi-Fi only"). Found by the file's UPC or ISRC when it has them, else by names, else from the song.
     */
    suspend fun album(song: com.rostomusic.app.data.db.Song): MotionVideo? {
        val s = settings.flow.first()
        if (!s.motionArtwork || song.album.isBlank()) return null
        local(song.path)?.let { return it }
        if (!online(s.motionWifiOnly)) return null
        val (isrc, upc) = runCatching { tags.readIds(song) }.getOrDefault("" to "")
        return apple.albumVideo(AppleQuery(song.album, song.albumArtist, song.artist, song.title, song.duration, isrc, upc))
    }

    /** Fetches and caches the album's video ahead (after "Compléter les infos"), so it is ready when shown. */
    suspend fun prefetch(song: com.rostomusic.app.data.db.Song) { runCatching { album(song) } }

    /** The artist's animated banner, or null. */
    suspend fun artist(name: String): MotionVideo? {
        val s = settings.flow.first()
        if (!s.motionArtwork || name.isBlank() || !online(s.motionWifiOnly)) return null
        return apple.artist(name)?.video
    }

    /** The album's animated cover saved on the phone (or the user's cover.mp4 is not checked here): instant. */
    fun peekAlbum(song: com.rostomusic.app.data.db.Song): MotionVideo? = apple.peekAlbumVideo(song.album, song.albumArtist, song.artist)

    /** The artist's moving portrait saved on the phone: instant. */
    fun peekArtist(name: String): MotionVideo? = apple.peekArtistVideo(name)

    /** The saved animation behind an entry of the "Animations enregistrées" page. */
    fun savedVideo(item: MotionPrefetcher.Saved): MotionVideo? =
        if (item.artist) apple.peekArtistVideo(item.name) else apple.peekAlbumVideo(item.name, item.sub, item.sub)

    /** Apple's photo of the artist when already saved on the phone. */
    fun peekArtistPhoto(name: String): String? = apple.peekArtistPhoto(name)

    /** True when the user turned animated covers on (the artist banner then uses Apple's photo). */
    suspend fun enabled(): Boolean = settings.flow.first().motionArtwork

    /** The user's own `cover.mp4` in the album's folder, when the app may read it. */
    private suspend fun local(songPath: String?): MotionVideo? = withContext(Dispatchers.IO) {
        val folder = songPath?.let { File(it).parentFile } ?: return@withContext null
        val file = File(folder, "cover.mp4").takeIf { runCatching { it.isFile && it.canRead() }.getOrDefault(false) }
            ?: return@withContext null
        val aspect = runCatching {
            val r = android.media.MediaMetadataRetriever()
            try {
                r.setDataSource(file.path)
                val w = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toFloat() ?: 0f
                val h = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toFloat() ?: 0f
                val rot = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                if (w > 0 && h > 0) (if (rot % 180 == 0) w / h else h / w) else 1f
            } finally {
                r.release()
            }
        }.getOrDefault(1f)
        MotionVideo(Uri.fromFile(file).toString(), aspect)
    }

    /** True when the network may be used: any network, or only an unmetered one (Wi-Fi) when asked. */
    fun online(wifiOnly: Boolean): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        return !wifiOnly || caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}

/** The largest side of the animation saved ahead: a phone screen's width in a 3:4 cover. */
const val MOTION_MAX_SIDE = 1440

/**
 * What went wrong with each video since the app started (kept for the session only), so leaving a page
 * and coming back does not start from zero: see MotionVideoView.
 */
object MotionHealth {
    /** Milliseconds spent on screen without a first frame, per video ("url|plain" for the second try). */
    val waited: MutableMap<String, Long> = java.util.concurrent.ConcurrentHashMap()
    /** Stalled with its saved variant: shown straight away without it. */
    val direct: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    /** Played without its saved variant after stalling with it: the saved copy is redone (see [MotionArtwork.saveSoon]). */
    val badCopy: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    /** Failed both ways: the still is kept until the app starts again. */
    val broken: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
}

/** Bitrates kept for the saved animation: below, Apple's oddly light entries; above, needless weight. */
private const val MIN_BITRATE = 1_000_000
private const val MAX_BITRATE = 5_000_000

/**
 * The variant saved ahead: HEVC when the phone decodes it (lighter), else H.264; no side over
 * [MOTION_MAX_SIDE]; the largest picture within a 1 to 5 Mbit/s budget, at its lightest bitrate.
 * About 10 MB for a one-minute loop. Each entry is (width, height, bitrate) to codecs.
 */
fun pickVariant(variants: List<Pair<Triple<Int, Int, Int>, String?>>, hevc: Boolean = false): Int? {
    if (variants.isEmpty()) return null
    fun codec(i: Int, name: String) = variants[i].second?.contains(name) == true
    val family = listOfNotNull(if (hevc) "hvc1" else null, "avc1")
        .map { name -> variants.indices.filter { codec(it, name) } }.firstOrNull { it.isNotEmpty() } ?: variants.indices.toList()
    fun size(i: Int) = variants[i].first.let { (w, h, _) -> w.toLong() * h }
    fun rate(i: Int) = variants[i].first.third
    val fits = family.filter { variants[it].first.let { (w, h, _) -> w <= MOTION_MAX_SIDE && h <= MOTION_MAX_SIDE } }
    val budget = fits.filter { rate(it) in MIN_BITRATE..MAX_BITRATE }
    val pool = budget.ifEmpty { fits }
    if (pool.isEmpty()) return family.minByOrNull { variants[it].first.let { (w, h, _) -> maxOf(w, h) } }
    val biggest = pool.maxOf { size(it) }
    return pool.filter { size(it) == biggest }.minBy { rate(it) }
}

/** True when the phone has an HEVC video decoder. */
internal val hevcSupported: Boolean by lazy {
    runCatching {
        android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
            !info.isEncoder && info.supportedTypes.any { it.equals("video/hevc", ignoreCase = true) }
        }
    }.getOrDefault(false)
}

/** Least recently used first, within a limit that the settings can change while the app runs. */
@OptIn(UnstableApi::class)
internal class AdjustableEvictor(@Volatile var limit: Long) : androidx.media3.datasource.cache.CacheEvictor {
    private val spans = java.util.TreeSet<androidx.media3.datasource.cache.CacheSpan>(
        compareBy<androidx.media3.datasource.cache.CacheSpan>({ it.lastTouchTimestamp }, { it.key }, { it.position }),
    )
    private var size = 0L

    override fun requiresCacheSpanTouches() = true
    override fun onCacheInitialized() = Unit
    override fun onStartFile(cache: androidx.media3.datasource.cache.Cache, key: String, position: Long, length: Long) {
        if (length != androidx.media3.common.C.LENGTH_UNSET.toLong()) evict(cache, length)
    }
    @Synchronized override fun onSpanAdded(cache: androidx.media3.datasource.cache.Cache, span: androidx.media3.datasource.cache.CacheSpan) {
        spans.add(span); size += span.length; evict(cache, 0)
    }
    @Synchronized override fun onSpanRemoved(cache: androidx.media3.datasource.cache.Cache, span: androidx.media3.datasource.cache.CacheSpan) {
        if (spans.remove(span)) size -= span.length
    }
    override fun onSpanTouched(cache: androidx.media3.datasource.cache.Cache, oldSpan: androidx.media3.datasource.cache.CacheSpan, newSpan: androidx.media3.datasource.cache.CacheSpan) {
        onSpanRemoved(cache, oldSpan); onSpanAdded(cache, newSpan)
    }
    fun trim(cache: androidx.media3.datasource.cache.Cache) = evict(cache, 0)

    @Synchronized private fun evict(cache: androidx.media3.datasource.cache.Cache, needed: Long) {
        while (size + needed > limit && spans.isNotEmpty()) {
            val oldest = spans.first()
            runCatching { cache.removeSpan(oldest) }
            // Never loop on a span the cache did not report as removed.
            if (spans.remove(oldest)) size -= oldest.length
        }
    }
}
