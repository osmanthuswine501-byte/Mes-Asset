@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.rostomusic.app.core.design

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize

import androidx.compose.foundation.interaction.MutableInteractionSource

import androidx.compose.foundation.LocalIndication

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.rostomusic.app.R
import com.rostomusic.app.data.db.Song
import com.rostomusic.app.data.settings.RowSubtitle

@Composable
fun RIcon(
    @DrawableRes id: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Rosto.colors.textPrimary,
    size: Dp = 22.dp,
) {
    Icon(painterResource(id), contentDescription, modifier.size(size), tint)
}

/** Round icon button with a 48dp touch target. */
@Composable
fun IconBtn(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Rosto.colors.textPrimary,
    container: Color = Color.Transparent,
    size: Dp = Space.touch,
    iconSize: Dp = 22.dp,
    enabled: Boolean = true,
    /** Non-null makes it a toggle button: announced as on or off, and shown on a tonal container when on. */
    toggled: Boolean? = null,
) {
    val press = remember { MutableInteractionSource() }
    val corner = morphCorner(press, rest = size / 2, selected = toggled == true)
    val fill = if (toggled == true) Rosto.colors.accentContainer else container
    val ink = if (toggled == true) Rosto.colors.onAccentContainer else tint
    val action = if (toggled != null) {
        Modifier.toggleable(toggled, press, LocalIndication.current, enabled = enabled, role = Role.Checkbox) { onClick() }
    } else {
        Modifier.clickable(press, LocalIndication.current, enabled = enabled, role = Role.Button, onClick = onClick)
    }
    Box(
        modifier
            // The touch area never drops under 48 dp, even when the drawn circle is smaller.
            .minimumInteractiveComponentSize()
            .pressScale(press)
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(fill)
            .then(action)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        RIcon(icon, null, tint = if (enabled) ink else ink.copy(alpha = 0.4f), size = iconSize)
    }
}

/** Returns a function that gives a short vibration when the user enabled haptics. */
@Composable
fun rememberHaptic(): () -> Unit {
    val haptic = LocalHapticFeedback.current
    val enabled = LocalHapticsEnabled.current
    return remember(haptic, enabled) { { if (enabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress) } }
}

/**
 * Album cover. A stable generated gradient stands in when the file has no artwork. As a [banner] it
 * has no music-note placeholder and starts from the list's copy already in memory.
 */
@Composable
fun CoverArt(albumId: Long, seed: String, modifier: Modifier = Modifier, radius: Dp = Radius.cover, banner: Boolean = false) {
    CoverBox(seed, modifier, radius, placeholderIcon = !banner) {
        if (albumId != -1L) {
            // Android's album art first; when it has none, the picture embedded in the file.
            var model by remember(albumId) { mutableStateOf(Song.albumArtUri(albumId)) }
            val onError = { _: coil.compose.AsyncImagePainter.State.Error -> if (albumId >= 0 && model.scheme != "rostoart") model = Song.embeddedArtUri(albumId) }
            if (banner) {
                FadeInPicture(model, onError, Modifier.fillMaxSize())
            } else {
                AsyncImage(model = model, contentDescription = null, contentScale = ContentScale.Crop, onError = onError, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

/**
 * One song's own cover, never the picture of another song of the same folder. As a [banner] it has
 * no music-note placeholder and starts from the small copy already in memory (the list's cover), so
 * a page banner never flashes empty while the large picture is read.
 */
@Composable
fun CoverArt(song: Song, modifier: Modifier = Modifier, radius: Dp = Radius.cover, banner: Boolean = false) {
    CoverBox(song.album.ifEmpty { song.title }, modifier, radius, placeholderIcon = !banner) {
        if (banner) BannerImage(song.artUri, Modifier.fillMaxSize())
        else AsyncImage(model = song.artUri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

/** A full-width picture that fades in over the page colour as soon as it is ready. */
@Composable
fun BannerImage(model: Any, modifier: Modifier = Modifier) = FadeInPicture(model, null, modifier)

/**
 * The picture is invisible until loaded, then fades in over 200 ms (none when motion is reduced), so
 * it never pops in whole, whether it comes from memory, the disk or the network.
 */
@Composable
private fun FadeInPicture(model: Any, onError: ((coil.compose.AsyncImagePainter.State.Error) -> Unit)?, modifier: Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val request = remember(model) { coil.request.ImageRequest.Builder(context).data(model).crossfade(false).build() }
    var ready by remember(model) { mutableStateOf(false) }
    val alpha by androidx.compose.animation.core.animateFloatAsState(
        if (ready) 1f else 0f,
        if (LocalReduceMotion.current) androidx.compose.animation.core.tween(0) else MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "bannerFade",
    )
    AsyncImage(
        model = request, contentDescription = null, contentScale = ContentScale.Crop,
        onSuccess = { ready = true }, onError = { onError?.invoke(it) },
        modifier = modifier.graphicsLayer { this.alpha = alpha },
    )
}

@Composable
private fun CoverBox(seed: String, modifier: Modifier, requested: Dp, placeholderIcon: Boolean = true, image: @Composable () -> Unit) {
    // Every picture is square with barely rounded corners; 0 stays for full-bleed banners.
    val radius = when (requested) { 0.dp -> 0.dp; Radius.disc -> 500.dp; else -> Radius.image }
    // A missing picture is a calm neutral tile with a discreet note, never a random gradient.
    val c = Rosto.colors
    Box(modifier.clip(RoundedCornerShape(radius)).background(c.surfaceAlt), contentAlignment = Alignment.Center) {
        if (placeholderIcon) Icon(painterResource(R.drawable.ic_music), null, Modifier.fillMaxSize(0.32f), c.textMuted)
        image()
    }
}

/**
 * Opens the tabs when they are hidden (phone held sideways), or null when they are on screen.
 * Set by the app; the screen titles show a menu button when it is there.
 */
val LocalOpenNav = androidx.compose.runtime.staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * Opens an artist from anywhere: the page of the only artist, or the "Choisir un artiste" sheet
 * when the song has several. Set by the app; does nothing in previews.
 */
val LocalOpenArtists = androidx.compose.runtime.staticCompositionLocalOf<(List<String>) -> Unit> { {} }

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    val openNav = LocalOpenNav.current
    val title: @Composable (Modifier) -> Unit = { m ->
        Text(
            text, style = Rosto.type.display, color = Rosto.colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = m.semantics { heading() },
        )
    }
    if (openNav == null) title(modifier)
    else Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        // Tabs hidden: the menu button beside the title opens them.
        IconBtn(R.drawable.ic_menu, stringResource(R.string.cd_open_navigation), openNav, tint = Rosto.colors.textPrimary)
        Spacer(Modifier.width(Space.x2))
        title(Modifier.weight(1f))
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    onAddAll: (() -> Unit)? = null,
    onSeeAll: (() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().padding(start = Space.screen, end = Space.x2).heightIn(min = Space.touch),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title, style = Rosto.type.title, color = Rosto.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (onAddAll != null) {
            IconBtn(R.drawable.ic_list_plus, stringResource(R.string.add_all_to_queue), onAddAll, tint = Rosto.colors.textSecondary)
        }
        if (onSeeAll != null) {
            IconBtn(R.drawable.ic_chevron_right, stringResource(R.string.see_all), onSeeAll, tint = Rosto.colors.textSecondary)
        }
    }
}

@Composable
fun Pill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    container: Color? = null,
) {
    val c = Rosto.colors
    // Material 3 chip: 32 dp tall, 8 dp corners. Selected = tonal container plus a check, so the state
    // never rests on colour alone.
    val bg = if (selected) c.accentContainer else container ?: c.card
    val fg = if (selected) c.onAccentContainer else c.textSecondary
    val press = remember { MutableInteractionSource() }
    Box(
        modifier.pressScale(press).heightIn(min = Space.touch)
            .clickable(press, LocalIndication.current, role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.height(32.dp).clip(RoundedCornerShape(8.dp)).background(bg).padding(horizontal = Space.x3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.x2),
        ) {
            if (selected) RIcon(R.drawable.ic_check, null, tint = fg, size = 18.dp)
            else if (icon != null) RIcon(icon, null, tint = fg, size = 18.dp)
            Text(text, style = Rosto.type.label.copy(fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Medium), color = fg, maxLines = 1)
        }
    }
}

/** Small static label, e.g. the audio format or a genre. */
@Composable
fun Badge(text: String, modifier: Modifier = Modifier, hueSeed: String? = null) {
    val c = Rosto.colors
    val bg: Color
    val fg: Color
    // Genre chips are neutral like every other chip; colour carries no meaning here.
    @Suppress("UNUSED_VARIABLE") val unused = hueSeed
    bg = c.surfaceAlt
    fg = c.textSecondary
    Text(
        text, style = Rosto.type.caption, color = fg, maxLines = 1,
        modifier = modifier.clip(CircleShape).background(bg).padding(horizontal = Space.x2 + 2.dp, vertical = Space.x1),
    )
}

/** Expressive filled button: 56 dp, fully round at rest, springs to a soft square while pressed. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
) {
    val c = Rosto.colors
    val press = remember { MutableInteractionSource() }
    val corner = morphCorner(press)
    Row(
        modifier
            .pressScale(press)
            .height(56.dp)
            .clip(RoundedCornerShape(corner))
            .background(if (enabled) c.accent else c.surfaceAlt)
            .clickable(press, LocalIndication.current, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.x4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x2, Alignment.CenterHorizontally),
    ) {
        val fg = if (enabled) c.onAccent else c.textMuted
        if (icon != null) RIcon(icon, null, tint = fg, size = 20.dp)
        Text(text, style = Rosto.type.bodyStrong, color = fg, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

/** Expressive tonal button: same size and morph as [PrimaryButton], on the tonal container. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    container: Color = Rosto.colors.accentContainer,
) {
    val c = Rosto.colors
    val press = remember { MutableInteractionSource() }
    val corner = morphCorner(press)
    val fg = if (container == c.accentContainer) c.onAccentContainer else c.textPrimary
    Row(
        modifier
            .pressScale(press)
            .height(56.dp)
            .clip(RoundedCornerShape(corner))
            .background(container)
            .clickable(press, LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.x4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x2, Alignment.CenterHorizontally),
    ) {
        if (icon != null) RIcon(icon, null, tint = fg, size = 20.dp)
        Text(text, style = Rosto.type.bodyStrong, color = fg, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

@Composable
fun BentoCard(
    modifier: Modifier = Modifier,
    color: Color = Rosto.colors.card,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    Column(
        modifier
            .then(if (onClick != null) Modifier.pressScale(press) else Modifier)
            .clip(RoundedCornerShape(Radius.tile))
            .background(color)
            .then(if (onClick != null) Modifier.clickable(press, LocalIndication.current, role = Role.Button, onClick = onClick) else Modifier),
        content = content,
    )
}

@Composable
fun TopBar(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().height(64.dp).padding(horizontal = Space.x1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconBtn(R.drawable.ic_chevron_left, stringResource(R.string.back), onBack)
        else Spacer(Modifier.width(Space.x4))
        Text(
            title, style = Rosto.type.heading, color = Rosto.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = Space.x1).semantics { heading() },
        )
        actions()
    }
}

private val EQ_STILL = floatArrayOf(0.45f, 0.8f, 0.6f)

/** Three bars that move while the track plays, shown on the row of the current song. */
@Composable
fun EqualizerBars(playing: Boolean, modifier: Modifier = Modifier, color: Color = Rosto.colors.accentText) {
    val animate = playing && !LocalReduceMotion.current
    // The animated heights are read only while drawing: no recomposition or layout on every frame.
    val bars = if (animate) {
        val t = rememberInfiniteTransition(label = "eq")
        listOf(420, 560, 340).map { d -> t.animateFloat(0.3f, 1f, infiniteRepeatable(tween(d, easing = LinearEasing), RepeatMode.Reverse), label = "bar") }
    } else null
    androidx.compose.foundation.Canvas(modifier.size(18.dp)) {
        val gap = 2.dp.toPx()
        val w = (size.width - 2 * gap) / 3
        for (i in 0..2) {
            val h = size.height * (bars?.get(i)?.value ?: EQ_STILL[i])
            drawRoundRect(
                color, androidx.compose.ui.geometry.Offset(i * (w + gap), size.height - h),
                androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(w / 2),
            )
        }
    }
}

@Composable
fun SongRow(
    song: Song,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    onAdd: (() -> Unit)? = null,
    onMore: (() -> Unit)? = null,
) {
    val c = Rosto.colors
    val highlight = isCurrent
    // The playing row keeps the shape of the other rows; only its colours follow its cover.
    val pill = rememberPillColors(if (isCurrent) song.artUri else null, PillColors(c.accent.copy(alpha = Alpha.NOW_PLAYING), c.accentText, c.textSecondary))
    val rowCorner = Radius.image
    val coverCorner = Radius.small
    val titleColor = if (isCurrent) pill.content else c.textPrimary
    val subColor = if (isCurrent) pill.secondary else c.textSecondary
    Row(
        modifier.fillMaxWidth()
            .then(if (highlight) Modifier.padding(horizontal = Space.x2).clip(RoundedCornerShape(rowCorner)).background(pill.container) else Modifier)
            .clickable(onClick = onClick)
            .padding(start = if (highlight) Space.x3 else Space.screen, end = Space.x2).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(song, Modifier.size(com.rostomusic.app.core.design.CoverSize.m), coverCorner)
        Spacer(Modifier.width(Space.x3))
        Column(Modifier.weight(1f).padding(vertical = Space.x2)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    song.title, style = Rosto.type.bodyStrong, color = titleColor,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                if (LocalSongQuality.current[song.id]?.explicit == true) {
                    Spacer(Modifier.width(6.dp))
                    ExplicitBadge()
                }
            }
            // The artists' names lead to their page (or the choice between them); the row itself plays.
            val openArtists = LocalOpenArtists.current
            val artists = remember(song.artist) { com.rostomusic.app.domain.ArtistNames.split(song.artist) }
            val artistLabel = stringResource(R.string.cd_open_artist)
            Text(
                subtitle, style = Rosto.type.label, color = subColor,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = if (artists.isEmpty()) Modifier else Modifier
                    .clickable(onClickLabel = artistLabel, role = Role.Button) { openArtists(artists) },
            )
            if (largeText()) QualityText(songQuality(song), subColor)
        }
        if (isCurrent) {
            EqualizerBars(isPlaying, Modifier.padding(horizontal = Space.x2), color = pill.content)
        }
        // The quality is information, not a control: quiet text at the end of the row.
        if (!largeText()) QualityText(songQuality(song), subColor, Modifier.padding(start = Space.x2))
        if (onAdd != null) IconBtn(R.drawable.ic_plus, stringResource(R.string.add_to_queue), onAdd, tint = subColor)
        if (onMore != null) IconBtn(R.drawable.ic_ellipsis, stringResource(R.string.more_options), onMore, tint = subColor)
        else Spacer(Modifier.width(Space.x3))
    }
}

@Composable
fun songSubtitle(song: Song, mode: RowSubtitle): String {
    val artist = song.artist.ifEmpty { stringResource(R.string.unknown_artist) }
    return when (mode) {
        RowSubtitle.ARTIST -> artist
        RowSubtitle.ARTIST_DURATION -> "$artist · ${formatDuration(song.duration)}"
        RowSubtitle.ARTIST_ALBUM -> if (song.album.isEmpty()) artist else "$artist · ${song.album}"
    }
}

@Composable
fun EmptyState(
    @DrawableRes icon: Int,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val c = Rosto.colors
    Column(
        modifier.fillMaxWidth().padding(horizontal = Space.x8, vertical = Space.x10),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(88.dp).clip(cookie9()).background(c.accentContainer), contentAlignment = Alignment.Center) {
            RIcon(icon, null, tint = c.onAccentContainer, size = 32.dp)
        }
        Spacer(Modifier.height(Space.x4))
        Text(title, style = Rosto.type.heading, color = c.textPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Space.x1))
        Text(body, style = Rosto.type.body, color = c.textSecondary, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(Space.x5))
            PrimaryButton(actionLabel, onAction)
        }
    }
}

/** Placeholder rows shown while the library loads. */
@Composable
fun SkeletonRows(count: Int = 8, modifier: Modifier = Modifier) {
    val c = Rosto.colors
    Column(modifier.fillMaxWidth()) {
        repeat(count) {
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.screen).height(64.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(Radius.small)).background(c.card))
                Spacer(Modifier.width(Space.x3))
                Column(verticalArrangement = Arrangement.spacedBy(Space.x2)) {
                    Box(Modifier.width(180.dp).height(12.dp).clip(CircleShape).background(c.card))
                    Box(Modifier.width(110.dp).height(10.dp).clip(CircleShape).background(c.card))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RostoSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = Rosto.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
        containerColor = c.card,
        contentColor = c.textPrimary,
        shape = RoundedCornerShape(topStart = Radius.card, topEnd = Radius.card),
        scrimColor = Color.Black.copy(alpha = 0.32f),
        content = content,
    )
}

@Composable
fun SheetItem(@DrawableRes icon: Int, label: String, onClick: () -> Unit, tint: Color = Rosto.colors.textPrimary, trailing: String? = null) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = Space.x6),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Menu item anatomy: a plain 24 dp leading icon in on-surface-variant (an action's own colour,
        // like danger, is kept), no container behind it.
        val c = Rosto.colors
        RIcon(icon, null, tint = if (tint == c.textPrimary) c.textSecondary else tint, size = 24.dp)
        Spacer(Modifier.width(Space.x4))
        Text(label, style = Rosto.type.bodyStrong, color = tint, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (trailing != null) Text(trailing, style = Rosto.type.label, color = Rosto.colors.textMuted)
    }
}

@Composable
fun RostoAlert(
    title: String,
    onDismiss: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    text: String? = null,
    dismissLabel: String? = stringResource(R.string.cancel),
    destructive: Boolean = false,
    content: (@Composable () -> Unit)? = null,
) {
    val c = Rosto.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.card,
        titleContentColor = c.textPrimary,
        textContentColor = c.textSecondary,
        shape = RoundedCornerShape(Radius.card),
        title = { Text(title, style = Rosto.type.heading) },
        text = if (content != null) content else if (text != null) ({ Text(text, style = Rosto.type.body) }) else null,
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, style = Rosto.type.bodyStrong, color = if (destructive) c.danger else c.textPrimary)
            }
        },
        dismissButton = if (dismissLabel != null) ({
            TextButton(onClick = onDismiss) { Text(dismissLabel, style = Rosto.type.bodyStrong, color = c.textSecondary) }
        }) else null,
    )
}

fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/**
 * The app's one slider, Material 3 Expressive style: a thick rounded track split by a tall handle with
 * a small gap on each side. Used for every slider, the player's seek bar included.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun RostoSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
    accent: Color = Rosto.colors.accent,
) {
    val c = Rosto.colors
    val active = if (enabled) accent else c.textMuted
    androidx.compose.material3.Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        onValueChangeFinished = onValueChangeFinished,
        steps = steps,
        valueRange = valueRange,
        thumb = { Box(Modifier.width(4.dp).height(44.dp).clip(CircleShape).background(active)) },
        track = { state ->
            val span = (state.valueRange.endInclusive - state.valueRange.start).takeIf { it > 0f } ?: 1f
            val fraction = ((state.value - state.valueRange.start) / span).coerceIn(0f, 1f)
            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(16.dp)) {
                val h = size.height
                val gap = 10.dp.toPx()
                val x = size.width * fraction
                val r = androidx.compose.ui.geometry.CornerRadius(h / 2, h / 2)
                val inner = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx(), 2.dp.toPx())
                val activeEnd = (x - gap).coerceAtLeast(0f)
                val inactiveStart = (x + gap).coerceAtMost(size.width)
                if (activeEnd > 0f) drawPath(
                    androidx.compose.ui.graphics.Path().apply {
                        addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, activeEnd, h, r, inner, inner, r))
                    }, active,
                )
                if (inactiveStart < size.width) drawPath(
                    androidx.compose.ui.graphics.Path().apply {
                        addRoundRect(androidx.compose.ui.geometry.RoundRect(inactiveStart, 0f, size.width, h, inner, r, r, inner))
                    }, c.surfaceAlt,
                )
            }
        },
    )
}

/** Codec and bit depth per song id, given by the app (empty in previews). */
val LocalSongQuality = androidx.compose.runtime.staticCompositionLocalOf<Map<Long, com.rostomusic.app.data.db.SongQuality>> { emptyMap() }

private val ADDED_FORMAT = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.FRANCE)

/** Quality label of a song: "16-bit", "EAC3" or "M4A 150 kbps". Known at once from the file, refined when read. */
@Composable
fun songQuality(song: Song): String {
    val q = LocalSongQuality.current[song.id]
    return remember(song, q) { com.rostomusic.app.domain.AudioQuality.label(song.path, q?.codecMime.orEmpty(), q?.bitDepth ?: 0, song.bitrate) }
}

@Composable
fun addedDate(song: Song): String = remember(song.dateAdded) { if (song.dateAdded > 0) ADDED_FORMAT.format(java.util.Date(song.dateAdded)) else "" }

/** Small tag for a technical value, the same height everywhere (20 dp). */
@Composable
fun QualityTag(text: String, modifier: Modifier = Modifier) {
    val c = Rosto.colors
    Box(modifier.height(20.dp).clip(CircleShape).background(c.surfaceAlt).padding(horizontal = Space.x2), contentAlignment = Alignment.Center) {
        Text(text, style = Rosto.type.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = c.textSecondary, maxLines = 1)
    }
}

/**
 * False inside a list whose songs all share one quality: the rows then leave it out, since the same
 * "MP3 320 kbps" on every line tells nothing (it stays on the song's info page and in the player).
 */
val LocalQualityVaries = androidx.compose.runtime.compositionLocalOf { true }

/** True when the songs of [list] do not all share one quality. */
@Composable
fun qualityVaries(list: List<Song>): Boolean {
    val known = LocalSongQuality.current
    return remember(list, known) {
        list.asSequence().map { s ->
            val q = known[s.id]
            com.rostomusic.app.domain.AudioQuality.label(s.path, q?.codecMime.orEmpty(), q?.bitDepth ?: 0, s.bitrate)
        }.distinct().take(2).count() > 1
    }
}

/** The quality of a song in a list (format, bitrate): quiet caption text, no container. */
@Composable
fun QualityText(text: String, color: Color, modifier: Modifier = Modifier) {
    if (text.isEmpty() || !LocalQualityVaries.current) return
    Text(text, style = Rosto.type.caption, color = color, maxLines = 1, modifier = modifier)
}

/** True when the system text is so large (130 % and up) that a row moves its quality under the subtitle. */
@Composable
fun largeText(): Boolean = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f

/** Information pill of the pages and the player (32 dp, fully rounded). */
@Composable
fun InfoChip(text: String, modifier: Modifier = Modifier, container: Color? = null, content: Color? = null) {
    val c = Rosto.colors
    Box(modifier.height(32.dp).clip(CircleShape).background(container ?: c.card).padding(horizontal = Space.x3), contentAlignment = Alignment.Center) {
        Text(text, style = Rosto.type.label, color = content ?: c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The Dolby double-D mark and the format name, e.g. "Dolby Atmos", shaped like [InfoChip]. */
@Composable
fun DolbyBadge(label: String, modifier: Modifier = Modifier, container: Color? = null, small: Boolean = false) {
    val c = Rosto.colors
    val rest = label.removePrefix("Dolby").trim()
    Row(
        modifier.height(if (small) 24.dp else 32.dp).clip(CircleShape).background(container ?: if (small) c.surfaceAlt else c.card)
            .padding(horizontal = if (small) Space.x2 + 2.dp else Space.x3)
            .semantics(mergeDescendants = true) { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(painterResource(R.drawable.ic_dolby), null, Modifier.width(18.dp).height(12.dp), c.textPrimary)
        Text(
            androidx.compose.ui.text.buildAnnotatedString {
                pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold, color = c.textPrimary))
                append("Dolby")
                pop()
                if (rest.isNotEmpty()) append(" $rest")
            },
            style = if (small) Rosto.type.caption else Rosto.type.label, color = c.textSecondary, maxLines = 1,
        )
    }
}

/** The playing song, so every list can highlight it. */
data class NowPlaying(val songId: Long? = null, val playing: Boolean = false)
val LocalNowPlaying = androidx.compose.runtime.compositionLocalOf { NowPlaying() }

/** "E" for explicit lyrics, as on streaming apps. */
@Composable
fun ExplicitBadge(modifier: Modifier = Modifier) {
    val c = Rosto.colors
    Box(
        modifier.size(18.dp).clip(RoundedCornerShape(Radius.image)).background(c.textSecondary).semantics { contentDescription = "Explicite" },
        contentAlignment = Alignment.Center,
    ) {
        Text("E", style = Rosto.type.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold, lineHeight = 12.sp), color = c.background)
    }
}

/** Dark veil with the moving bars over a cover whose song is playing. */
@Composable
fun NowPlayingOverlay(playing: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.background(Color.Black.copy(alpha = Alpha.SCRIM)), contentAlignment = Alignment.Center) {
        EqualizerBars(playing, color = Color.White)
    }
}

/** Remembers whether a list already played its entrance, so rows coming back into view never animate again. */
class StaggerState(seen: Boolean) {
    var done = seen
}

/** Remembered with the screen, so coming back to it (Back) shows the list at once, without the entrance. */
@Composable
fun rememberStagger(): StaggerState {
    var seen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val state = remember { StaggerState(seen) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(600)
        state.done = true
        seen = true
    }
    return state
}

/**
 * Entrance of the first ten rows the first time a list opens: fade and 28 dp rise, 45 ms apart,
 * on the slow spatial spring of the motion scheme. With animations off in Android, only the fade stays.
 */
fun Modifier.stagger(state: StaggerState, index: Int): Modifier = composed {
    if (state.done || index >= 10) return@composed this
    val reduce = LocalReduceMotion.current
    val progress = remember { androidx.compose.animation.core.Animatable(0f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(index * 45L)
        progress.animateTo(1f, spec)
    }
    this.graphicsLayer {
        // The spring overshoots a little: the rise bounces, the fade stays within 0..1.
        alpha = progress.value.coerceIn(0f, 1f)
        if (!reduce) translationY = (1f - progress.value) * 28.dp.toPx()
    }
}

/** Strong ease-out (cubic-bezier 0.23, 1, 0.32, 1): instant response, soft landing. */
val EaseOutStrong = androidx.compose.animation.core.CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

/** Material 3 Expressive "cookie" outline (nine rounded bumps), for artist photos and empty states. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun cookie9(): androidx.compose.ui.graphics.Shape = androidx.compose.material3.MaterialShapes.Cookie9Sided.toShape()

/** Expressive wavy "loading" shape that morphs between outlines; one indicator for every wait. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RostoLoading(modifier: Modifier = Modifier) {
    val c = Rosto.colors
    androidx.compose.material3.LoadingIndicator(modifier.size(48.dp), color = c.accent)
}

/** Expressive switch: the thumb carries a check mark while on. Same parameters as Material's Switch. */
@Composable
fun RostoSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: androidx.compose.material3.SwitchColors = androidx.compose.material3.SwitchDefaults.colors(),
) {
    androidx.compose.material3.Switch(
        checked = checked, onCheckedChange = onCheckedChange, modifier = modifier, enabled = enabled, colors = colors,
        thumbContent = if (checked) ({
            Icon(painterResource(R.drawable.ic_check), null, Modifier.size(androidx.compose.material3.SwitchDefaults.IconSize), Rosto.colors.accentText)
        }) else null,
    )
}

/** Icon on a small tonal rounded tile: the Expressive way to anchor a row. */
@Composable
fun IconPill(@DrawableRes icon: Int, modifier: Modifier = Modifier, size: Dp = 40.dp, tint: Color = Rosto.colors.textSecondary) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(size * 0.36f)).background(Rosto.colors.surfaceAlt),
        contentAlignment = Alignment.Center,
    ) { RIcon(icon, null, tint = if (tint == Rosto.colors.textPrimary) Rosto.colors.textSecondary else tint, size = size * 0.55f) }
}

/** Grouped rows: big rounded outer ends, rows separated by a thin gap of the page tone. */
@Composable
fun RostoGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(Radius.card)).background(Rosto.colors.surfaceAlt),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
}
