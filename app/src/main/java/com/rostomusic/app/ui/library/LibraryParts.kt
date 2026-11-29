@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.rostomusic.app.ui.library

import com.rostomusic.app.core.design.pressScale
import com.rostomusic.app.ui.go
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.rostomusic.app.R
import com.rostomusic.app.core.design.CoverArt
import com.rostomusic.app.core.design.EqualizerBars
import com.rostomusic.app.core.design.IconBtn
import com.rostomusic.app.core.design.LocalReduceMotion
import com.rostomusic.app.core.design.NowPlayingOverlay
import com.rostomusic.app.core.design.PillColors
import com.rostomusic.app.core.design.QualityTag
import com.rostomusic.app.core.design.QualityText
import com.rostomusic.app.core.design.largeText
import com.rostomusic.app.core.design.RIcon
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.Space
import com.rostomusic.app.core.design.addedDate
import com.rostomusic.app.core.design.rememberPillColors
import com.rostomusic.app.core.design.songQuality
import com.rostomusic.app.data.db.Song
import com.rostomusic.app.ui.Routes

/** Contained search bar of the library (Material 3: full width, 56 dp). It opens the search screen. */
@Composable
internal fun LibrarySearchBar(nav: NavController, modifier: Modifier = Modifier) {
    val c = Rosto.colors
    Row(
        modifier.padding(horizontal = Space.screen).fillMaxWidth().height(56.dp)
            .clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(role = Role.Button) { nav.go(Routes.SEARCH) }
            .padding(horizontal = Space.x4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RIcon(R.drawable.ic_search, null, tint = c.textSecondary, size = 24.dp)
        Spacer(Modifier.width(Space.x4))
        Text(stringResource(R.string.library_search_hint), style = Rosto.type.body, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Count, sort, filter and shuffle as Material 3 chips (32 dp, 8 dp corners), then the list / grid switch.
 * The chips scroll sideways on narrow screens; the switch stays at the end.
 */
@Composable
internal fun LibraryToolbar(
    count: String,
    sortLabel: String,
    descending: Boolean,
    onSort: () -> Unit,
    onShuffle: () -> Unit,
    grid: Boolean,
    onGrid: (Boolean) -> Unit,
    filterLabel: String? = null,
    filterOn: Boolean = false,
    onFilter: (Boolean) -> Unit = {},
    edge: androidx.compose.ui.unit.Dp = Space.screen,
    secondFilterLabel: String? = null,
    secondFilterOn: Boolean = false,
    onSecondFilter: (Boolean) -> Unit = {},
) {
    val c = Rosto.colors
    Row(Modifier.fillMaxWidth().padding(start = edge, end = if (edge > 0.dp) Space.x2 else 0.dp, top = Space.x2, bottom = Space.x2), verticalAlignment = Alignment.CenterVertically) {
        val scroll = rememberScrollState()
        Row(
            // The filters scroll sideways: the edge that hides more fades out, so the row reads as one that continues.
            Modifier.weight(1f).scrollFade(scroll).horizontalScroll(scroll),
            horizontalArrangement = Arrangement.spacedBy(Space.x2), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(count, style = Rosto.type.label, color = c.textSecondary, maxLines = 1)
            AssistChip(
                onClick = onSort,
                label = { Text(sortLabel, maxLines = 1) },
                leadingIcon = { RIcon(R.drawable.ic_arrow_up, null, Modifier.rotate(if (descending) 180f else 0f), tint = c.textSecondary, size = 18.dp) },
            )
            if (filterLabel != null) {
                FilterChip(
                    selected = filterOn,
                    onClick = { onFilter(!filterOn) },
                    label = { Text(filterLabel, maxLines = 1) },
                    leadingIcon = if (filterOn) { { RIcon(R.drawable.ic_check, null, size = 18.dp) } } else null,
                )
            }
            if (secondFilterLabel != null) {
                FilterChip(
                    selected = secondFilterOn,
                    onClick = { onSecondFilter(!secondFilterOn) },
                    label = { Text(secondFilterLabel, maxLines = 1) },
                    leadingIcon = if (secondFilterOn) { { RIcon(R.drawable.ic_check, null, size = 18.dp) } } else null,
                )
            }
            AssistChip(
                onClick = onShuffle,
                label = { Text(stringResource(R.string.shuffle), maxLines = 1) },
                leadingIcon = { RIcon(R.drawable.ic_shuffle, null, tint = c.textSecondary, size = 18.dp) },
            )
        }
        IconBtn(
            if (grid) R.drawable.ic_list else R.drawable.ic_layout_grid,
            stringResource(if (grid) R.string.view_list else R.string.view_grid),
            { onGrid(!grid) }, tint = c.textPrimary, size = 40.dp, iconSize = 24.dp,
        )
    }
}

/** Month header above the songs added that month (sort by date added). */
@Composable
internal fun MonthHeader(text: String, edge: androidx.compose.ui.unit.Dp = Space.screen) {
    Text(
        text, style = Rosto.type.bodyStrong, color = Rosto.colors.accentText,
        modifier = Modifier.padding(start = edge, end = edge, top = Space.x4, bottom = Space.x2),
    )
}

/**
 * A song of the library as a Material 3 Expressive segmented list item: 16 dp outer corners, 4 dp
 * between items of the same group. The playing song morphs into a full pill in the colours of its
 * cover (primary container of the cover's scheme), its cover goes round and the bars play.
 * The row and its play button are side by side, never one inside the other.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibrarySongCard(
    song: Song,
    first: Boolean,
    last: Boolean,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
    /** False when a wrapper (swipe to reveal) already keeps the screen margins. */
    inset: Boolean = true,
    /** False when every song of the list has the same quality. */
    showQuality: Boolean = true,
    /** The date added, shown only when the list is sorted by it. */
    showDate: Boolean = true,
    /** Text shown after the artist in place of the date (the history's "il y a 3 minutes"). */
    detail: String? = null,
) {
    val c = Rosto.colors
    val reduce = LocalReduceMotion.current
    val spatial = if (reduce) snap() else MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.Dp>()
    val pill = rememberPillColors(if (isCurrent) song.artUri else null, PillColors(MaterialTheme.colorScheme.surfaceContainer, c.textPrimary, c.textSecondary))
    val top = if (first) 16.dp else 4.dp
    val bottom = if (last) 16.dp else 4.dp
    val coverCorner = 8.dp
    // The playing song keeps the size and shape of the other cards: only its colours change.
    val edge = if (inset) Space.screen else 0.dp
    val menuLabel = stringResource(R.string.more_options)
    val press = remember { MutableInteractionSource() }
    Row(
        modifier.padding(horizontal = edge).pressScale(press).fillMaxWidth()
            .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
            .background(pill.container)
            .padding(end = Space.x3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).heightIn(min = 64.dp)
                .combinedClickable(press, LocalIndication.current, role = Role.Button, onLongClick = onMenu, onClick = onClick)
                .semantics { customActions = listOf(CustomAccessibilityAction(menuLabel) { onMenu(); true }) }
                .padding(start = Space.x3, top = Space.x2, bottom = Space.x2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverArt(song, Modifier.size(48.dp), coverCorner)
            Spacer(Modifier.width(Space.x3))
            Column(Modifier.weight(1f)) {
                Text(song.title, style = Rosto.type.bodyStrong, color = pill.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // One line under the title: artist · date, never cut by anything beside it.
                val date = detail ?: if (showDate) addedDate(song) else ""
                val artist = song.artist.ifEmpty { stringResource(R.string.unknown_artist) }
                val openArtists = com.rostomusic.app.core.design.LocalOpenArtists.current
                val names = androidx.compose.runtime.remember(song.artist) { com.rostomusic.app.domain.ArtistNames.split(song.artist) }
                Text(
                    if (date.isEmpty()) artist else "$artist · $date", style = Rosto.type.label,
                    color = pill.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = if (names.isEmpty()) Modifier else Modifier.clickable(
                        onClickLabel = stringResource(R.string.cd_open_artist), role = androidx.compose.ui.semantics.Role.Button,
                    ) { openArtists(names) },
                )
                if (showQuality && largeText()) QualityText(songQuality(song), pill.secondary)
            }
            if (isCurrent) EqualizerBars(isPlaying, Modifier.padding(horizontal = Space.x2), color = pill.content)
            // The quality is information, not a control: quiet text at the end of the row.
            if (showQuality && !largeText()) QualityText(songQuality(song), pill.secondary, Modifier.padding(start = Space.x2))
        }
        // The row itself plays (or pauses the current song); its other actions sit in the menu.
        IconBtn(R.drawable.ic_ellipsis, menuLabel, onMenu, tint = pill.secondary)
    }
}

/**
 * A song of the grid view: cover with its quality on top and a play button in the corner. The
 * cover and the button are siblings, so no button sits inside another click.
 */
@Composable
internal fun LibrarySongTile(song: Song, isCurrent: Boolean, isPlaying: Boolean, onClick: () -> Unit, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    val c = Rosto.colors
    Column(modifier) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick)) {
                CoverArt(song, Modifier.fillMaxSize(), 0.dp)
                if (isCurrent) NowPlayingOverlay(isPlaying, Modifier.fillMaxSize())
            }
            QualityTag(songQuality(song), Modifier.align(Alignment.TopStart).padding(Space.x2))
            IconBtn(
                if (isCurrent && isPlaying) R.drawable.ic_pause_filled else R.drawable.ic_play_filled,
                stringResource(if (isCurrent && isPlaying) R.string.cd_pause else R.string.cd_play),
                onPlay, Modifier.align(Alignment.BottomEnd),
                tint = c.onAccentContainer, container = c.accentContainer, size = 40.dp, iconSize = 20.dp,
            )
        }
        Spacer(Modifier.height(Space.x2))
        Text(song.title, style = Rosto.type.bodyStrong, color = if (isCurrent) c.accentText else c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val openArtists = com.rostomusic.app.core.design.LocalOpenArtists.current
        val names = androidx.compose.runtime.remember(song.artist) { com.rostomusic.app.domain.ArtistNames.split(song.artist) }
        Text(
            song.artist.ifEmpty { stringResource(R.string.unknown_artist) }, style = Rosto.type.label, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = if (names.isEmpty()) Modifier else Modifier.clickable(
                onClickLabel = stringResource(R.string.cd_open_artist), role = androidx.compose.ui.semantics.Role.Button,
            ) { openArtists(names) },
        )
    }
}

/** "Novembre 2026" for a date in milliseconds, sentence case. */
internal fun monthLabel(ms: Long): String {
    if (ms <= 0) return ""
    val s = java.text.SimpleDateFormat("LLLL yyyy", java.util.Locale.FRANCE).format(java.util.Date(ms))
    return s.replaceFirstChar { it.titlecase(java.util.Locale.FRANCE) }
}

/** Fades the start and end of a sideways scrolling row (24 dp) on the side where more is hidden. */
internal fun Modifier.scrollFade(scroll: androidx.compose.foundation.ScrollState): Modifier =
    graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val w = 24.dp.toPx()
            if (scroll.value > 0) drawRect(
                androidx.compose.ui.graphics.Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = 0f, endX = w),
                size = androidx.compose.ui.geometry.Size(w, size.height), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
            )
            if (scroll.value < scroll.maxValue) drawRect(
                androidx.compose.ui.graphics.Brush.horizontalGradient(0f to Color.Black, 1f to Color.Transparent, startX = size.width - w, endX = size.width),
                topLeft = androidx.compose.ui.geometry.Offset(size.width - w, 0f), size = androidx.compose.ui.geometry.Size(w, size.height),
                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
            )
        }
