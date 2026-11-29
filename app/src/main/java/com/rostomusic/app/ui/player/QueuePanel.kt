package com.rostomusic.app.ui.player

import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rostomusic.app.core.design.RevealAction
import com.rostomusic.app.core.design.SwipeReveal
import com.rostomusic.app.core.design.songSubtitle
import com.rostomusic.app.core.design.SongRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rostomusic.app.R
import com.rostomusic.app.core.design.CoverArt
import com.rostomusic.app.core.design.EqualizerBars
import com.rostomusic.app.core.design.IconBtn
import com.rostomusic.app.core.design.Radius
import com.rostomusic.app.core.design.RIcon
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.RostoAlert
import com.rostomusic.app.core.design.Space
import com.rostomusic.app.data.db.Song
import com.rostomusic.app.domain.QueueOps
import com.rostomusic.app.playback.PlayerState
import com.rostomusic.app.ui.LocalApp
import com.rostomusic.app.ui.common.TextInputDialog
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

private data class QueueRow(val key: String, val song: Song)

/** Rows need unique keys even when the same song is queued twice. */
private fun rowsOf(queue: List<Song>): List<QueueRow> {
    val seen = HashMap<Long, Int>()
    return queue.map { s ->
        val n = seen.getOrDefault(s.id, 0)
        seen[s.id] = n + 1
        QueueRow("${s.id}#$n", s)
    }
}

/**
 * The queue as its own page (M3 Expressive): a medium flexible app bar (close, title, count and time left,
 * save and clear), the song playing in a primary-container card, shuffle and repeat as toggle buttons,
 * the songs already played folded into one row, then "À suivre" as a segmented list moved by its handles.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun QueuePanel(state: PlayerState, onClose: () -> Unit) {
    val app = LocalApp.current
    val c = Rosto.colors
    var rows by remember(state.queue) { mutableStateOf(rowsOf(state.queue)) }
    var dragFrom by remember { mutableIntStateOf(-1) }
    var saving by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var showPast by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val current = state.index.coerceIn(-1, rows.lastIndex)
    // Only the songs after the one playing move; keys say which rows the drag is over.
    val reorder = rememberReorderableLazyListState(listState) { from, to ->
        val a = rows.indexOfFirst { it.key == from.key }
        val b = rows.indexOfFirst { it.key == to.key }
        if (a > current && b > current) rows = QueueOps.move(rows, a, b)
    }
    val revealOpen = com.rostomusic.app.core.design.rememberRevealOpen()
    val byId by app.library.songsById.collectAsStateWithLifecycle()
    LaunchedEffect(listState.isScrollInProgress) { if (listState.isScrollInProgress && dragFrom < 0) revealOpen.value = null }
    val qualityVaries = com.rostomusic.app.core.design.qualityVaries(remember(rows) { rows.map { it.song } })
    val past = if (current > 0) rows.subList(0, current) else emptyList()
    val nowRow = rows.getOrNull(current)
    val next = if (current + 1 <= rows.lastIndex) rows.subList(current + 1, rows.size) else emptyList()
    val nextMs = remember(next) { next.sumOf { it.song.duration } }
    // One shared position poll for the subtitle and the now-playing card below.
    val queuePosition by rememberPosition(app.player, state.song?.id, state.isPlaying)

    Column(Modifier.fillMaxSize()) {
        // Medium flexible app bar: same surface as the page, no coloured band.
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = Space.x1), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(R.drawable.ic_chevron_down, stringResource(R.string.close), onClose, tint = c.textPrimary)
            Spacer(Modifier.weight(1f))
            IconBtn(R.drawable.ic_save, stringResource(R.string.queue_save_as_playlist), { saving = true }, tint = c.textSecondary)
            IconBtn(R.drawable.ic_trash_2, stringResource(R.string.queue_clear), { clearing = true }, tint = c.textSecondary)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = Space.x4).padding(bottom = Space.x3).semantics(mergeDescendants = true) { heading() }) {
            Text(stringResource(R.string.queue), style = MaterialTheme.typography.headlineMedium, color = c.textPrimary)
            QueueSubtitle(state, rows.size, nextMs, queuePosition)
        }
        LazyColumn(
            state = listState, modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Space.x4, end = Space.x4, bottom = Space.x8),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (past.isNotEmpty()) {
                item(key = "history") {
                    HistoryRow(past.size, showPast, last = !showPast) { showPast = !showPast }
                }
                if (showPast) itemsIndexed(past, key = { _, r -> r.key }) { i, row ->
                    val song = byId[row.song.id] ?: row.song
                    QueueRow(
                        song, top = 4.dp, bottom = if (i == past.lastIndex) 16.dp else 4.dp, faded = true, qualityVaries = qualityVaries,
                        onClick = { app.player.skipTo(i) }, onLongClick = { app.songMenu.value = com.rostomusic.app.ui.SongMenu(row.song) },
                    )
                }
            }
            if (nowRow != null) item(key = "now") {
                NowCard(byId[nowRow.song.id] ?: nowRow.song, state, queuePosition, Modifier.padding(top = if (past.isNotEmpty()) Space.x3 else 0.dp))
            }
            item(key = "modes") { ModeToggles(state, Modifier.padding(top = Space.x3)) }
            if (next.isNotEmpty()) item(key = "next-header") {
                Row(Modifier.fillMaxWidth().padding(start = Space.x1, end = Space.x1, top = Space.x6, bottom = Space.x2), verticalAlignment = Alignment.Bottom) {
                    Text(stringResource(R.string.queue_up_next), style = MaterialTheme.typography.titleSmall, color = c.accentText, modifier = Modifier.weight(1f).semantics { heading() })
                    Text(
                        pluralStringResource(R.plurals.songs_count, next.size, next.size) + " · " + stringResource(R.string.queue_minutes, ((nextMs + 59_999) / 60_000).toInt()),
                        style = Rosto.type.caption, color = c.textSecondary,
                    )
                }
            }
            itemsIndexed(next, key = { _, r -> r.key }) { i, row ->
                val index = current + 1 + i
                val moveUp = stringResource(R.string.queue_move_up)
                val moveDown = stringResource(R.string.queue_move_down)
                val removeLabel = stringResource(R.string.queue_remove)
                // The queue holds copies of the songs: the favourite mark is read from the library.
                val song = byId[row.song.id] ?: row.song
                val favLabel = stringResource(if (song.favorite) R.string.remove_favorite else R.string.add_favorite)
                ReorderableItem(reorder, key = row.key) { dragging ->
                    // Swipe right shows the heart, swipe left the bin; the user taps the button.
                    SwipeReveal(
                        key = row.key, open = revealOpen,
                        start = RevealAction(if (song.favorite) R.drawable.ic_heart_filled else R.drawable.ic_heart, favLabel, { app.toggleFavorite(song) }, active = song.favorite),
                        end = RevealAction(R.drawable.ic_trash_2, removeLabel, { app.player.removeAt(index) }, destructive = true),
                    ) {
                        QueueRow(
                            song, top = if (i == 0) 16.dp else 4.dp, bottom = if (i == next.lastIndex) 16.dp else 4.dp,
                            dragging = dragging, qualityVaries = qualityVaries,
                            onClick = { app.player.skipTo(index) }, onLongClick = { app.songMenu.value = com.rostomusic.app.ui.SongMenu(row.song) },
                            handle = {
                                val label = stringResource(R.string.queue_drag)
                                Box(
                                    Modifier.size(48.dp).draggableHandle(
                                        onDragStarted = { revealOpen.value = null; dragFrom = index },
                                        onDragStopped = {
                                            val to = rows.indexOfFirst { it.key == row.key }
                                            if (dragFrom >= 0 && to >= 0 && to != dragFrom) app.player.move(dragFrom, to)
                                            dragFrom = -1
                                        },
                                    ).semantics { contentDescription = label },
                                    contentAlignment = Alignment.Center,
                                ) { RIcon(R.drawable.ic_ms_drag_indicator, null, tint = if (dragging) c.accentText else c.textSecondary, size = 24.dp) }
                            },
                            modifier = Modifier.semantics {
                                customActions = listOfNotNull(
                                    CustomAccessibilityAction(removeLabel) { app.player.removeAt(index); true },
                                    CustomAccessibilityAction(favLabel) { app.toggleFavorite(song); true },
                                    if (i > 0) CustomAccessibilityAction(moveUp) { app.player.move(index, index - 1); true } else null,
                                    if (i < next.lastIndex) CustomAccessibilityAction(moveDown) { app.player.move(index, index + 1); true } else null,
                                )
                            },
                        )
                    }
                }
            }
        }
    }

    if (saving) {
        TextInputDialog(
            title = stringResource(R.string.queue_save_as_playlist),
            placeholder = stringResource(R.string.playlist_name),
            confirmLabel = stringResource(R.string.save),
            onDismiss = { saving = false },
            onConfirm = { name ->
                app.createPlaylist(name, state.queue.filter { it.id >= 0 })
                saving = false
            },
        )
    }
    if (clearing) {
        RostoAlert(
            title = stringResource(R.string.queue_clear),
            text = stringResource(R.string.queue_clear_body),
            confirmLabel = stringResource(R.string.queue_clear_confirm),
            destructive = true,
            onDismiss = { clearing = false },
            onConfirm = {
                clearing = false
                app.player.clearQueue()
            },
        )
    }
}


/** "8 titres · 21 min restantes": what is left of the song playing plus the songs after it. */
@Composable
private fun QueueSubtitle(state: PlayerState, count: Int, nextMs: Long, position: Long) {
    val left = nextMs + (state.duration - position).coerceAtLeast(0)
    Text(
        pluralStringResource(R.plurals.songs_count, count, count) + " · " + stringResource(R.string.queue_minutes_left, ((left + 59_999) / 60_000).toInt()),
        style = MaterialTheme.typography.bodyMedium, color = Rosto.colors.textSecondary,
    )
}

/** The song playing: primary container, 28 dp corners, its cover, quality and a wavy progress line. */
@Composable
private fun NowCard(song: Song, state: PlayerState, position: Long, modifier: Modifier = Modifier) {
    val c = Rosto.colors
    val ink = c.onAccentContainer
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(c.accentContainer).padding(start = Space.x4, end = Space.x4, top = Space.x4, bottom = Space.x3)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoverArt(song, Modifier.size(96.dp), radius = 20.dp)
            Spacer(Modifier.width(Space.x4))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EqualizerBars(state.isPlaying, Modifier.size(16.dp), color = ink)
                    Spacer(Modifier.width(Space.x2))
                    Text(stringResource(R.string.queue_now).uppercase(), style = MaterialTheme.typography.labelMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, letterSpacing = androidx.compose.ui.unit.TextUnit(0.5f, androidx.compose.ui.unit.TextUnitType.Sp)), color = ink)
                }
                Spacer(Modifier.height(Space.x1))
                Text(song.title, style = MaterialTheme.typography.titleLarge, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(song.artist, style = MaterialTheme.typography.bodyMedium, color = ink.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                val quality = com.rostomusic.app.core.design.songQuality(song)
                if (quality.isNotEmpty()) {
                    Spacer(Modifier.height(Space.x2))
                    Box(Modifier.height(24.dp).clip(RoundedCornerShape(8.dp)).background(ink.copy(alpha = 0.10f)).padding(horizontal = Space.x2), contentAlignment = Alignment.Center) {
                        Text(quality, style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1)
                    }
                }
            }
        }
        val fraction = if (state.duration > 0) (position.toFloat() / state.duration).coerceIn(0f, 1f) else 0f
        Spacer(Modifier.height(Space.x4))
        WavyProgress(fraction, state.isPlaying, color = ink, trackColor = ink.copy(alpha = 0.24f), modifier = Modifier.fillMaxWidth().height(12.dp))
        Row(Modifier.fillMaxWidth().padding(top = Space.x1)) {
            Text(com.rostomusic.app.core.design.formatDuration(position), style = Rosto.type.caption, color = ink.copy(alpha = 0.8f), modifier = Modifier.weight(1f))
            Text(com.rostomusic.app.core.design.formatDuration(state.duration), style = Rosto.type.caption, color = ink.copy(alpha = 0.8f))
        }
    }
}

/** Shuffle and repeat: a standard button group of two toggle buttons (on: filled, tighter corners). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ModeToggles(state: PlayerState, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val s = MaterialTheme.colorScheme
    val colors = androidx.compose.material3.ToggleButtonDefaults.toggleButtonColors(
        containerColor = s.secondaryContainer, contentColor = s.onSecondaryContainer,
        checkedContainerColor = s.primary, checkedContentColor = s.onPrimary,
    )
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
        androidx.compose.material3.ToggleButton(
            checked = state.shuffle, onCheckedChange = { app.player.toggleShuffle() }, colors = colors,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
        ) {
            RIcon(R.drawable.ic_shuffle, null, tint = androidx.compose.material3.LocalContentColor.current, size = 20.dp)
            Spacer(Modifier.width(Space.x2))
            Text(stringResource(R.string.queue_shuffle), style = MaterialTheme.typography.labelLarge)
        }
        androidx.compose.material3.ToggleButton(
            checked = state.repeat != QueueOps.Repeat.OFF, onCheckedChange = { app.player.cycleRepeat() }, colors = colors,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
        ) {
            RIcon(if (state.repeat == QueueOps.Repeat.ONE) R.drawable.ic_repeat_1 else R.drawable.ic_repeat, null, tint = androidx.compose.material3.LocalContentColor.current, size = 20.dp)
            Spacer(Modifier.width(Space.x2))
            Text(
                stringResource(when (state.repeat) { QueueOps.Repeat.OFF -> R.string.queue_repeat_off; QueueOps.Repeat.ALL -> R.string.queue_repeat_all; QueueOps.Repeat.ONE -> R.string.queue_repeat_one }),
                style = MaterialTheme.typography.labelLarge, maxLines = 1,
            )
        }
    }
}

/** "Déjà écoutés · N titres": opens and folds the songs played before the current one. */
@Composable
private fun HistoryRow(count: Int, open: Boolean, last: Boolean, onToggle: () -> Unit) {
    val c = Rosto.colors
    val label = stringResource(if (open) R.string.queue_history_hide else R.string.queue_history_show)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp, 16.dp, if (last) 16.dp else 4.dp, if (last) 16.dp else 4.dp))
            .background(c.card).clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = label, onClick = onToggle)
            .heightIn(min = 64.dp).padding(start = Space.x3, end = Space.x1, top = Space.x2, bottom = Space.x2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(androidx.compose.foundation.shape.CircleShape).background(c.surfaceAlt), contentAlignment = Alignment.Center) {
            RIcon(R.drawable.ic_history, null, tint = c.textSecondary, size = 24.dp)
        }
        Spacer(Modifier.width(Space.x4))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.queue_history), style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
            Text(pluralStringResource(R.plurals.songs_count, count, count), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        }
        val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "fold")
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            RIcon(R.drawable.ic_chevron_down, null, tint = c.textSecondary, size = 24.dp, modifier = Modifier.graphicsLayer { rotationZ = turn })
        }
    }
}

/** One song of the queue in the segmented list: cover, title, "artist · duration", and a drag handle when it can move. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun QueueRow(
    song: Song, top: androidx.compose.ui.unit.Dp, bottom: androidx.compose.ui.unit.Dp, qualityVaries: Boolean,
    onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier,
    faded: Boolean = false, dragging: Boolean = false, handle: (@Composable () -> Unit)? = null,
) {
    val c = Rosto.colors
    val elevation by androidx.compose.animation.core.animateDpAsState(if (dragging) 6.dp else 0.dp, label = "lift")
    val shape = if (dragging) RoundedCornerShape(20.dp) else RoundedCornerShape(top, top, bottom, bottom)
    Row(
        modifier.fillMaxWidth().shadow(elevation, shape).clip(shape).background(if (dragging) c.surfaceAlt else c.card)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .heightIn(min = if (faded) 64.dp else 72.dp)
            .padding(start = Space.x3, end = if (handle != null) Space.x1 else Space.x4, top = Space.x2, bottom = Space.x2)
            .then(if (faded) Modifier.graphicsLayer { alpha = 0.62f } else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(song, Modifier.size(if (faded) 48.dp else 56.dp), radius = 12.dp)
        Spacer(Modifier.width(Space.x4))
        Column(Modifier.weight(1f)) {
            Text(song.title, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artist + " · " + com.rostomusic.app.core.design.formatDuration(song.duration), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (qualityVaries && !faded) {
            Spacer(Modifier.width(Space.x2))
            com.rostomusic.app.core.design.QualityTag(com.rostomusic.app.core.design.songQuality(song))
        }
        handle?.invoke()
    }
}
