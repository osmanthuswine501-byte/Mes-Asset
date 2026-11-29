@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.rostomusic.app.ui.player

import kotlinx.coroutines.launch
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ripple
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rostomusic.app.R
import com.rostomusic.app.data.db.Song
import com.rostomusic.app.core.design.CoverArt
import com.rostomusic.app.core.design.IconBtn
import com.rostomusic.app.core.design.LocalReduceMotion
import com.rostomusic.app.core.design.Radius
import com.rostomusic.app.core.design.RIcon
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.pressScale
import com.rostomusic.app.core.design.Space
import com.rostomusic.app.core.design.rememberHaptic
import com.rostomusic.app.playback.PlayerConnection
import com.rostomusic.app.playback.PlayerState
import com.rostomusic.app.ui.LocalApp
import com.rostomusic.app.ui.Routes
import kotlinx.coroutines.delay

val BottomBarHeight = 64.dp
val MiniPlayerHeight = 68.dp

/** Polls the playback position a few times per second while the caller is on screen.
 * While paused the position cannot move (except on seek), so it is only re-read once a second. */
@Composable
fun rememberPosition(player: PlayerConnection, songId: Long?, isPlaying: Boolean = true): State<Long> =
    produceState(player.position, songId, isPlaying) {
        while (true) {
            value = player.position
            delay(if (isPlaying) 200 else 1000)
        }
    }

/** A record that spins while music plays and coasts to a stop on pause. */
@Composable
fun Vinyl(song: Song?, seed: String, spinning: Boolean, modifier: Modifier = Modifier) {
    val c = Rosto.colors
    val reduce = LocalReduceMotion.current
    val angle = remember { Animatable(0f) }
    var wasSpinning by remember { mutableStateOf(false) }
    LaunchedEffect(spinning, reduce) {
        if (reduce) return@LaunchedEffect
        if (spinning) {
            wasSpinning = true
            while (true) {
                angle.snapTo(angle.value % 360f)
                angle.animateTo(angle.value + 360f, tween(9000, easing = LinearEasing))
            }
        } else if (wasSpinning) {
            wasSpinning = false
            angle.animateTo(angle.value + 28f, tween(900, easing = LinearOutSlowInEasing))
        }
    }
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = angle.value }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2
                drawCircle(c.vinyl, r)
                var f = 0.50f
                while (f < 0.97f) {
                    drawCircle(c.vinylGroove, r * f, style = Stroke(1f))
                    f += 0.045f
                }
            }
            if (song != null) CoverArt(song, Modifier.fillMaxSize(0.40f), radius = Radius.disc) else CoverArt(-1, seed, Modifier.fillMaxSize(0.40f), radius = Radius.disc)
            Box(Modifier.fillMaxSize(0.045f).clip(CircleShape).background(c.card))
        }
        // The light catching the record stays still while the record turns.
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            val inset = r * 0.04f
            val arcSize = Size((r - inset) * 2, (r - inset) * 2)
            val topLeft = Offset(center.x - r + inset, center.y - r + inset)
            drawArc(Color.White.copy(alpha = 0.06f), -62f, 34f, true, topLeft, arcSize)
            drawArc(Color.White.copy(alpha = 0.06f), 118f, 34f, true, topLeft, arcSize)
        }
    }
}

/** Tonearm drawn over the top right of the record; it lifts away on pause. */
@Composable
fun Tonearm(onRecord: Boolean, modifier: Modifier = Modifier) {
    val c = Rosto.colors
    val reduce = LocalReduceMotion.current
    val angle by animateFloatAsState(if (onRecord) 20f else -4f, if (reduce) snap() else MaterialTheme.motionScheme.defaultSpatialSpec(), label = "arm")
    Canvas(modifier) {
        val pivot = Offset(size.width * 0.90f, size.height * 0.07f)
        val length = size.height * 0.50f
        val stroke = size.width * 0.018f
        rotate(angle, pivot) {
            drawLine(c.textMuted, pivot, Offset(pivot.x, pivot.y + length), stroke, StrokeCap.Round)
            drawRoundRect(
                c.textSecondary,
                topLeft = Offset(pivot.x - stroke * 1.6f, pivot.y + length - stroke),
                size = Size(stroke * 3.2f, stroke * 5.5f),
                cornerRadius = CornerRadius(stroke, stroke),
            )
        }
        drawCircle(c.card, size.width * 0.05f, pivot)
        drawCircle(c.textMuted, size.width * 0.05f, pivot, style = Stroke(stroke * 0.6f))
        drawCircle(c.textMuted, size.width * 0.016f, pivot)
    }
}

/** Shared gesture surface for the two progress styles: tap or drag to seek. */
@Composable
private fun SeekSurface(
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    height: Dp,
    modifier: Modifier = Modifier,
    under: @Composable androidx.compose.foundation.layout.BoxScope.(fraction: Float) -> Unit = {},
    draw: DrawScope.(fraction: Float) -> Unit,
) {
    var dragFraction by remember { mutableFloatStateOf(-1f) }
    val duration = durationMs.coerceAtLeast(1)
    val fraction = if (dragFraction >= 0f) dragFraction else (positionMs.toFloat() / duration).coerceIn(0f, 1f)
    val currentOnSeek by rememberUpdatedState(onSeek)
    val currentDuration by rememberUpdatedState(duration)
    val description = stringResource(R.string.cd_seek)
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                setProgress { target ->
                    currentOnSeek((target.coerceIn(0f, 1f) * currentDuration).toLong())
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    currentOnSeek(((offset.x / size.width).coerceIn(0f, 1f) * currentDuration).toLong())
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset -> dragFraction = (offset.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = {
                        if (dragFraction >= 0f) currentOnSeek((dragFraction * currentDuration).toLong())
                        dragFraction = -1f
                    },
                    onDragCancel = { dragFraction = -1f },
                ) { change, _ ->
                    change.consume()
                    dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        under(fraction)
        Canvas(Modifier.matchParentSize()) { draw(fraction) }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LineSeekBar(
    positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit, modifier: Modifier = Modifier, playing: Boolean = false,
    active: Color = Rosto.colors.accent, track: Color = Rosto.colors.surfaceAlt,
) {
    // The Material wavy progress indicator (same as the mini-player); the surface keeps seek gestures and slider semantics.
    SeekSurface(positionMs, durationMs, onSeek, 36.dp, modifier, under = { fraction ->
        WavyProgress(fraction, playing, active, track, Modifier.fillMaxWidth())
    }) { fraction ->
        // Handle: a tall pill in the gap between the played part and the track, as in the Expressive slider.
        val x = size.width * fraction
        drawRoundRect(active, Offset((x - 2.dp.toPx()).coerceIn(0f, size.width - 4.dp.toPx()), size.height / 2 - 11.dp.toPx()), Size(4.dp.toPx(), 22.dp.toPx()), CornerRadius(2.dp.toPx()))
    }
}

/** M3 Expressive linear wavy indicator: 4dp stroke, 3dp amplitude, 40dp wavelength, 4dp stop indicator. Flat while paused. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WavyProgress(fraction: Float, playing: Boolean, color: Color, trackColor: Color, modifier: Modifier = Modifier) {
    val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = with(androidx.compose.ui.platform.LocalDensity.current) { 4.dp.toPx() }, cap = StrokeCap.Round)
    androidx.compose.material3.LinearWavyProgressIndicator(
        progress = { fraction },
        modifier = modifier,
        color = color,
        trackColor = trackColor,
        stroke = stroke,
        trackStroke = stroke,
        stopSize = 4.dp,
        amplitude = { if (playing) 1f else 0f },
        wavelength = 40.dp,
    )
}

@Composable
fun WaveSeekBar(
    bars: FloatArray, positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit, modifier: Modifier = Modifier,
    active: Color = Rosto.colors.accent, track: Color = Rosto.colors.surfaceAlt,
) {
    SeekSurface(positionMs, durationMs, onSeek, 56.dp, modifier) { fraction ->
        if (bars.isEmpty()) return@SeekSurface
        val slot = size.width / bars.size
        val w = (slot * 0.55f).coerceAtLeast(2f)
        for ((i, v) in bars.withIndex()) {
            val h = (size.height * v.coerceIn(0.08f, 1f)).coerceAtLeast(w)
            val x = slot * i + (slot - w) / 2
            val played = (i + 0.5f) / bars.size <= fraction
            drawRoundRect(
                if (played) active else track,
                topLeft = Offset(x, (size.height - h) / 2),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2, w / 2),
            )
        }
    }
}

/** The dock's progress line; reads the position itself so the rest of the mini player does not recompose 5 times a second. */
@Composable
private fun MiniProgress(state: PlayerState, songId: Long, color: Color, track: Color, modifier: Modifier) {
    val position by rememberPosition(LocalApp.current.player, songId, state.isPlaying)
    val fraction = if (state.duration > 0) (position.toFloat() / state.duration).coerceIn(0f, 1f) else 0f
    WavyProgress(fraction, state.isPlaying, color, track, modifier)
}

/**
 * Top part of the bottom dock: a thin straight progress line, the cover, title (with the "E" badge),
 * artist, then Play/Pause, a circle when paused and a rounded square when playing, and Next.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MiniPlayer(
    state: PlayerState,
    sharedScope: SharedTransitionScope,
    visibilityScope: AnimatedVisibilityScope,
    onExpand: () -> Unit,
) {
    val song = state.song ?: return
    val app = LocalApp.current
    val c = Rosto.colors
    val explicit = com.rostomusic.app.core.design.LocalSongQuality.current[song.id]?.explicit == true
    // Play / pause and the progress follow the colour of the playing song's cover (its Material roles).
    val tint = com.rostomusic.app.core.design.rememberPillColors(
        song.artUri, com.rostomusic.app.core.design.PillColors(c.accentContainer, c.onAccentContainer, c.textSecondary, c.accent, c.onAccent),
    )
    Column(
        Modifier
            .fillMaxWidth()
            .height(MiniPlayerHeight)
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(onDragStart = { total = 0f }, onDragEnd = { if (total < -40f) onExpand() }) { _, dy -> total += dy }
            }
    ) {
        MiniProgress(state, song.id, tint.accent, c.surfaceAlt, Modifier.padding(start = Space.x6, end = Space.x6, top = Space.x2).fillMaxWidth())
        Row(Modifier.weight(1f).padding(start = Space.x4, end = Space.x2), verticalAlignment = Alignment.CenterVertically) {
          // Only the cover and the title open the player; the buttons beside them are not nested inside the click.
          Row(Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Button, onClick = onExpand), verticalAlignment = Alignment.CenterVertically) {
            val coverModifier = with(sharedScope) {
                Modifier.size(48.dp).sharedElement(rememberSharedContentState("cover"), visibilityScope)
            }
            CoverArt(song, coverModifier)
            Spacer(Modifier.width(Space.x3))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        song.title, style = Rosto.type.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (explicit) {
                        Spacer(Modifier.width(6.dp))
                        com.rostomusic.app.core.design.ExplicitBadge()
                    }
                }
                val openArtists = com.rostomusic.app.core.design.LocalOpenArtists.current
                val names = androidx.compose.runtime.remember(song.artist) { com.rostomusic.app.domain.ArtistNames.split(song.artist) }
                Text(
                    song.artist.ifEmpty { stringResource(R.string.unknown_artist) }, style = Rosto.type.label,
                    color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = if (names.isEmpty()) Modifier else Modifier.clickable(
                        onClickLabel = stringResource(R.string.cd_open_artist), role = androidx.compose.ui.semantics.Role.Button,
                    ) { openArtists(names) },
                )
            }
          }
            Spacer(Modifier.width(Space.x2))
            PlayPauseMorph(state.isPlaying, size = 48.dp, tonal = true, container = tint.container, content = tint.content) { app.player.toggle() }
            IconBtn(R.drawable.ic_skip_forward_filled, stringResource(R.string.cd_next), { app.player.next() }, tint = c.textPrimary, iconSize = 26.dp)
        }
    }
}

/** Material 3 Expressive play button: a circle when paused, morphing to a rounded square while playing. */
@Composable
fun PlayPauseMorph(playing: Boolean, size: Dp = 52.dp, tonal: Boolean = false, container: Color? = null, content: Color? = null, onClick: () -> Unit) {
    val c = Rosto.colors
    val reduce = LocalReduceMotion.current
    val corner = animateDpAsState(
        if (playing) size * 0.3f else size / 2,
        if (reduce) snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "morph",
    ).value.coerceAtLeast(0.dp)
    val label = stringResource(if (playing) R.string.nav_pause else R.string.nav_play)
    val press = remember { MutableInteractionSource() }
    Box(
        Modifier.pressScale(press).size(size).clip(RoundedCornerShape(corner)).background(container ?: if (tonal) c.accentContainer else c.accent)
            .clickable(press, androidx.compose.foundation.LocalIndication.current, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        RIcon(if (playing) R.drawable.ic_pause_filled else R.drawable.ic_play_filled, null, tint = content ?: if (tonal) c.onAccentContainer else c.onAccent, size = size * 0.46f)
    }
}

/** A bottom tab: [pattern] is its route template, [target] the route to open. */
data class Tab(val pattern: String, val target: String)

private data class NavTab(val tab: Tab, val label: Int, val icon: Int, val iconSelected: Int)

private val NAV_TABS = listOf(
    NavTab(Tab(Routes.HOME, Routes.HOME), R.string.nav_home, R.drawable.ic_nav_home, R.drawable.ic_nav_home_filled),
    NavTab(Tab(Routes.LIBRARY, Routes.library()), R.string.nav_library, R.drawable.ic_nav_library, R.drawable.ic_nav_library_filled),
    NavTab(Tab(Routes.ARTISTS, Routes.ARTISTS), R.string.nav_artists, R.drawable.ic_nav_artists, R.drawable.ic_nav_artists_filled),
    NavTab(Tab(Routes.SETTINGS, Routes.SETTINGS), R.string.nav_settings, R.drawable.ic_settings, R.drawable.ic_settings),
)

/** Material 3 Expressive short navigation bar: 64 dp, an icon above a label, the active tab in a pill. */
@Composable
fun BottomBar(route: String?, onNavigate: (Tab) -> Unit) {
    val c = Rosto.colors
    val haptic = rememberHaptic()
    // The dock behind it gives the background and the system bar padding.
    androidx.compose.material3.ShortNavigationBar(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        contentColor = c.textPrimary,
        windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
    ) {
        for (t in NAV_TABS) {
            val selected = route == t.tab.pattern
            val label = stringResource(t.label)
            androidx.compose.material3.ShortNavigationBarItem(
                selected = selected,
                onClick = { if (!selected) haptic(); onNavigate(t.tab) },
                icon = { RIcon(if (selected) t.iconSelected else t.icon, null, tint = if (selected) c.textPrimary else c.textSecondary, size = 24.dp) },
                label = {
                    // With very large text the label shrinks to fit its column instead of being cut ("Biblioth…").
                    val style = if (selected) MaterialTheme.typography.labelMediumEmphasized else Rosto.type.caption
                    Text(
                        label, style = style, maxLines = 1,
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = style.fontSize),
                    )
                },
                colors = androidx.compose.material3.ShortNavigationBarItemDefaults.colors(
                    selectedIconColor = c.textPrimary,
                    selectedTextColor = c.textPrimary,
                    selectedIndicatorColor = c.accentContainer,
                    unselectedIconColor = c.textSecondary,
                    unselectedTextColor = c.textSecondary,
                ),
            )
        }
    }
}

/** The same five tabs as [BottomBar], as a Material 3 navigation rail for windows 600 dp wide and more. */
@Composable
fun SideRail(route: String?, onNavigate: (Tab) -> Unit, modifier: Modifier = Modifier) {
    val c = Rosto.colors
    val haptic = rememberHaptic()
    androidx.compose.material3.NavigationRail(
        modifier = modifier,
        containerColor = c.card,
        contentColor = c.textPrimary,
    ) {
        Spacer(Modifier.weight(1f))
        for (t in NAV_TABS) {
            val selected = route == t.tab.pattern
            androidx.compose.material3.NavigationRailItem(
                selected = selected,
                onClick = { if (!selected) haptic(); onNavigate(t.tab) },
                icon = { RIcon(if (selected) t.iconSelected else t.icon, null, tint = if (selected) c.textPrimary else c.textSecondary, size = 24.dp) },
                label = { Text(stringResource(t.label), style = Rosto.type.caption, maxLines = 1) },
                alwaysShowLabel = true,
                colors = androidx.compose.material3.NavigationRailItemDefaults.colors(
                    selectedIconColor = c.textPrimary,
                    selectedTextColor = c.textPrimary,
                    indicatorColor = c.accentContainer,
                    unselectedIconColor = c.textSecondary,
                    unselectedTextColor = c.textSecondary,
                ),
            )
        }
        Spacer(Modifier.weight(1f))
    }
}

/**
 * Phone held sideways: the tabs leave the screen and open on demand as a modal expanded navigation
 * rail (Material 3 "hide when collapsed"), over a scrim. A tab, the scrim or back closes it.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ModalTabsRail(route: String?, state: androidx.compose.material3.WideNavigationRailState, onNavigate: (Tab) -> Unit) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val haptic = rememberHaptic()
    androidx.compose.material3.ModalWideNavigationRail(state = state, hideOnCollapse = true) {
        for (t in NAV_TABS) {
            val selected = route == t.tab.pattern
            androidx.compose.material3.WideNavigationRailItem(
                railExpanded = true,
                selected = selected,
                onClick = {
                    if (!selected) { haptic(); onNavigate(t.tab) }
                    scope.launch { state.collapse() }
                },
                icon = { RIcon(if (selected) t.iconSelected else t.icon, null, size = 24.dp) },
                label = { Text(stringResource(t.label), maxLines = 1) },
            )
        }
    }
}
