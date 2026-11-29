@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.rostomusic.app.ui.player

import com.rostomusic.app.ui.go
import com.rostomusic.app.core.design.MotionVideoView
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import kotlin.math.roundToInt
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.BoxWithConstraints
import com.rostomusic.app.data.repo.CollectionType
import androidx.compose.ui.text.withLink
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.MaterialTheme
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import com.rostomusic.app.core.design.DolbyBadge
import com.rostomusic.app.core.design.ToneScope
import com.rostomusic.app.core.design.rememberPlayerScheme
import com.rostomusic.app.core.design.prepareCoverScheme
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.rostomusic.app.R
import com.rostomusic.app.core.design.AccentScope
import com.rostomusic.app.core.design.Badge
import com.rostomusic.app.core.design.CoverArt
import com.rostomusic.app.core.design.IconBtn
import com.rostomusic.app.core.design.LocalReduceMotion
import com.rostomusic.app.core.design.Pill
import com.rostomusic.app.core.design.Radius
import com.rostomusic.app.core.design.RIcon
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.RostoSheet
import com.rostomusic.app.core.design.SheetItem
import com.rostomusic.app.core.design.Space
import com.rostomusic.app.core.design.formatDuration
import com.rostomusic.app.core.design.rememberHaptic
import com.rostomusic.app.data.db.Song
import com.rostomusic.app.data.settings.PlayerVisual
import com.rostomusic.app.data.settings.ProgressStyle
import com.rostomusic.app.domain.QueueOps
import com.rostomusic.app.domain.ReleaseInfo
import com.rostomusic.app.playback.OutputSwitcher
import com.rostomusic.app.playback.PlayerState
import com.rostomusic.app.playback.SleepState
import com.rostomusic.app.ui.LocalApp
import com.rostomusic.app.ui.LocalSettings
import com.rostomusic.app.ui.PlayerPanel
import com.rostomusic.app.ui.Routes
import com.rostomusic.app.ui.SongMenu
import com.rostomusic.app.ui.common.SheetTitle
import com.rostomusic.app.ui.common.SleepTimerSheet
import com.rostomusic.app.ui.common.SpeedSheet
import com.rostomusic.app.ui.common.TextInputDialog
import com.rostomusic.app.ui.lyrics.LyricsPane
import com.rostomusic.app.ui.lyrics.LyricsViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalFoundationApi::class)
@Composable
fun PlayerScreen(nav: NavController, sharedScope: SharedTransitionScope, visibilityScope: AnimatedVisibilityScope) {
    val app = LocalApp.current
    val settings = LocalSettings.current
    val vm: PlayerViewModel = hiltViewModel()
    val lyricsVm: LyricsViewModel = hiltViewModel()
    val state by app.playerState.collectAsStateWithLifecycle()
    val panel by app.playerPanel.collectAsStateWithLifecycle()
    val coverAccent by vm.accent.collectAsStateWithLifecycle()
    val details by vm.details.collectAsStateWithLifecycle()
    val wave by vm.wave.collectAsStateWithLifecycle()
    val lyrics by lyricsVm.loaded.collectAsStateWithLifecycle()
    val fetching by lyricsVm.fetching.collectAsStateWithLifecycle()
    val translation by lyricsVm.translation.collectAsStateWithLifecycle()
    val sleep by app.sleepTimer.state.collectAsStateWithLifecycle()
    val song = state.song ?: return
    // The position is read only where it is shown (PlayerProgress, lyrics, bookmarks): it changes 5 times a second.
    val context = LocalContext.current
    val haptic = rememberHaptic()

    var showSleep by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    var showOutput by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { lyricsVm.events.collect { app.message(it) } }
    // Reload when coming back from the editor.
    LaunchedEffect(Unit) { lyricsVm.refresh() }
    BackHandler(panel != PlayerPanel.NONE) { app.playerPanel.value = PlayerPanel.NONE }

    val hasLyrics = lyrics?.lyrics?.isEmpty == false
    val reduceMotion = LocalReduceMotion.current

    val coverMode = settings.playerVisual != PlayerVisual.VINYL
    // The queue keeps the app's own colours (as the library): taken before the cover tints anything.
    val appColors = Rosto.colors
    val appScheme = MaterialTheme.colorScheme
    AccentScope(coverAccent) {
      // The page takes the cover's colour; the cover itself is shown whole, as a square.
      // The colour follows the picture the carousel settled on, before that song has started.
      var settled by remember { mutableStateOf<Int?>(null) }
      LaunchedEffect(state.index) { settled = null }
      val shown = settled?.let { state.queue.getOrNull(it) } ?: song
      val pageScheme = rememberPlayerScheme(if (coverMode) shown.artUri else null, Rosto.colors.background)
      // The previous and next covers get their scheme ahead of time, so a swipe fades at once.
      val dark = Rosto.colors.isDark
      LaunchedEffect(state.index, state.queue, coverMode, dark) {
          if (coverMode) for (i in listOf(state.index + 1, state.index - 1)) state.queue.getOrNull(i)?.artUri?.let { prepareCoverScheme(context, it, dark) }
      }
      // The status bar icons follow the colour under them (see App).
      SideEffect { app.playerTone.value = pageScheme.primaryContainer }
      DisposableEffect(Unit) { onDispose { app.playerTone.value = null } }
      ToneScope(pageScheme) {
        val c = Rosto.colors
        // The cover's Material scheme: the player's roles follow PixelPlayer's mapping (see each control).
        val scheme = com.rostomusic.app.core.design.LocalToneScheme.current ?: MaterialTheme.colorScheme
        Box(Modifier.fillMaxSize().background(c.background)) {
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .pointerInput(hasLyrics) {
                        var total = 0f
                        detectVerticalDragGestures(
                            onDragStart = { total = 0f },
                            onDragEnd = {
                                if (total > 140f) app.collapsePlayer()
                                else if (total < -140f) app.playerPanel.value = if (hasLyrics) PlayerPanel.LYRICS else PlayerPanel.QUEUE
                            },
                        ) { _, dy -> total += dy }
                    }
            ) {
                Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = Space.x3), verticalAlignment = Alignment.CenterVertically) {
                    IconBtn(R.drawable.ic_chevron_down, stringResource(R.string.cd_collapse_player), { app.collapsePlayer() }, tint = c.textPrimary)
                    Spacer(Modifier.weight(1f))
                    IconBtn(R.drawable.ic_ellipsis_vertical, stringResource(R.string.more_options), { showMore = true }, tint = c.textPrimary)
                }

                // Phone held sideways: the picture on the left, the controls beside it (scrolling if the screen is too low).
                val config = androidx.compose.ui.platform.LocalConfiguration.current
                val sideways = config.screenWidthDp > config.screenHeightDp && config.screenHeightDp < 600
                val visual: @Composable (Modifier) -> Unit = { m ->
                    if (coverMode) {
                        CoverCarousel(
                            state = state,
                            onSettle = { settled = it },
                            onDoubleTap = { haptic(); app.toggleFavorite(song) },
                            sharedScope = sharedScope,
                            visibilityScope = visibilityScope,
                            modifier = m,
                        )
                    } else {
                        PlayerVisualArea(
                            song = song,
                            playing = state.isPlaying,
                            visual = settings.playerVisual,
                            sharedScope = sharedScope,
                            visibilityScope = visibilityScope,
                            backdrop = false,
                            onNext = { app.player.next() },
                            onPrevious = { app.player.previous() },
                            onDoubleTap = { haptic(); app.toggleFavorite(song) },
                            modifier = m,
                        )
                    }
                }
                val controls: @Composable () -> Unit = {
                    Column(Modifier.padding(horizontal = Space.x6)) {
                        Spacer(Modifier.height(Space.x6))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // Title and artists cross-fade and slide with the song change, in step with
                            // the colour fade; the marquee runs once per song, not per recomposition.
                            val titleEffectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
                            val titleSpatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
                            AnimatedContent(
                                targetState = shown.id,
                                transitionSpec = {
                                    (fadeIn(if (reduceMotion) tween(150) else titleEffectsSpec) + slideInVertically(if (reduceMotion) snap() else titleSpatialSpec) { it / 8 }) togetherWith
                                        (fadeOut(if (reduceMotion) tween(100) else titleEffectsSpec) + slideOutVertically(if (reduceMotion) snap() else titleSpatialSpec) { -it / 8 })
                                },
                                label = "songTitle",
                                modifier = Modifier.weight(1f),
                            ) { id ->
                                val s = state.queue.firstOrNull { it.id == id } ?: song
                                Column {
                                    // Title and artists follow the picture on screen, with the colour, before the song starts.
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            s.title, style = Rosto.type.headline, color = c.textPrimary, maxLines = 1,
                                            modifier = Modifier.weight(1f, fill = false).basicMarquee(iterations = if (reduceMotion) 0 else 1),
                                        )
                                        if (com.rostomusic.app.core.design.LocalSongQuality.current[s.id]?.explicit == true) {
                                            Spacer(Modifier.width(Space.x2))
                                            com.rostomusic.app.core.design.ExplicitBadge()
                                        }
                                    }
                                    // Each artist name opens that artist's page (names split as in the Artists section).
                                    val artists = remember(s.artist) { com.rostomusic.app.domain.ArtistNames.split(s.artist) }
                                    if (artists.isEmpty()) {
                                        Text(
                                            stringResource(R.string.unknown_artist), style = Rosto.type.body,
                                            color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        )
                                    } else {
                                        // One artist opens its page; several open "Choisir un artiste".
                                        val openArtists = com.rostomusic.app.core.design.LocalOpenArtists.current
                                        Text(
                                            artists.joinToString(", "), style = Rosto.type.body, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.clickable(onClickLabel = stringResource(R.string.cd_open_artist), role = Role.Button) { openArtists(artists) },
                                        )
                                    }
                                }
                            }
                            // Lyrics in the heart's old place; favourites move to the ⋮ sheet and the cover's double-tap.
                            IconBtn(
                                R.drawable.ic_lyrics, stringResource(R.string.cd_open_lyrics),
                                { app.playerPanel.value = PlayerPanel.LYRICS },
                                tint = c.textPrimary,
                            )
                        }
                        Spacer(Modifier.height(Space.x4))

                        PlayerProgress(song, state, wave, scheme, details) { app.collapsePlayer(); nav.go(Routes.info(song.id)) }
                        Spacer(Modifier.height(Space.x5))
                        Transport(state, scheme, onHaptic = haptic)
                        Spacer(Modifier.height(Space.x5))
                        VolumeSlider(scheme)
                        Spacer(Modifier.height(Space.x5))
                        // Lyrics also open with a swipe up. Shuffle/repeat and queue/output: two connected groups in the cover's colours.
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            ModeGroup(state, scheme)
                            QueueOutputGroup(
                                scheme = scheme,
                                onQueue = { app.playerPanel.value = PlayerPanel.QUEUE },
                                onOutput = { showOutput = true },
                            )
                        }
                    }
                }
                if (sideways) {
                    Row(Modifier.weight(1f).fillMaxWidth().padding(bottom = Space.x4), verticalAlignment = Alignment.CenterVertically) {
                        visual(Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true).padding(start = Space.x6))
                        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) { controls() }
                    }
                } else {
                    visual(Modifier.weight(1f).fillMaxWidth().then(if (coverMode) Modifier.padding(horizontal = Space.x6) else Modifier))
                    controls()
                    Spacer(Modifier.height(Space.x6))
                }
            }

            AnimatedVisibility(
                visible = panel != PlayerPanel.NONE,
                enter = if (reduceMotion) fadeIn(tween(150)) else slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it } + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = if (reduceMotion) fadeOut(tween(100)) else slideOutVertically(MaterialTheme.motionScheme.fastSpatialSpec()) { it } + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                // The lyrics page draws under the system bars (its backdrop fills the screen) and pads itself.
                // The queue takes the app's own background up to the status bar: no band in the cover's colour.
                Column(Modifier.fillMaxSize().background(if (panel == PlayerPanel.QUEUE) appColors.background else c.background).then(if (panel == PlayerPanel.QUEUE) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier)) {
                    val closePanel: @Composable () -> Unit = {
                        IconBtn(R.drawable.ic_chevron_down, stringResource(R.string.close), { app.playerPanel.value = PlayerPanel.NONE })
                    }
                    when (panel) {
                        PlayerPanel.QUEUE -> androidx.compose.runtime.CompositionLocalProvider(
                            com.rostomusic.app.core.design.LocalRostoColors provides appColors,
                            com.rostomusic.app.core.design.LocalToneScheme provides null,
                        ) {
                            MaterialTheme(colorScheme = appScheme, motionScheme = MaterialTheme.motionScheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
                                Column(Modifier.fillMaxSize().background(appColors.background)) {
                                    QueuePanel(state) { app.playerPanel.value = PlayerPanel.NONE }
                                }
                            }
                        }
                        // Lyrics: their own full page (header, translated lines, progress and play/pause).
                        else -> com.rostomusic.app.ui.lyrics.LyricsPage(
                            song = song,
                            loaded = lyrics,
                            durationMs = state.duration,
                            isPlaying = state.isPlaying,
                            fetching = fetching,
                            translation = translation,
                            onClose = { app.playerPanel.value = PlayerPanel.NONE },
                            onSeek = { app.player.seekTo(it) },
                            onToggle = { app.player.toggle() },
                            onEdit = {
                                app.collapsePlayer()
                                nav.go(Routes.lyricsEditor(song.id))
                            },
                            onFetch = { lyricsVm.fetchOnline() },
                            onOffset = { lyricsVm.nudgeOffset(it) },
                            onTranslate = { lyricsVm.toggleTranslation() },
                        )
                    }
                }
            }
        }
      }
    }

    if (showOutput) OutputSheet(song) { showOutput = false }
    if (showSleep) SleepTimerSheet { showSleep = false }
    if (showSpeed) SpeedSheet { showSpeed = false }
    if (showBookmarks) BookmarksSheet(vm, song.id, state.isPlaying) { showBookmarks = false }
    if (showMore) {
        RostoSheet({ showMore = false }) {
            SheetTitle(song.title, song.artist.ifEmpty { stringResource(R.string.unknown_artist) })
            Column(Modifier.navigationBarsPadding().padding(bottom = Space.x3)) {
                SheetItem(
                    if (song.favorite) R.drawable.ic_heart_filled else R.drawable.ic_heart,
                    stringResource(if (song.favorite) R.string.remove_favorite else R.string.add_favorite),
                    { showMore = false; haptic(); app.toggleFavorite(song) },
                )
                SheetItem(
                    R.drawable.ic_timer, stringResource(R.string.sleep_timer), { showMore = false; showSleep = true },
                    trailing = sleepStatus(sleep),
                )
                SheetItem(
                    R.drawable.ic_sliders_horizontal, stringResource(R.string.equalizer),
                    { showMore = false; app.collapsePlayer(); nav.go(Routes.EQUALIZER) },
                    trailing = stringResource(if (settings.eqEnabled) R.string.on else R.string.off),
                )
                SheetItem(
                    R.drawable.ic_gauge, stringResource(R.string.playback_speed), { showMore = false; showSpeed = true },
                    trailing = formatSpeed(state.speed),
                )
                SheetItem(R.drawable.ic_share_2, stringResource(R.string.share), { showMore = false; app.share(context, song) })
                SheetItem(R.drawable.ic_bookmark, stringResource(R.string.bookmarks), { showMore = false; showBookmarks = true })
                SheetItem(R.drawable.ic_rotate_ccw, stringResource(R.string.rewind_10), { app.player.seekBy(-10_000) })
                SheetItem(R.drawable.ic_rotate_cw, stringResource(R.string.forward_10), { app.player.seekBy(10_000) })
                SheetItem(
                    if (settings.playerVisual == PlayerVisual.VINYL) R.drawable.ic_image else R.drawable.ic_disc_3,
                    stringResource(if (settings.playerVisual == PlayerVisual.VINYL) R.string.show_cover else R.string.show_vinyl),
                    {
                        showMore = false
                        app.update { setPlayerVisual(if (settings.playerVisual == PlayerVisual.VINYL) PlayerVisual.COVER else PlayerVisual.VINYL) }
                    },
                )
                SheetItem(R.drawable.ic_ellipsis, stringResource(R.string.more_song_actions), {
                    showMore = false
                    app.songMenu.value = SongMenu(song)
                })
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun PlayerVisualArea(
    song: Song,
    playing: Boolean,
    visual: PlayerVisual,
    sharedScope: SharedTransitionScope,
    visibilityScope: AnimatedVisibilityScope,
    backdrop: Boolean,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onDoubleTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Rosto.colors
    val scope = rememberCoroutineScope()
    val drag = remember { Animatable(0f) }
    val settle = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val reduce = LocalReduceMotion.current
    Box(
        modifier
            .padding(horizontal = Space.x8, vertical = Space.x4)
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { onDoubleTap() }) }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val v = drag.value
                        scope.launch { if (reduce) drag.snapTo(0f) else drag.animateTo(0f, settle) }
                        if (v < -size.width * 0.22f) onNext() else if (v > size.width * 0.22f) onPrevious()
                    },
                    onDragCancel = { scope.launch { if (reduce) drag.snapTo(0f) else drag.animateTo(0f, settle) } },
                ) { change, dx ->
                    change.consume()
                    scope.launch { drag.snapTo(drag.value + dx) }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val shared = with(sharedScope) {
            Modifier.sharedElement(rememberSharedContentState("cover"), visibilityScope)
        }
        Box(
            Modifier
                .aspectRatio(1f)
                .graphicsLayer {
                    translationX = drag.value
                    alpha = 1f - (kotlin.math.abs(drag.value) / size.width).coerceIn(0f, 0.6f)
                },
            contentAlignment = Alignment.Center,
        ) {
            if (backdrop) {
                // The cover is the page's backdrop: this area only takes the swipes and double taps.
                Spacer(Modifier.fillMaxSize())
            } else if (visual == PlayerVisual.VINYL) {
                Vinyl(song, song.album.ifEmpty { song.title }, playing, shared.fillMaxSize())
                Tonearm(playing, Modifier.fillMaxSize())
            } else {
                CoverArt(song, shared.fillMaxSize())
            }
        }
    }
}

/**
 * Previous, play/pause, next: three buttons of one height (72 dp) side by side, 8 dp apart.
 * Colours as in PixelPlayer: previous and next in primary, play/pause in tertiary fixed dim.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Transport(state: PlayerState, scheme: androidx.compose.material3.ColorScheme, onHaptic: () -> Unit) {
    val app = LocalApp.current
    val skip = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(containerColor = scheme.primary, contentColor = scheme.onPrimary)
    val side = androidx.compose.material3.IconButtonDefaults.shapes(RoundedCornerShape(28.dp), RoundedCornerShape(16.dp))
    Row(Modifier.fillMaxWidth().height(72.dp), horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
        val prev = stringResource(R.string.cd_previous)
        androidx.compose.material3.FilledIconButton(
            onClick = { app.player.previous() }, shapes = side, colors = skip,
            modifier = Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = prev },
        ) { RIcon(R.drawable.ic_skip_back_filled, null, tint = scheme.onPrimary, size = 32.dp) }
        val playLabel = stringResource(if (state.isPlaying) R.string.cd_pause else R.string.cd_play)
        androidx.compose.material3.FilledIconButton(
            onClick = { onHaptic(); app.player.toggle() },
            shapes = androidx.compose.material3.IconButtonDefaults.shapes(CircleShape, RoundedCornerShape(16.dp)),
            colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(containerColor = scheme.tertiaryFixedDim, contentColor = scheme.onTertiaryFixed),
            modifier = Modifier.weight(1.6f).fillMaxHeight().semantics { contentDescription = playLabel },
        ) { RIcon(if (state.isPlaying) R.drawable.ic_pause_filled else R.drawable.ic_play_filled, null, tint = scheme.onTertiaryFixed, size = 36.dp) }
        val next = stringResource(R.string.cd_next)
        androidx.compose.material3.FilledIconButton(
            onClick = { app.player.next() }, shapes = side, colors = skip,
            modifier = Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = next },
        ) { RIcon(R.drawable.ic_skip_forward_filled, null, tint = scheme.onPrimary, size = 32.dp) }
    }
}


/** Shuffle and repeat: a connected group of toggles; a toggle that is on takes the page's primary colour. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ModeGroup(state: PlayerState, scheme: androidx.compose.material3.ColorScheme) {
    val app = LocalApp.current
    val d = androidx.compose.material3.ButtonGroupDefaults
    Row(horizontalArrangement = Arrangement.spacedBy(d.ConnectedSpaceBetween)) {
        GroupToggle(
            R.drawable.ic_shuffle,
            stringResource(if (state.shuffle) R.string.cd_shuffle_on else R.string.cd_shuffle_off),
            state.shuffle, leading = true, onClick = { app.player.toggleShuffle() }, scheme = scheme,
        )
        GroupToggle(
            if (state.repeat == QueueOps.Repeat.ONE) R.drawable.ic_repeat_1 else R.drawable.ic_repeat,
            stringResource(
                when (state.repeat) {
                    QueueOps.Repeat.OFF -> R.string.cd_repeat_off
                    QueueOps.Repeat.ALL -> R.string.cd_repeat_all
                    QueueOps.Repeat.ONE -> R.string.cd_repeat_one
                }
            ),
            state.repeat != QueueOps.Repeat.OFF, leading = false, onClick = { app.player.cycleRepeat() }, scheme = scheme,
        )
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
/**
 * One button of the bottom groups: surface container lowest (white in the light theme, the darkest
 * surface in the dark one), never the cover's colour; a toggle that is on takes primary.
 */
private fun GroupToggle(icon: Int, label: String, on: Boolean, leading: Boolean, onClick: () -> Unit, scheme: androidx.compose.material3.ColorScheme) {
    val d = androidx.compose.material3.ButtonGroupDefaults
    val shapes = if (leading) androidx.compose.material3.IconButtonDefaults.shapes(d.connectedLeadingButtonShape, d.connectedLeadingButtonPressShape)
    else androidx.compose.material3.IconButtonDefaults.shapes(d.connectedTrailingButtonShape, d.connectedTrailingButtonPressShape)
    // Roles from the player's cover scheme, so the group follows the page colour: off is the page ink at
    // 12 % (like the format chip), on is filled primary (like previous / next).
    val ink = if (on) scheme.onPrimary else scheme.onPrimaryContainer
    androidx.compose.material3.FilledIconButton(
        onClick = onClick, shapes = shapes,
        colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(containerColor = if (on) scheme.primary else scheme.onPrimaryContainer.copy(alpha = 0.12f), contentColor = ink),
        modifier = Modifier.size(width = 56.dp, height = 48.dp).semantics { contentDescription = label },
    ) { RIcon(icon, null, tint = ink, size = 24.dp) }
}

/**
 * Media volume (the phone's music stream): Material slider, extra-small size (16 dp track,
 * 44 dp handle), with the volume icons at both ends. Follows the volume keys too.
 */
@Composable
private fun VolumeSlider(scheme: androidx.compose.material3.ColorScheme) {
    val c = Rosto.colors
    val context = LocalContext.current
    val audio = remember { context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager }
    val max = remember { audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var level by remember { mutableFloatStateOf(audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) / max.toFloat()) }
    DisposableEffect(Unit) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(ctx: android.content.Context?, intent: android.content.Intent?) {
                level = audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) / max.toFloat()
            }
        }
        androidx.core.content.ContextCompat.registerReceiver(
            context, receiver, android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    val label = stringResource(R.string.volume)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
        RIcon(R.drawable.ic_volume_down, null, tint = c.textSecondary, size = 24.dp)
        androidx.compose.material3.Slider(
            value = level,
            onValueChange = {
                level = it
                audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, (it * max).roundToInt(), 0)
            },
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = scheme.primary, activeTrackColor = scheme.primary, inactiveTrackColor = scheme.onPrimaryContainer.copy(alpha = 0.2f),
            ),
            modifier = Modifier.weight(1f).semantics { contentDescription = label },
        )
        RIcon(R.drawable.ic_volume_up, null, tint = c.textSecondary, size = 24.dp)
    }
}

/**
 * The cover as the Material carousel (one picture at a time, 28 dp corners, 8 dp apart): its
 * neighbours are the previous and next songs of the queue, and a swipe that settles on one
 * plays it. When the song changes elsewhere, the carousel follows. No buttons on the picture.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
private fun CoverCarousel(
    state: PlayerState,
    onSettle: (Int) -> Unit,
    onDoubleTap: () -> Unit,
    sharedScope: SharedTransitionScope,
    visibilityScope: AnimatedVisibilityScope,
    modifier: Modifier = Modifier,
) {
    val app = LocalApp.current
    val queue = state.queue
    if (queue.isEmpty()) return
    val index = state.index.coerceIn(0, queue.lastIndex)
    val carousel = androidx.compose.material3.carousel.rememberCarouselState(initialItem = index) { queue.size }
    val reduceMotion = LocalReduceMotion.current
    // Song changed by the buttons, the notification or the queue: move the carousel to it.
    LaunchedEffect(index, queue.size) {
        if (carousel.currentItem != index && !carousel.isScrollInProgress) {
            if (reduceMotion) carousel.scrollToItem(index) else carousel.animateScrollToItem(index)
        }
    }
    // The user settled on another picture: play that song.
    LaunchedEffect(carousel) {
        snapshotFlow { carousel.isScrollInProgress to carousel.currentItem }.collect { (moving, item) ->
            val now = app.playerState.value.index
            if (!moving && item != now && item in queue.indices) {
                onSettle(item)
                if (app.playerState.value.shuffle) { if (item > now) app.player.next() else app.player.previous() }
                else app.player.skipTo(item)
            }
        }
    }
    val current = queue[index]
    val motion = com.rostomusic.app.ui.common.rememberAlbumMotion(current)
    // The mini-player's cover flies here when the player opens (cover mode only; vinyl mode
    // has its own shared element in PlayerVisualArea). The whole carousel viewport is the
    // shared element: its bounds are the cover's bounds.
    val sharedCover = with(sharedScope) {
        Modifier.sharedElement(rememberSharedContentState("cover"), visibilityScope)
    }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        val shape = RoundedCornerShape(28.dp)
        Box(Modifier.size(side).clip(shape).testTag("playerCover").then(sharedCover)) {
            androidx.compose.material3.carousel.HorizontalUncontainedCarousel(
                state = carousel,
                itemWidth = side,
                modifier = Modifier.fillMaxSize(),
                itemSpacing = Space.x2,
                flingBehavior = androidx.compose.material3.carousel.CarouselDefaults.singleAdvanceFlingBehavior(carousel),
            ) { i ->
                Box(
                    Modifier.fillMaxSize().maskClip(shape)
                        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { onDoubleTap() }) },
                ) {
                    // The playing song's animated cover replaces its still picture (never shown first).
                    if (i != index || motion.showStill) CoverArt(queue[i], Modifier.fillMaxSize(), radius = 0.dp)
                    // Only here does the animation stop with the music.
                    if (i == index) com.rostomusic.app.ui.common.MotionLayer(motion, followMusic = true)
                }
            }
        }
    }
}

/** Remaining time of the sleep timer, shown next to its menu entry. */
@Composable
private fun sleepStatus(state: SleepState): String {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state) {
        while (state is SleepState.Until) {
            now = System.currentTimeMillis()
            kotlinx.coroutines.delay(1000)
        }
    }
    return when (state) {
        SleepState.Off -> stringResource(R.string.off)
        SleepState.EndOfTrack -> stringResource(R.string.sleep_end_of_track_short)
        is SleepState.Until -> formatDuration((state.endAt - now).coerceAtLeast(0))
    }
}

private fun formatSpeed(speed: Float): String =
    (if (speed % 1f == 0f) speed.toInt().toString() else "%.2f".format(speed).trimEnd('0')) + "×"

@Composable
private fun PlayerTag(text: String, scheme: androidx.compose.material3.ColorScheme) {
    Text(
        text, style = Rosto.type.caption, color = scheme.onPrimaryContainer, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(scheme.onPrimaryContainer.copy(alpha = 0.12f)).padding(horizontal = Space.x2, vertical = Space.x1),
    )
}

/**
 * Seek bar and times. Its own composable: it reads the position (5 updates a second) so that only this
 * block recomposes, not the title, transport and volume around it.
 */
@Composable
private fun PlayerProgress(
    song: Song,
    state: PlayerState,
    wave: FloatArray,
    scheme: androidx.compose.material3.ColorScheme,
    details: com.rostomusic.app.data.tags.AudioDetails?,
    onInfo: () -> Unit,
) {
    val app = LocalApp.current
    val settings = LocalSettings.current
    val c = Rosto.colors
    val position by rememberPosition(app.player, song.id, state.isPlaying)
    // Progress in on-primary-container, its track the same ink at 20 % (PixelPlayer's roles).
    val ink = scheme.onPrimaryContainer
    if (settings.progressStyle == ProgressStyle.WAVE) {
        WaveSeekBar(wave, position, state.duration, { app.player.seekTo(it) }, active = ink, track = ink.copy(alpha = 0.2f))
    } else {
        LineSeekBar(position, state.duration, { app.player.seekTo(it) }, playing = state.isPlaying, active = ink, track = ink.copy(alpha = 0.2f))
    }
    // The format tags alone, centred: one tap to the song's info page.
    val dolby = ReleaseInfo.dolbyLabel(details?.codecMime)
    val bitDepth = com.rostomusic.app.core.design.LocalSongQuality.current[song.id]?.bitDepth ?: 0
    val detail = remember(details, bitDepth) {
        com.rostomusic.app.domain.AudioQuality.playerDetail(
            bits = details?.bitsPerSample?.takeIf { it > 0 } ?: bitDepth,
            sampleRate = details?.sampleRate ?: 0,
        )
    }
    val infoLabel = stringResource(R.string.song_info)
    // Start-aligned under the title and artist; each tag is its own button (own ripple, 48 dp tall target).
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(Space.x2), verticalAlignment = Alignment.CenterVertically,
    ) {
        // Dolby: its double-D mark, "+" for Digital Plus (and Atmos, carried in it); otherwise the format.
        TagButton(dolby ?: song.format, infoLabel, onInfo) {
            if (dolby != null) DolbyTag(plus = dolby.endsWith("Plus") || dolby.endsWith("Atmos"), scheme) else PlayerTag(song.format, scheme)
        }
        if (detail.isNotEmpty()) TagButton(detail, infoLabel, onInfo) { PlayerTag(detail, scheme) }
    }
}

/** One tag as its own button, the ripple clipped to the tag's 8 dp shape. */
@Composable
private fun TagButton(spoken: String, infoLabel: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    // minimumInteractiveComponentSize: touches up to 48 dp around the tag reach it; the ripple stays on the tag.
    Box(
        Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(8.dp))
            .clickable(onClickLabel = infoLabel, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = spoken },
    ) { content() }
}

/** Dolby's double-D mark, with "+" for Dolby Digital Plus, in the player's tag style. */
@Composable
private fun DolbyTag(plus: Boolean, scheme: androidx.compose.material3.ColorScheme) {
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).background(scheme.onPrimaryContainer.copy(alpha = 0.12f)).padding(horizontal = Space.x2, vertical = Space.x1),
        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_dolby), null, Modifier.width(18.dp).height(12.dp), scheme.onPrimaryContainer)
        if (plus) Text("+", style = Rosto.type.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = scheme.onPrimaryContainer)
    }
}

@Composable
private fun BookmarksSheet(vm: PlayerViewModel, songId: Long, isPlaying: Boolean, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val position by rememberPosition(app.player, songId, isPlaying)
    val bookmarks by vm.bookmarks.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    RostoSheet(onDismiss) {
        SheetTitle(stringResource(R.string.bookmarks), stringResource(R.string.bookmarks_hint))
        Column(Modifier.navigationBarsPadding().padding(bottom = Space.x3)) {
            SheetItem(
                R.drawable.ic_plus, stringResource(R.string.bookmark_add_at, formatDuration(position)), { adding = true },
                tint = Rosto.colors.accentText,
            )
            for (b in bookmarks) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        SheetItem(R.drawable.ic_bookmark, b.label.ifEmpty { formatDuration(b.positionMs) }, {
                            app.player.seekTo(b.positionMs)
                            onDismiss()
                        }, trailing = formatDuration(b.positionMs))
                    }
                    IconBtn(R.drawable.ic_trash_2, stringResource(R.string.delete), { vm.deleteBookmark(b) }, tint = Rosto.colors.textMuted, iconSize = 18.dp)
                    Spacer(Modifier.width(Space.x2))
                }
            }
        }
    }
    if (adding) {
        TextInputDialog(
            title = stringResource(R.string.bookmark_new),
            placeholder = stringResource(R.string.bookmark_label),
            confirmLabel = stringResource(R.string.save),
            initial = formatDuration(position),
            onDismiss = { adding = false },
            onConfirm = {
                vm.addBookmark(it)
                adding = false
            },
        )
    }
}


/**
 * The colour stops of the cover's melt into [bg]: transparent until 80 % of the height, then a
 * smoothstep ramp to opaque at 97 %, opaque to the end. A two-stop linear ramp over a short
 * distance shows a visible edge; the eased ramp does not.
 */
internal fun coverMeltStops(bg: Color): Array<Pair<Float, Color>> {
    val start = 0.80f
    val end = 0.97f
    val steps = 12
    val ramp = (0..steps).map { i ->
        val t = i / steps.toFloat()
        val eased = t * t * (3f - 2f * t)
        (start + (end - start) * t) to bg.copy(alpha = eased)
    }
    return (listOf(0f to bg.copy(alpha = 0f)) + ramp + listOf(1f to bg)).toTypedArray()
}

/** Queue and audio output as an M3 Expressive connected button group (2 dp apart, inner corners squared). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QueueOutputGroup(scheme: androidx.compose.material3.ColorScheme, onQueue: () -> Unit, onOutput: () -> Unit) {
    // Like shuffle/repeat: roles of the cover's scheme.
    val d = androidx.compose.material3.ButtonGroupDefaults
    Row(horizontalArrangement = Arrangement.spacedBy(d.ConnectedSpaceBetween)) {
        GroupToggle(R.drawable.ic_list_music, stringResource(R.string.queue), false, leading = true, onClick = onQueue, scheme = scheme)
        GroupToggle(R.drawable.ic_speaker, stringResource(R.string.audio_output), false, leading = false, onClick = onOutput, scheme = scheme)
    }
}
