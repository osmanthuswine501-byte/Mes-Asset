@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.rostomusic.app.ui.lyrics

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.interaction.DragInteraction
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rostomusic.app.R
import com.rostomusic.app.core.design.EmptyState
import com.rostomusic.app.core.design.IconBtn
import com.rostomusic.app.core.design.LocalOpenArtists
import com.rostomusic.app.core.design.LocalReduceMotion
import com.rostomusic.app.core.design.LocalToneScheme
import com.rostomusic.app.core.design.RIcon
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.SecondaryButton
import com.rostomusic.app.core.design.Space
import com.rostomusic.app.core.design.formatDuration
import com.rostomusic.app.data.db.Song
import com.rostomusic.app.data.repo.LoadedLyrics
import com.rostomusic.app.data.repo.TranslationIssue
import com.rostomusic.app.data.repo.TranslationSource
import com.rostomusic.app.data.settings.LyricsAlign
import com.rostomusic.app.domain.ArtistNames
import com.rostomusic.app.domain.ExplicitFilter
import com.rostomusic.app.domain.LrcParser
import com.rostomusic.app.domain.LyricLine
import com.rostomusic.app.ui.LocalApp
import com.rostomusic.app.ui.LocalSettings
import com.rostomusic.app.ui.common.MotionLayer
import com.rostomusic.app.ui.common.rememberAlbumMotion
import com.rostomusic.app.ui.player.LineSeekBar
import com.rostomusic.app.ui.player.rememberPosition
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * The lyrics page: full screen over the cover's colours (or its animation, blurred), big lines that
 * fill word by word, the translation under each line, and the song's progress at the bottom.
 */
@Composable
fun LyricsPage(
    song: Song,
    loaded: LoadedLyrics?,
    durationMs: Long,
    isPlaying: Boolean,
    fetching: Boolean,
    translation: LyricsViewModel.TranslationUi,
    onClose: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onFetch: () -> Unit,
    onOffset: (Long) -> Unit,
    onTranslate: () -> Unit,
) {
    val settings = LocalSettings.current
    val app = LocalApp.current
    // The position is read here, not in PlayerScreen: only this page recomposes 5 times a second.
    val positionMs by rememberPosition(app.player, song.id, isPlaying)
    val scheme = LocalToneScheme.current ?: MaterialTheme.colorScheme
    val ink = scheme.onSurface
    val view = LocalView.current
    DisposableEffect(settings.keepScreenOn) {
        if (settings.keepScreenOn) view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    // Pinch to resize the text; saved when the fingers lift.
    var scale by remember(settings.lyricsScale) { mutableFloatStateOf(settings.lyricsScale) }
    val scope = rememberCoroutineScope()

    Box(
        Modifier
            .fillMaxSize()
            .testTag("lyricsPage")
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var pinched = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.none { it.pressed }) break
                        if (event.changes.count { it.pressed } >= 2) {
                            val zoom = event.calculateZoom()
                            if (zoom != 1f) {
                                scale = (scale * zoom).coerceIn(0.7f, 1.6f)
                                pinched = true
                            }
                            event.changes.forEach { it.consume() }
                        }
                    }
                    if (pinched) scope.launch { app.settingsStore.setLyricsScale(scale) }
                }
            },
    ) {
        LyricsBackdrop(song)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Header(song, loaded, ink, onClose, onEdit, onFetch)
            if (loaded != null && !loaded.lyrics.isEmpty) TranslationBar(translation, ink, onTranslate)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    loaded == null -> Column(Modifier.fillMaxSize().padding(Space.screen), verticalArrangement = Arrangement.spacedBy(Space.x5)) {
                        repeat(6) { i -> Box(Modifier.fillMaxWidth(if (i % 2 == 0) 0.85f else 0.6f).height(28.dp).clip(CircleShape).background(ink.copy(alpha = 0.12f))) }
                    }
                    loaded.lyrics.isEmpty -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        EmptyState(
                            R.drawable.ic_captions,
                            stringResource(R.string.lyrics_empty_title),
                            stringResource(if (fetching) R.string.lyrics_searching else R.string.lyrics_empty_body),
                            actionLabel = stringResource(R.string.lyrics_add),
                            onAction = onEdit,
                        )
                        if (settings.onlineLyrics && !fetching) SecondaryButton(stringResource(R.string.lyrics_search_online), onFetch, icon = R.drawable.ic_globe)
                    }
                    else -> Lines(loaded, positionMs, (translation as? LyricsViewModel.TranslationUi.Ready)?.value?.lines, scale, ink, onSeek)
                }
            }
            if (loaded != null && loaded.lyrics.synced) OffsetBar(loaded.userOffsetMs, ink, onOffset)
        }
    }
}

/** The cover's colours drifting slowly, or its animation blurred; a veil keeps the text readable. */
@Composable
private fun LyricsBackdrop(song: Song) {
    val scheme = LocalToneScheme.current ?: MaterialTheme.colorScheme
    val still = LocalReduceMotion.current
    val motion = rememberAlbumMotion(song)
    Box(Modifier.fillMaxSize().background(scheme.surface)) {
        if (motion.video != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Like the player's cover, the backdrop video pauses with the music.
            MotionLayer(motion, Modifier.fillMaxSize().blur(48.dp), followMusic = true)
            Box(Modifier.fillMaxSize().background(scheme.surface.copy(alpha = 0.55f)))
        } else {
            // Read only while drawing (no recomposition per frame), and not running at all when motion is reduced.
            val t = if (still) null else rememberInfiniteTransition(label = "backdrop")
                .animateFloat(0f, 1f, infiniteRepeatable(tween(18_000, easing = LinearEasing), RepeatMode.Reverse), label = "t")
            val a = scheme.primaryContainer
            val b = scheme.tertiaryContainer
            val d = scheme.secondaryContainer
            Canvas(Modifier.fillMaxSize()) {
                val p = t?.value ?: 0.5f
                val w = size.width
                val h = size.height
                val r = maxOf(w, h) * 0.7f
                drawRect(Brush.radialGradient(listOf(a.copy(alpha = 0.9f), Color.Transparent), Offset(w * (0.1f + 0.5f * p), h * 0.15f), r))
                drawRect(Brush.radialGradient(listOf(b.copy(alpha = 0.75f), Color.Transparent), Offset(w * (0.9f - 0.4f * p), h * (0.55f + 0.1f * p)), r))
                drawRect(Brush.radialGradient(listOf(d.copy(alpha = 0.7f), Color.Transparent), Offset(w * 0.3f, h * (1f - 0.2f * p)), r))
            }
        }
    }
}

@Composable
private fun Header(
    song: Song,
    loaded: LoadedLyrics?,
    ink: Color,
    onClose: () -> Unit,
    onEdit: () -> Unit,
    onFetch: () -> Unit,
) {
    val openArtists = LocalOpenArtists.current
    val settings = LocalSettings.current
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = Space.x1, end = Space.x1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBtn(R.drawable.ic_chevron_down, stringResource(R.string.lyrics_back_to_player), onClose, tint = ink)
        com.rostomusic.app.core.design.CoverArt(song, Modifier.size(40.dp), radius = 8.dp)
        Column(Modifier.weight(1f).padding(horizontal = Space.x3)) {
            Text(
                song.title, style = Rosto.type.bodyStrong, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            val artists = ArtistNames.split(song.artist)
            Text(
                song.artist.ifEmpty { stringResource(R.string.unknown_artist) }, style = Rosto.type.label, color = ink.copy(alpha = 0.72f),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clip(CircleShape).clickable(enabled = artists.isNotEmpty(), onClickLabel = stringResource(R.string.cd_open_artist), role = Role.Button) { openArtists(artists) },
            )
        }
        Box {
            IconBtn(R.drawable.ic_ellipsis_vertical, stringResource(R.string.more_options), { menu = true }, tint = ink)
            DropdownMenu(menu, { menu = false }, shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)) {
                DropdownMenuItem(
                    { Text(stringResource(R.string.edit_lyrics)) }, { menu = false; onEdit() },
                    leadingIcon = { RIcon(R.drawable.ic_square_pen, null, size = 20.dp) },
                )
                if (settings.onlineLyrics) DropdownMenuItem(
                    { Text(stringResource(R.string.lyrics_search_online)) }, { menu = false; onFetch() },
                    leadingIcon = { RIcon(R.drawable.ic_globe, null, size = 20.dp) },
                )
                if (loaded != null) DropdownMenuItem(
                    { Text(lyricsSourceLabel(loaded.source), style = Rosto.type.label) }, {}, enabled = false,
                    leadingIcon = { RIcon(R.drawable.ic_lyrics, null, size = 20.dp) },
                )
            }
        }
    }
}

/**
 * The translation chips: "Traduire · <langue>" turns it on or off; once on, a second chip says
 * where it comes from, and one quiet line what was detected (or why there is none).
 */
@Composable
private fun TranslationBar(translation: LyricsViewModel.TranslationUi, ink: Color, onTranslate: () -> Unit) {
    val locale = Locale.getDefault()
    val on = translation != LyricsViewModel.TranslationUi.Off
    val target = locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
    val chipColors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
        containerColor = Color.Transparent, labelColor = ink, iconColor = ink,
        selectedContainerColor = ink.copy(alpha = 0.16f), selectedLabelColor = ink, selectedLeadingIconColor = ink,
    )
    Row(Modifier.padding(horizontal = Space.screen).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.x2), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.FilterChip(
            selected = on, onClick = onTranslate,
            label = { Text(stringResource(R.string.lyrics_translate_to, target), maxLines = 1, softWrap = false) },
            leadingIcon = { RIcon(R.drawable.ic_translate, null, tint = ink, size = 18.dp) },
            colors = chipColors,
            border = androidx.compose.material3.FilterChipDefaults.filterChipBorder(true, on, borderColor = ink.copy(alpha = 0.4f), selectedBorderColor = Color.Transparent),
        )
        (translation as? LyricsViewModel.TranslationUi.Ready)?.let { r ->
            androidx.compose.material3.AssistChip(
                onClick = {}, enabled = false,
                label = { Text(stringResource(if (r.value.source == TranslationSource.APPLE) R.string.lyrics_source_apple else R.string.lyrics_source_device), maxLines = 1, softWrap = false) },
                leadingIcon = { RIcon(if (r.value.source == TranslationSource.APPLE) R.drawable.ic_cloud_download else R.drawable.ic_my_location, null, tint = ink, size = 18.dp) },
                colors = androidx.compose.material3.AssistChipDefaults.assistChipColors(disabledContainerColor = Color.Transparent, disabledLabelColor = ink, disabledLeadingIconContentColor = ink),
                border = androidx.compose.material3.AssistChipDefaults.assistChipBorder(false, disabledBorderColor = ink.copy(alpha = 0.4f)),
            )
        }
    }
    val text = when (translation) {
        LyricsViewModel.TranslationUi.Off -> null
        LyricsViewModel.TranslationUi.Working -> stringResource(R.string.lyrics_translating)
        is LyricsViewModel.TranslationUi.Ready -> if (translation.value.source == TranslationSource.APPLE) stringResource(R.string.lyrics_translation_apple)
            else stringResource(R.string.lyrics_translation_detected, Locale.forLanguageTag(translation.value.language).getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) })
        is LyricsViewModel.TranslationUi.Failed -> when (translation.issue) {
            TranslationIssue.SAME_LANGUAGE -> stringResource(R.string.lyrics_translation_same, locale.getDisplayLanguage(locale))
            TranslationIssue.UNSUPPORTED -> stringResource(R.string.lyrics_translation_unsupported)
            TranslationIssue.OFFLINE -> stringResource(R.string.lyrics_translation_offline)
        }
    }
    AnimatedVisibility(text != null, enter = fadeIn(), exit = fadeOut()) {
        Row(Modifier.padding(horizontal = Space.screen, vertical = Space.x1), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
            if (translation == LyricsViewModel.TranslationUi.Working) LoadingIndicator(Modifier.size(20.dp), color = ink)
            Text(text.orEmpty(), style = Rosto.type.caption, color = ink.copy(alpha = 0.72f))
        }
    }
}

/** Lyrics early or late: one bar at the bottom, the offset in the middle. */
@Composable
private fun OffsetBar(offsetMs: Long, ink: Color, onOffset: (Long) -> Unit) {
    val pill = ink.copy(alpha = 0.12f)
    Row(
        Modifier.fillMaxWidth().padding(start = Space.screen, end = Space.screen, top = Space.x2, bottom = Space.x4)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(28.dp)).background(ink.copy(alpha = 0.08f)).padding(Space.x2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).clip(CircleShape).background(pill).clickable(role = Role.Button) { onOffset(-100) }.padding(horizontal = Space.x4),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x1),
        ) {
            RIcon(R.drawable.ic_minus, null, tint = ink, size = 18.dp)
            Text(stringResource(R.string.lyrics_earlier_btn), style = Rosto.type.label, color = ink)
        }
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.lyrics_offset), style = Rosto.type.caption, color = ink.copy(alpha = 0.72f))
            Text("%+.1f s".format(Locale.getDefault(), offsetMs / 1000f), style = Rosto.type.bodyStrong, color = ink)
        }
        Row(
            Modifier.heightIn(min = 48.dp).clip(CircleShape).background(pill).clickable(role = Role.Button) { onOffset(100) }.padding(horizontal = Space.x4),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x1),
        ) {
            Text(stringResource(R.string.lyrics_later_btn), style = Rosto.type.label, color = ink)
            RIcon(R.drawable.ic_plus, null, tint = ink, size = 18.dp)
        }
    }
}

@Composable
private fun Lines(
    loaded: LoadedLyrics,
    positionMs: Long,
    translated: List<String?>?,
    scale: Float,
    ink: Color,
    onSeek: (Long) -> Unit,
) {
    val settings = LocalSettings.current
    val reduceMotion = LocalReduceMotion.current
    val shown = remember(loaded, settings.explicitLyrics) {
        if (settings.explicitLyrics) loaded.lyrics else ExplicitFilter.mask(loaded.lyrics)
    }
    val lines = shown.lines
    // A line is identified by its time and text; repeated lines (same time and text, e.g. a
    // chorus in unsynced lyrics) get a suffix so keys stay unique — lazy lists crash on duplicates.
    val lineKeys = remember(lines) {
        val seen = HashMap<String, Int>()
        lines.map { line ->
            val base = "${line.timeMs}:${line.text}"
            val n = (seen[base] ?: 0) + 1
            seen[base] = n
            if (n == 1) base else "$base#$n"
        }
    }
    val synced = shown.synced
    val effective = positionMs + loaded.userOffsetMs
    val index = if (synced) LrcParser.indexAt(lines, effective) else -1
    val listState = rememberLazyListState()
    var following by remember(loaded.songId) { mutableStateOf(true) }

    // A finger on the list stops following the song until the user asks to come back.
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) following = false }
    }
    LaunchedEffect(index, following, synced) {
        if (synced && following && index >= 0) {
            val offset = -(listState.layoutInfo.viewportSize.height / 4)
            if (reduceMotion) listState.scrollToItem(index, offset) else listState.animateScrollToItem(index, offset)
        }
    }

    val align = if (settings.lyricsAlign == LyricsAlign.CENTER) TextAlign.Center else TextAlign.Start
    val size = 30.sp * scale
    val lineStyle = Rosto.type.display.copy(fontSize = size, lineHeight = size * 1.2f, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.2).sp)
    val subStyle = Rosto.type.body.copy(fontSize = 16.sp * scale, lineHeight = 22.sp * scale)

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().testTag("lyricsLines"),
            contentPadding = PaddingValues(start = Space.screen, end = Space.screen, top = Space.x6, bottom = 200.dp),
            verticalArrangement = Arrangement.spacedBy(Space.x5),
        ) {
            itemsIndexed(lines, key = { i, _ -> lineKeys[i] }) { i, line ->
                val state = when {
                    !synced -> LineState.PLAIN
                    i == index -> LineState.NOW
                    i < index -> LineState.PAST
                    else -> LineState.NEXT
                }
                val alpha by animateFloatAsState(
                    when (state) { LineState.NOW, LineState.PLAIN -> 1f; LineState.PAST -> 0.32f; LineState.NEXT -> 0.55f },
                    if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultEffectsSpec(), label = "line",
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                        .then(
                            if (synced) Modifier.clickable(role = Role.Button) {
                                following = true
                                onSeek((line.timeMs - loaded.userOffsetMs).coerceAtLeast(0))
                            } else Modifier,
                        )
                        .padding(vertical = Space.x1),
                    horizontalAlignment = if (align == TextAlign.Center) Alignment.CenterHorizontally else Alignment.Start,
                ) {
                    if (state == LineState.NOW && line.words.isNotEmpty()) {
                        Text(wordFill(line, lines.getOrNull(i + 1)?.timeMs, effective, ink), style = lineStyle, textAlign = align, modifier = Modifier.fillMaxWidth())
                    } else {
                        Text(
                            line.text.ifEmpty { "· · ·" }, style = if (synced) lineStyle else lineStyle.copy(fontSize = size * 0.8f, lineHeight = size * 0.8f * 1.25f),
                            color = ink.copy(alpha = alpha), textAlign = align, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    translated?.getOrNull(i)?.let { t ->
                        Spacer(Modifier.height(Space.x1))
                        Text(t, style = subStyle, color = ink.copy(alpha = alpha * 0.72f), textAlign = align, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
        AnimatedVisibility(
            synced && !following,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = Space.x4),
            enter = fadeIn(), exit = fadeOut(),
        ) {
            val surface = (LocalToneScheme.current ?: MaterialTheme.colorScheme).surface
            Row(
                Modifier
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .background(ink)
                    .clickable(role = Role.Button) { following = true }
                    .padding(horizontal = Space.x5),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.x2),
            ) {
                RIcon(R.drawable.ic_locate_fixed, null, tint = surface, size = 18.dp)
                Text(stringResource(R.string.lyrics_back_to_current), style = Rosto.type.label, color = surface)
            }
        }
    }
}

private enum class LineState { PLAIN, PAST, NOW, NEXT }

/** The line being sung: sung words in full ink, the word being sung filling in, the rest faint. */
private fun wordFill(line: LyricLine, nextLineMs: Long?, at: Long, ink: Color) = buildAnnotatedString {
    val faint = ink.copy(alpha = 0.55f)
    line.words.forEachIndexed { w, word ->
        val end = line.words.getOrNull(w + 1)?.timeMs ?: nextLineMs ?: (word.timeMs + 800)
        val progress = when {
            at <= word.timeMs -> 0f
            at >= end -> 1f
            else -> (at - word.timeMs).toFloat() / (end - word.timeMs).coerceAtLeast(1)
        }
        withStyle(SpanStyle(color = lerp(faint, ink, progress))) { append(word.text) }
    }
}
