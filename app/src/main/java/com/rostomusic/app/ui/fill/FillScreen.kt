package com.rostomusic.app.ui.fill

import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.itemsIndexed
import com.rostomusic.app.core.design.RIcon
import androidx.compose.ui.semantics.role
import androidx.compose.foundation.selection.selectableGroup
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.rostomusic.app.R
import com.rostomusic.app.core.design.CoverArt
import com.rostomusic.app.core.design.IconBtn
import com.rostomusic.app.core.design.PrimaryButton
import com.rostomusic.app.core.design.RostoLoading
import com.rostomusic.app.core.design.RostoSheet
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.SecondaryButton
import com.rostomusic.app.ui.common.SheetTitle
import com.rostomusic.app.core.design.Space
import com.rostomusic.app.core.design.TopBar
import com.rostomusic.app.data.apple.AppleAlbum
import com.rostomusic.app.data.apple.AppleMusic
import com.rostomusic.app.data.apple.AppleQuery
import com.rostomusic.app.data.apple.AppleTrack
import com.rostomusic.app.data.apple.Confidence
import com.rostomusic.app.data.apple.FillField
import com.rostomusic.app.data.apple.FillGroup
import com.rostomusic.app.data.apple.FillPlan
import com.rostomusic.app.data.apple.FillRow
import com.rostomusic.app.data.apple.FillTrack
import com.rostomusic.app.data.apple.MotionArtwork
import com.rostomusic.app.data.db.Song
import com.rostomusic.app.data.repo.LibraryRepository
import com.rostomusic.app.data.repo.LyricsRepository
import com.rostomusic.app.data.repo.LyricsSource
import com.rostomusic.app.data.tags.CoverChange
import com.rostomusic.app.data.tags.TagEditor
import com.rostomusic.app.ui.LocalApp
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject

/** Where the page is: looking, nothing found, Apple unreachable, ready to choose, writing, done. */
sealed interface FillState {
    data object Searching : FillState
    data object NotFound : FillState
    data object Offline : FillState
    data class Ready(
        val confidence: Confidence,
        val matchTitle: String,
        val matchSubtitle: String,
        val artwork: String?,
        val tracks: List<FillTrack>,
        val rows: List<FillRow>,
        /** Width of the files' current cover (0: none); Apple's is offered at 3000 px. */
        val coverWidth: Int,
        val coverChecked: Boolean,
        val lyricsCount: Int,
        val lyricsChecked: Boolean,
        /** Apple's animated cover for the album: still being asked, none, or one to save. */
        val motionLoading: Boolean = true,
        val motion: com.rostomusic.app.data.apple.MotionVideo? = null,
        val motionSaved: Boolean = false,
        val motionChecked: Boolean = false,
    ) : FillState
    /** Writing: how far, the songs in order, and the cover (Apple's, else the first song's). */
    data class Writing(val done: Int, val total: Int, val titles: List<String> = emptyList(), val art: String? = null) : FillState
    data class Done(val written: Int, val failed: List<String>) : FillState
}

@HiltViewModel
class FillViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val library: LibraryRepository,
    private val apple: AppleMusic,
    private val tags: TagEditor,
    private val lyricsRepo: LyricsRepository,
    private val motion: MotionArtwork,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    /** "song" or "album". */
    val kind: String = savedState.get<String>("kind").orEmpty()
    private val id: Long = savedState.get<String>("id")?.toLongOrNull() ?: -1

    private val _state = MutableStateFlow<FillState>(FillState.Searching)
    val state: StateFlow<FillState> = _state

    /** The local songs: one, or the album's in disc and track order. */
    val songs: List<Song> = library.songs.value.let { all ->
        if (kind == "album") all.filter { it.albumId == id }.sortedWith(compareBy({ it.disc }, { it.track }, { it.title }))
        else all.filter { it.id == id }
    }

    private var album: AppleAlbum? = null
    private var checks = mutableMapOf<FillField, Boolean>()
    /** Per song: whether its own fields (title, number, ISRC…) are applied. */
    private var trackChecks = mutableMapOf<Long, Boolean>()

    val query: AppleQuery? = songs.firstOrNull()?.let {
        AppleQuery(it.album, it.albumArtist, it.artist, if (kind == "song") it.title else "", if (kind == "song") it.duration else 0)
    }

    init { search() }

    /** Finds the best Apple match for the song or album, by identifiers first. */
    fun search() {
        val first = songs.firstOrNull() ?: run { _state.value = FillState.NotFound; return }
        _state.value = FillState.Searching
        viewModelScope.launch {
            try {
                val (isrc, upc) = tags.readIds(first)
                val q = query!!.copy(isrc = if (kind == "song") isrc else "", upc = upc)
                if (kind == "song") {
                    val (track, confidence) = apple.findTrack(q) ?: run { _state.value = FillState.NotFound; return@launch }
                    useTrack(track, confidence)
                } else {
                    // An album: its UPC, else one of its songs' ISRC, else its name.
                    val withIsrc = if (upc.isBlank() && isrc.isNotBlank()) q.copy(isrc = isrc) else q
                    val (albumId, confidence) = apple.findAlbum(withIsrc) ?: run { _state.value = FillState.NotFound; return@launch }
                    useAlbum(albumId, confidence)
                }
            } catch (e: IOException) {
                _state.value = FillState.Offline
            }
        }
    }

    /** Candidates for the "Autre résultat" sheet. */
    /** A search result: its key for [choose], cover, title, "artist · album" and "year · length". */
    data class Candidate(val key: String, val art: String?, val title: String, val sub: String, val meta: String, val explicit: Boolean)

    suspend fun candidates(term: String): List<Candidate> = try {
        val q = query ?: return emptyList()
        fun art(t: String) = t.takeIf { it.isNotEmpty() }?.let { AppleMusic.artwork(it, 160) }
        if (kind == "song") apple.searchTracks(term, q).map { (t, _) ->
            Candidate("t:" + t.id + ":" + t.albumId, art(t.artwork), t.name, "${t.artist} · ${t.albumName}",
                listOf(t.releaseDate.take(4), com.rostomusic.app.core.design.formatDuration(t.durationMs)).filter { it.isNotEmpty() }.joinToString(" · "), t.explicit)
        }
        else apple.searchAlbums(term, q).map { (a, _) ->
            Candidate("a:" + a.id, art(a.artworkTemplate), a.name, a.artist,
                listOf(a.releaseDate.take(4), context.resources.getQuantityString(R.plurals.songs_count, a.trackCount, a.trackCount)).filter { it.isNotEmpty() }.joinToString(" · "), false)
        }
    } catch (e: IOException) {
        emptyList()
    }

    /** The user picked another result: it is used as a likely (not exact) match. */
    fun choose(key: String) {
        _state.value = FillState.Searching
        viewModelScope.launch {
            try {
                val parts = key.split(':')
                if (parts[0] == "a") useAlbum(parts[1], Confidence.LIKELY)
                else {
                    val a = parts.getOrNull(2)?.takeIf { it.isNotEmpty() }?.let { apple.album(it) }
                    val t = a?.tracks?.firstOrNull { it.id == parts[1] }
                    if (t != null) { album = a; build(listOf(t), Confidence.LIKELY) } else _state.value = FillState.NotFound
                }
            } catch (e: IOException) {
                _state.value = FillState.Offline
            }
        }
    }

    private suspend fun useTrack(track: AppleTrack, confidence: Confidence) {
        album = track.albumId.takeIf { it.isNotEmpty() }?.let { runCatching { apple.album(it) }.getOrNull() }
        val full = album?.tracks?.firstOrNull { it.id == track.id } ?: track
        build(listOf(full), confidence)
    }

    private suspend fun useAlbum(albumId: String, confidence: Confidence) {
        val a = apple.album(albumId) ?: run { _state.value = FillState.NotFound; return }
        album = a
        val paired = FillPlan.pair(songs.map { Triple(it.title, it.disc * 1000 + it.track, it.duration) }, a)
        build(paired, confidence)
    }

    private suspend fun build(paired: List<AppleTrack?>, confidence: Confidence) {
        val keys = FillField.entries.map { it.key }
        var coverWidth = Int.MAX_VALUE
        val tracks = songs.mapIndexed { i, s ->
            val (values, width) = tags.readFields(s, keys)
            coverWidth = minOf(coverWidth, width)
            FillTrack(s.id, s.title, s.track, s.duration, FillField.entries.associateWith { values[it.key].orEmpty() }, paired.getOrNull(i))
        }
        val rows = FillPlan.rows(tracks, album, confidence)
        checks = rows.associate { it.field to it.checked }.toMutableMap()
        trackChecks = tracks.associate { it.songId to (it.apple != null && confidence != Confidence.DOUBTFUL) }.toMutableMap()
        val withoutLyrics = withContext(Dispatchers.IO) {
            tracks.count { t -> t.apple != null && songs.firstOrNull { it.id == t.songId }?.let { lyricsRepo.load(it).lyrics.isEmpty } == true }
        }
        val a = album
        val first = paired.firstOrNull { it != null }
        _state.value = FillState.Ready(
            confidence = confidence,
            matchTitle = if (kind == "album") a?.name.orEmpty() else first?.name.orEmpty(),
            matchSubtitle = listOfNotNull(
                (if (kind == "album") a?.artist else first?.artist)?.takeIf { it.isNotEmpty() },
                if (kind == "song") a?.name ?: first?.albumName else null,
                (a?.releaseDate ?: first?.releaseDate)?.take(4)?.takeIf { it.isNotEmpty() },
            ).joinToString(" · "),
            artwork = a?.artworkTemplate?.takeIf { it.isNotEmpty() }?.let { AppleMusic.artwork(it, 600) },
            tracks = tracks,
            rows = rows,
            coverWidth = if (coverWidth == Int.MAX_VALUE) 0 else coverWidth,
            coverChecked = confidence != Confidence.DOUBTFUL && a?.artworkTemplate?.isNotEmpty() == true && coverWidth < 1400,
            lyricsCount = tracks.count { it.apple != null },
            lyricsChecked = confidence != Confidence.DOUBTFUL && withoutLyrics > 0,
            motionLoading = a != null,
            motionSaved = songs.firstOrNull()?.let { motion.peekAlbum(it) } != null,
        )
        // Apple's animated cover, shown in its own row (checked unless the match is doubtful).
        if (a != null) viewModelScope.launch {
            val v = apple.albumVideoById(a.id)
            update { it.copy(motionLoading = false, motion = v, motionChecked = v != null && it.confidence != Confidence.DOUBTFUL) }
        }
    }

    fun toggle(field: FillField) = update { s -> s.copy(rows = s.rows.map { if (it.field == field) it.copy(checked = !it.checked) else it }) }
    fun setGroup(group: FillGroup, on: Boolean) = update { s -> s.copy(rows = s.rows.map { if (it.field.group == group) it.copy(checked = on) else it }) }
    fun toggleCover() = update { it.copy(coverChecked = !it.coverChecked) }
    fun toggleLyrics() = update { it.copy(lyricsChecked = !it.lyricsChecked) }
    fun toggleMotion() = update { if (it.motion == null) it else it.copy(motionChecked = !it.motionChecked) }
    fun toggleTrack(songId: Long) { trackChecks[songId] = !(trackChecks[songId] ?: false); update { it.copy() } }
    fun trackChecked(songId: Long) = trackChecks[songId] == true

    private fun update(change: (FillState.Ready) -> FillState.Ready) {
        val s = _state.value as? FillState.Ready ?: return
        _state.value = change(s)
    }

    /** How many files the checked choices would change. */
    fun filesToWrite(s: FillState.Ready): Int = s.tracks.count { t ->
        t.apple != null && (s.coverChecked || s.lyricsChecked || s.motionChecked || s.rows.any { r -> r.checked && (!r.field.perTrack || trackChecked(t.songId)) })
    }

    fun writeRequest() = runCatching { tags.writeRequest(songs) }.getOrNull()

    /** Writes the checked fields to each paired file; one failure does not stop the others. */
    fun write() {
        val s = _state.value as? FillState.Ready ?: return
        val a = album
        viewModelScope.launch {
            val targets = s.tracks.filter { it.apple != null }
            val cover = if (s.coverChecked && a != null && a.artworkTemplate.isNotEmpty()) {
                withContext(Dispatchers.IO) { download(AppleMusic.artwork(a.artworkTemplate, 3000)) }?.let { CoverChange.Set(it, "image/jpeg") }
            } else null
            var done = 0
            val failed = ArrayList<String>()
            val titles = targets.map { t -> songs.first { it.id == t.songId }.title }
            for (t in targets) {
                _state.value = FillState.Writing(done, targets.size, titles, s.artwork)
                val song = songs.first { it.id == t.songId }
                val fields = s.rows.filter { it.checked && (!it.field.perTrack || trackChecked(t.songId)) }
                    .associate { it.field.key to FillPlan.appleValue(it.field, t.apple, a) }
                    .filterValues { it.isNotBlank() }
                val lyrics = if (s.lyricsChecked) t.apple?.id?.let { runCatching { apple.lyricsById(it) }.getOrNull() } else null
                if (fields.isEmpty() && cover == null && lyrics == null) { done++; continue }
                val result = tags.writeFields(song, fields, cover ?: CoverChange.Keep, lyrics)
                if (result.isSuccess && lyrics != null) runCatching { lyricsRepo.save(song.id, lyrics, LyricsSource.ONLINE) }
                if (result.isFailure) failed += song.title
                done++
            }
            // The album's animated cover: the very Apple album confirmed here, saved on the phone.
            val first = songs.firstOrNull()
            if (s.motionChecked && a != null && first != null) launch {
                val names = listOf(
                    first.album to first.albumArtist.ifBlank { first.artist },
                    a.name to a.artist,
                    a.name to first.albumArtist.ifBlank { first.artist },
                )
                apple.pinAlbumVideo(a.id, names)?.let { runCatching { motion.download(it) } }
            }
            _state.value = FillState.Done(done - failed.size, failed)
        }
    }

    private fun download(url: String): ByteArray? = runCatching {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 30_000
            if (conn.responseCode == 200) conn.inputStream.use { it.readBytes() }.takeIf { it.size in 1..12_000_000 } else null
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}

/**
 * "Compléter les infos depuis Apple Music": finds the song or album on Apple Music, shows each tag
 * next to Apple's, and writes only what the user leaves checked, after Android's permission.
 */
@Composable
fun FillScreen(nav: NavController, vm: FillViewModel = androidx.hilt.navigation.compose.hiltViewModel()) {
    val app = LocalApp.current
    val c = Rosto.colors
    val context = LocalContext.current
    val state by vm.state.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    val writing = state is FillState.Writing
    BackHandler(writing) { }

    val writeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) vm.write() else app.message(R.string.msg_tags_denied)
    }
    val legacyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.write() else app.message(R.string.msg_tags_denied)
    }
    fun requestWrite() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val sender = vm.writeRequest()
            if (sender != null) writeLauncher.launch(IntentSenderRequest.Builder(sender).build()) else app.message(R.string.msg_tags_failed)
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
            vm.write()
        } else legacyPermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

    Column(Modifier.fillMaxSize().background(c.background)) {
        TopBar(stringResource(R.string.fill_title), onBack = { if (!writing) nav.popBackStack() })
        when (val s = state) {
            FillState.Searching -> Centered { RostoLoading(); Spacer(Modifier.height(Space.x3)); Text(stringResource(R.string.fill_searching), style = Rosto.type.body, color = c.textSecondary) }
            FillState.NotFound -> Centered {
                Text(stringResource(R.string.fill_not_found), style = Rosto.type.body, color = c.textSecondary)
                Spacer(Modifier.height(Space.x4))
                SecondaryButton(stringResource(R.string.fill_search_other), { picking = true })
            }
            FillState.Offline -> Centered {
                Text(stringResource(R.string.fill_offline), style = Rosto.type.body, color = c.textSecondary)
                Spacer(Modifier.height(Space.x4))
                SecondaryButton(stringResource(R.string.fill_retry), { vm.search() })
            }
            is FillState.Writing -> WritingPage(s, vm.songs.firstOrNull())
            is FillState.Done -> Centered {
                Text(pluralStringResource(R.plurals.fill_done, s.written, s.written), style = Rosto.type.heading, color = c.textPrimary)
                if (s.failed.isNotEmpty()) {
                    Spacer(Modifier.height(Space.x2))
                    Text(stringResource(R.string.fill_failed, s.failed.joinToString(", ")), style = Rosto.type.body, color = c.danger)
                }
                Spacer(Modifier.height(Space.x5))
                PrimaryButton(stringResource(R.string.fill_close), { nav.popBackStack() })
            }
            is FillState.Ready -> ReadyPage(vm, s, onOther = { picking = true }, onWrite = ::requestWrite, onCancel = { nav.popBackStack() })
        }
    }
    if (picking) CandidatesSheet(vm) { picking = false }
}

@Composable
private fun Centered(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(Space.screen), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center, content = content,
    )
}

@Composable
private fun ReadyPage(vm: FillViewModel, s: FillState.Ready, onOther: () -> Unit, onWrite: () -> Unit, onCancel: () -> Unit) {
    val c = Rosto.colors
    val files = vm.filesToWrite(s)
    Box(Modifier.fillMaxSize()) {
        // Above the dock (mini-player and tabs) like every page.
        val dock = com.rostomusic.app.ui.LocalBottomInset.current
        LazyColumn(Modifier.testTag("fillList"), contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = dock + 104.dp), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
            item(key = "match") { MatchCard(s, onOther) }
            if (vm.kind == "album") {
                item(key = "tracksHead") { GroupHeader(stringResource(R.string.fill_group_tracks), null) {} }
                items(s.tracks, key = { "t" + it.songId }) { t ->
                    val label = if (t.apple == null) stringResource(R.string.fill_track_unpaired) else "${t.apple.trackNumber}. ${t.apple.name}"
                    CheckRow(
                        title = t.title, current = null, apple = label, checked = t.apple != null && vm.trackChecked(t.songId),
                        enabled = t.apple != null, onToggle = { vm.toggleTrack(t.songId) },
                    )
                }
            }
            for (group in FillGroup.entries) {
                val rows = s.rows.filter { it.field.group == group }
                if (rows.isEmpty()) continue
                val on = rows.count { it.checked }
                item(key = "g" + group.name) {
                    val tri = when (on) { 0 -> ToggleableState.Off; rows.size -> ToggleableState.On; else -> ToggleableState.Indeterminate }
                    GroupHeader(stringResource(groupLabel(group)), tri) { vm.setGroup(group, tri != ToggleableState.On) }
                }
                items(rows, key = { "f" + it.field.name }) { r ->
                    val perTrackAlbum = r.field.perTrack && vm.kind == "album"
                    CheckRow(
                        title = stringResource(fieldLabel(r.field)),
                        current = when { r.varies -> stringResource(R.string.fill_varies); r.current.isEmpty() -> stringResource(R.string.fill_empty); else -> r.current },
                        apple = if (perTrackAlbum) stringResource(R.string.fill_per_track) else r.apple,
                        checked = r.checked, onToggle = { vm.toggle(r.field) },
                    )
                }
            }
            if (s.artwork != null) item(key = "cover") {
                GroupHeader(stringResource(R.string.fill_group_cover), null) {}
                // Before and after, side by side; the box decides.
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.card)
                        .toggleable(s.coverChecked, role = Role.Checkbox) { vm.toggleCover() }.padding(Space.x3),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(96.dp).clip(RoundedCornerShape(16.dp)).background(c.surfaceAlt), contentAlignment = Alignment.Center) {
                            vm.songs.firstOrNull()?.let { com.rostomusic.app.core.design.CoverArt(it, Modifier.fillMaxSize(), radius = 16.dp) }
                        }
                        Text(
                            if (s.coverWidth > 0) stringResource(R.string.fill_cover_current_px, s.coverWidth) else stringResource(R.string.fill_cover_current),
                            style = Rosto.type.caption, color = c.textSecondary, modifier = Modifier.padding(top = Space.x1),
                        )
                    }
                    RIcon(R.drawable.ic_arrow_forward, null, tint = c.textMuted, size = 20.dp, modifier = Modifier.padding(horizontal = Space.x2))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        AsyncImage(s.artwork, null, Modifier.size(96.dp).clip(RoundedCornerShape(16.dp)))
                        Text(stringResource(R.string.fill_cover_apple_px), style = Rosto.type.caption, color = c.textSecondary, modifier = Modifier.padding(top = Space.x1))
                    }
                    Spacer(Modifier.weight(1f))
                    androidx.compose.material3.Checkbox(s.coverChecked, null)
                }
            }
            if (!s.motionLoading || s.motion != null) item(key = "motion") {
                GroupHeader(stringResource(R.string.fill_group_motion), null) {}
                val v = s.motion
                if (v == null) {
                    Text(stringResource(R.string.fill_motion_none), style = Rosto.type.body, color = c.textMuted, modifier = Modifier.padding(vertical = Space.x2))
                } else Row(verticalAlignment = Alignment.CenterVertically) {
                    // Apple's animation, playing in the row.
                    Box(Modifier.size(72.dp, 96.dp).clip(RoundedCornerShape(12.dp)).background(c.card)) {
                        AsyncImage(v.preview, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                        com.rostomusic.app.core.design.MotionVideoView(v, com.rostomusic.app.ui.LocalApp.current.motion.dataSource, Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.width(Space.x3))
                    Column(Modifier.weight(1f)) {
                        // One choice: Apple's animation, or none.
                        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
                            listOf(true to R.string.fill_motion_apple_choice, false to R.string.fill_motion_no).forEach { (on, label) ->
                                androidx.compose.material3.FilterChip(
                                    selected = s.motionChecked == on, onClick = { if (s.motionChecked != on) vm.toggleMotion() },
                                    label = { Text(stringResource(label)) },
                                    leadingIcon = if (s.motionChecked == on) ({ RIcon(R.drawable.ic_check, null, size = 18.dp) }) else null,
                                    modifier = Modifier.semantics { role = Role.RadioButton },
                                )
                            }
                        }
                        if (s.motionSaved) Text(stringResource(R.string.fill_motion_saved), style = Rosto.type.caption, color = c.textMuted)
                    }
                }
            }
            item(key = "lyrics") {
                GroupHeader(stringResource(R.string.lyrics), null) {}
                CheckRow(
                    title = stringResource(R.string.fill_lyrics_apple), current = null,
                    apple = pluralStringResource(R.plurals.songs_count, s.lyricsCount, s.lyricsCount),
                    checked = s.lyricsChecked, onToggle = vm::toggleLyrics,
                )
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = dock).background(c.background).padding(Space.screen)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.x3)) {
                com.rostomusic.app.core.design.SecondaryButton(stringResource(R.string.cancel), onCancel, Modifier.weight(1f))
                PrimaryButton(
                    pluralStringResource(R.plurals.fill_write, files, files), onWrite,
                    Modifier.weight(1.6f), icon = R.drawable.ic_check, enabled = files > 0,
                )
            }
        }
    }
}

@Composable
private fun MatchCard(s: FillState.Ready, onOther: () -> Unit) {
    val c = Rosto.colors
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surfaceAlt).padding(Space.x4)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (s.artwork != null) AsyncImage(s.artwork, null, Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)))
            Spacer(Modifier.width(Space.x3))
            Column(Modifier.weight(1f)) {
                Text(s.matchTitle, style = Rosto.type.bodyStrong, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(s.matchSubtitle, style = Rosto.type.caption, color = c.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(Space.x3))
        val (label, color) = when (s.confidence) {
            Confidence.EXACT -> stringResource(R.string.fill_match_exact) to c.accentText
            Confidence.LIKELY -> stringResource(R.string.fill_match_likely) to c.textPrimary
            Confidence.DOUBTFUL -> stringResource(R.string.fill_match_doubtful) to c.danger
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = Rosto.type.label, color = color, modifier = Modifier.weight(1f))
            Text(
                stringResource(R.string.fill_other_result), style = Rosto.type.label, color = c.accentText,
                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                    .toggleable(false, role = Role.Button) { onOther() }
                    .heightIn(min = 48.dp).padding(horizontal = Space.x2, vertical = Space.x3),
            )
        }
    }
}

@Composable
private fun GroupHeader(title: String, state: ToggleableState?, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = Space.x4).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = Rosto.type.title, color = Rosto.colors.textPrimary, modifier = Modifier.weight(1f).semantics { heading() })
        if (state != null) TriStateCheckbox(state, onToggle, colors = checkColors())
    }
}

/** One choice: the field, what the file has now, what Apple has; the whole row toggles. */
@Composable
private fun CheckRow(title: String, current: String?, apple: String, checked: Boolean, onToggle: () -> Unit, enabled: Boolean = true) {
    val c = Rosto.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.card)
            .toggleable(checked, enabled = enabled, role = Role.Checkbox) { onToggle() }
            .heightIn(min = 56.dp).padding(start = Space.x4, end = Space.x1, top = Space.x2, bottom = Space.x2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Rosto.type.label, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (current != null) Text(stringResource(R.string.fill_now, current), style = Rosto.type.caption, color = c.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(apple, style = Rosto.type.body, color = if (enabled) c.textPrimary else c.textMuted, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Checkbox(checked, null, enabled = enabled, colors = checkColors())
    }
}

@Composable
private fun checkColors() = CheckboxDefaults.colors(checkedColor = Rosto.colors.accent, checkmarkColor = Rosto.colors.onAccent, uncheckedColor = Rosto.colors.textSecondary)

/** "Autre résultat": the user searches Apple Music and picks the right song or album. */
@Composable
private fun CandidatesSheet(vm: FillViewModel, onDismiss: () -> Unit) {
    val c = Rosto.colors
    val q = vm.query
    var term by rememberSaveable { mutableStateOf(if (vm.kind == "song") "${q?.title} ${q?.artist}" else "${q?.album} ${q?.albumArtist?.ifBlank { q.artist }}") }
    var results by remember { mutableStateOf<List<FillViewModel.Candidate>?>(null) }
    var run by remember { mutableStateOf(0) }
    LaunchedEffect(run) { results = null; results = vm.candidates(term.trim()) }
    RostoSheet(onDismiss) {
        SheetTitle(stringResource(R.string.fill_other_result), stringResource(R.string.fill_other_hint))
        OutlinedTextField(
            term, { term = it }, Modifier.fillMaxWidth().padding(horizontal = Space.screen), singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { run++ }),
            trailingIcon = { IconBtn(R.drawable.ic_search, stringResource(R.string.search_your_music), { run++ }) },
        )
        Spacer(Modifier.height(Space.x3))
        val list = results
        LazyColumn(
            Modifier.navigationBarsPadding().heightIn(max = 460.dp),
            contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = Space.x4),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (list == null) item { Box(Modifier.fillMaxWidth().padding(Space.x6), contentAlignment = Alignment.Center) { RostoLoading() } }
            else if (list.isEmpty()) item { Text(stringResource(R.string.fill_not_found), Modifier.padding(vertical = Space.x4), style = Rosto.type.body, color = c.textSecondary) }
            else itemsIndexed(list, key = { _, r -> r.key }) { i, r ->
                // Segmented list: cover, title, "artist · album", "year · length".
                val top = if (i == 0) 16.dp else 4.dp
                val bottom = if (i == list.lastIndex) 16.dp else 4.dp
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(top, top, bottom, bottom)).background(c.card)
                        .clickable(role = Role.Button) { onDismiss(); vm.choose(r.key) }
                        .heightIn(min = 72.dp).padding(horizontal = Space.x3, vertical = Space.x2),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(r.art, null, Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(c.surfaceAlt))
                    Spacer(Modifier.width(Space.x3))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(r.title, style = Rosto.type.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            if (r.explicit) { Spacer(Modifier.width(6.dp)); com.rostomusic.app.core.design.ExplicitBadge() }
                        }
                        Text(r.sub, style = Rosto.type.label, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (r.meta.isNotEmpty()) Text(r.meta, style = Rosto.type.caption, color = c.textMuted, maxLines = 1)
                    }
                }
            }
        }
    }
}

private fun groupLabel(g: FillGroup) = when (g) {
    FillGroup.BASIC -> R.string.fill_group_basic
    FillGroup.TRACK -> R.string.fill_group_track
    FillGroup.RELEASE -> R.string.fill_group_release
}

private fun fieldLabel(f: FillField) = when (f) {
    FillField.TITLE -> R.string.field_title
    FillField.ARTIST -> R.string.field_artist
    FillField.ALBUM -> R.string.field_album
    FillField.ALBUM_ARTIST -> R.string.field_album_artist
    FillField.TRACK -> R.string.field_track
    FillField.TRACK_TOTAL -> R.string.fill_f_track_total
    FillField.DISC -> R.string.field_disc
    FillField.DISC_TOTAL -> R.string.fill_f_disc_total
    FillField.COMPOSER -> R.string.field_composer
    FillField.ISRC -> R.string.fill_f_isrc
    FillField.YEAR -> R.string.field_year
    FillField.GENRE -> R.string.field_genre
    FillField.LABEL -> R.string.fill_f_label
    FillField.COPYRIGHT -> R.string.fill_f_copyright
    FillField.UPC -> R.string.fill_f_upc
}

/** While the tags are written: the record, how far along, and each song ticked off in turn. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WritingPage(s: FillState.Writing, first: Song?) {
    val c = Rosto.colors
    val progress by androidx.compose.animation.core.animateFloatAsState(
        if (s.total == 0) 0f else s.done / s.total.toFloat(), androidx.compose.material3.MaterialTheme.motionScheme.defaultEffectsSpec(), label = "write",
    )
    LazyColumn(
        Modifier.fillMaxSize().semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
        contentPadding = PaddingValues(start = Space.screen, end = Space.screen, top = Space.x4, bottom = com.rostomusic.app.ui.LocalBottomInset.current + Space.x4),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Box(Modifier.size(200.dp).clip(RoundedCornerShape(28.dp)).background(c.card), contentAlignment = Alignment.Center) {
                if (s.art != null) AsyncImage(s.art, null, Modifier.fillMaxSize()) else first?.let { com.rostomusic.app.core.design.CoverArt(it, Modifier.fillMaxSize(), radius = 28.dp) }
            }
            Spacer(Modifier.height(Space.x5))
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.LoadingIndicator(Modifier.size(40.dp))
                Spacer(Modifier.width(Space.x3))
                Column {
                    Text(stringResource(R.string.fill_writing_title), style = Rosto.type.title, color = c.textPrimary)
                    Text(stringResource(R.string.fill_writing_count, minOf(s.done + 1, s.total), s.total), style = Rosto.type.label, color = c.textSecondary)
                }
            }
            Spacer(Modifier.height(Space.x4))
            LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(Space.x5))
        }
        itemsIndexed(s.titles, key = { i, title -> "$i:$title" }) { i, title ->
            val top = if (i == 0) 16.dp else 4.dp
            val bottom = if (i == s.titles.lastIndex) 16.dp else 4.dp
            val state = when { i < s.done -> 0; i == s.done -> 1; else -> 2 }
            Row(
                Modifier.fillMaxWidth().padding(bottom = 2.dp).clip(RoundedCornerShape(top, top, bottom, bottom))
                    .background(if (state == 1) c.accentContainer else c.card)
                    .heightIn(min = 56.dp).padding(horizontal = Space.x4),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val fg = if (state == 1) c.onAccentContainer else c.textPrimary
                Text(title, style = if (state == 1) Rosto.type.bodyStrong else Rosto.type.body, color = if (state == 2) c.textSecondary else fg, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                when (state) {
                    0 -> RIcon(R.drawable.ic_check, stringResource(R.string.fill_written), tint = c.accentText, size = 20.dp)
                    1 -> androidx.compose.material3.LoadingIndicator(Modifier.size(24.dp), color = c.onAccentContainer)
                }
            }
        }
    }
}
