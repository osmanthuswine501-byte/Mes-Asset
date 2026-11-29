package com.rostomusic.app.ui.stats

import com.rostomusic.app.core.design.RIcon
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.FilterChip
import android.text.format.DateUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.rostomusic.app.R
import com.rostomusic.app.core.design.BentoCard
import com.rostomusic.app.core.design.CoverArt
import com.rostomusic.app.core.design.EmptyState
import com.rostomusic.app.core.design.Radius
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.Space
import com.rostomusic.app.core.design.TopBar
import com.rostomusic.app.data.db.RostoDatabase
import com.rostomusic.app.data.db.Song
import com.rostomusic.app.data.repo.LibraryRepository
import com.rostomusic.app.ui.LocalBottomInset
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.inject.Inject

data class DayStat(val label: String, val minutes: Int, val today: Boolean)
data class Ranked(val title: String, val subtitle: String, val albumId: Long, val listenedMs: Long)
data class HistoryItem(val song: Song, val playedAt: Long)

/** One period ("Ce mois", "Récemment"): its listening time and its rankings. */
data class PeriodStats(
    val listenedMs: Long = 0,
    val distinct: Int = 0,
    val songs: List<Ranked> = emptyList(),
    val albums: List<Ranked> = emptyList(),
    val artists: List<Ranked> = emptyList(),
)

data class StatsUi(
    val periods: List<PeriodStats> = listOf(PeriodStats(), PeriodStats()),
    val totalMs: Long = 0,
    val todayMs: Long = 0,
    val weekMs: Long = 0,
    val days: List<DayStat> = emptyList(),
    val topSongs: List<Ranked> = emptyList(),
    val topArtists: List<Ranked> = emptyList(),
    val topAlbums: List<Ranked> = emptyList(),
    val history: List<HistoryItem> = emptyList(),
)

@HiltViewModel
class StatsViewModel @Inject constructor(db: RostoDatabase, library: LibraryRepository) : ViewModel() {
    private val weekStart: Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, -6)
    }.timeInMillis

    private val monthStart: Long = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    val ui: StateFlow<StatsUi> = combine(
        db.history().observeTotalListened(),
        db.history().observeSince(minOf(weekStart, monthStart)),
        db.history().observeRecent(40),
        library.songs,
    ) { total, since, recent, songs ->
        val week = since.filter { it.playedAt >= weekStart }
        val dayMs = 86_400_000L
        val fmt = SimpleDateFormat("EEE", Locale.getDefault())
        val days = (0..6).map { i ->
            val start = weekStart + i * dayMs
            val ms = week.filter { it.playedAt >= start && it.playedAt < start + dayMs }.sumOf { it.listenedMs }
            DayStat(fmt.format(Date(start)).trimEnd('.'), (ms / 60_000).toInt(), i == 6)
        }
        val byId = songs.associateBy { it.id }
        val listened = songs.filter { it.listenedMs > 0 }
        // A period ranks what was played in it, by time listened.
        fun period(from: Long): PeriodStats {
            val plays = since.filter { it.playedAt >= from }
            val bySong = plays.groupBy { it.songId }.mapNotNull { (id, p) -> byId[id]?.let { it to p.sumOf { h -> h.listenedMs } } }
            return PeriodStats(
                listenedMs = plays.sumOf { it.listenedMs },
                distinct = bySong.size,
                songs = bySong.sortedByDescending { it.second }.take(10).map { (s, ms) -> Ranked(s.title, s.artist, s.albumId, ms) },
                albums = bySong.groupBy { it.first.albumId }.map { (id, l) -> Ranked(l.first().first.album, l.first().first.albumArtist.ifEmpty { l.first().first.artist }, id, l.sumOf { it.second }) }
                    .sortedByDescending { it.listenedMs }.take(10),
                artists = bySong.flatMap { (s, ms) -> com.rostomusic.app.domain.ArtistNames.split(s.artist).map { Triple(it, s.albumId, ms) } }
                    .groupBy { it.first }.map { (name, l) -> Ranked(name, "", l.first().second, l.sumOf { it.third }) }
                    .sortedByDescending { it.listenedMs }.take(10),
            )
        }
        StatsUi(
            periods = listOf(period(monthStart), period(weekStart)),
            totalMs = total,
            todayMs = week.filter { it.playedAt >= weekStart + 6 * dayMs }.sumOf { it.listenedMs },
            weekMs = week.sumOf { it.listenedMs },
            days = days,
            topSongs = listened.sortedByDescending { it.listenedMs }.take(5).map { Ranked(it.title, it.artist, it.albumId, it.listenedMs) },
            topArtists = listened.flatMap { s -> com.rostomusic.app.domain.ArtistNames.split(s.artist).map { it to s } }.groupBy({ it.first }, { it.second }).map { (name, s) -> Ranked(name, "", s.first().albumId, s.sumOf { it.listenedMs }) }
                .sortedByDescending { it.listenedMs }.take(5),
            topAlbums = listened.groupBy { it.albumId }.map { (id, s) -> Ranked(s.first().album, s.first().artist, id, s.sumOf { it.listenedMs }) }
                .sortedByDescending { it.listenedMs }.take(5),
            history = recent.mapNotNull { h -> byId[h.songId]?.let { HistoryItem(it, h.playedAt) } },
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StatsUi())
}

@Composable
private fun listenTime(ms: Long): String {
    val minutes = (ms / 60_000).toInt()
    return if (minutes >= 60) stringResource(R.string.hours_minutes, minutes / 60, minutes % 60) else pluralStringResource(R.plurals.minutes_count, minutes, minutes)
}

@Composable
fun StatsScreen(nav: NavController) {
    val vm: StatsViewModel = hiltViewModel()
    val app = com.rostomusic.app.ui.LocalApp.current
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = Rosto.colors
    val unknownArtist = stringResource(R.string.unknown_artist)

    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.stats), onBack = { nav.popBackStack() })
        if (ui.totalMs == 0L) {
            EmptyState(R.drawable.ic_chart_column, stringResource(R.string.stats_empty_title), stringResource(R.string.stats_empty_body))
            return@Column
        }
        var period by rememberSaveable { mutableIntStateOf(0) }
        var tab by rememberSaveable { mutableIntStateOf(0) }
        val p = ui.periods[period]
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = LocalBottomInset.current + Space.x4),
            verticalArrangement = Arrangement.spacedBy(Space.x3),
        ) {
            item {
                Text(stringResource(R.string.stats_most_played), style = Rosto.type.display, color = c.textPrimary, modifier = Modifier.semantics { heading() })
                Spacer(Modifier.height(Space.x3))
                // Period: one choice at a time.
                Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
                    listOf(R.string.stats_this_month, R.string.stats_recently).forEachIndexed { i, label ->
                        FilterChip(
                            selected = period == i, onClick = { period = i }, label = { Text(stringResource(label)) },
                            leadingIcon = if (period == i) ({ RIcon(R.drawable.ic_check, null, size = 18.dp) }) else null,
                            modifier = Modifier.semantics { role = Role.RadioButton },
                        )
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.x3)) {
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(c.accentContainer).padding(Space.x4)) {
                        Text(stringResource(R.string.stats_minutes), style = Rosto.type.caption, color = c.onAccentContainer)
                        Text("%,d".format(Locale.getDefault(), p.listenedMs / 60_000), style = Rosto.type.display, color = c.onAccentContainer, maxLines = 1)
                    }
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(c.card).padding(Space.x4)) {
                        Text(stringResource(R.string.stats_distinct), style = Rosto.type.caption, color = c.textSecondary)
                        Text(p.distinct.toString(), style = Rosto.type.display, color = c.textPrimary, maxLines = 1)
                    }
                }
            }
            item {
                PrimaryTabRow(selectedTabIndex = tab, containerColor = c.background, contentColor = c.textPrimary) {
                    listOf(R.string.tab_songs, R.string.tab_albums, R.string.tab_artists).forEachIndexed { i, label ->
                        Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(label), maxLines = 1) })
                    }
                }
            }
            val rows = when (tab) { 0 -> p.songs; 1 -> p.albums; else -> p.artists }
            val top = rows.maxOfOrNull { it.listenedMs }?.coerceAtLeast(1) ?: 1
            if (rows.isEmpty()) item { Text(stringResource(R.string.stats_period_empty), style = Rosto.type.body, color = c.textSecondary, modifier = Modifier.padding(vertical = Space.x4)) }
            itemsIndexed(rows, key = { i, r -> "$i:${r.title}:${r.subtitle}:${r.albumId}" }) { i, r ->
                Row(Modifier.fillMaxWidth().heightIn(min = 68.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverArt(r.albumId, r.title, Modifier.size(48.dp), if (tab == 2) 24.dp else 12.dp)
                    Spacer(Modifier.width(Space.x3))
                    Column(Modifier.weight(1f)) {
                        Text(r.title.ifEmpty { unknownArtist }, style = Rosto.type.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOf(r.subtitle, listenTime(r.listenedMs)).filter { it.isNotEmpty() }.joinToString(" · "), style = Rosto.type.label, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    // Share of the top entry, as a short bar.
                    Box(Modifier.width(72.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.surfaceAlt)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(r.listenedMs.toFloat() / top).clip(RoundedCornerShape(3.dp)).background(c.accent))
                    }
                }
            }
            item {
                BentoCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(Space.x4)) {
                        Text(stringResource(R.string.stats_week), style = Rosto.type.heading, color = c.textPrimary)
                        Text(listenTime(ui.weekMs), style = Rosto.type.label, color = c.textSecondary)
                        Spacer(Modifier.height(Space.x4))
                        val summary = ui.days.joinToString { "${it.label} ${it.minutes} min" }
                        val max = (ui.days.maxOfOrNull { it.minutes } ?: 0).coerceAtLeast(1)
                        Canvas(Modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = summary }) {
                            val slot = size.width / ui.days.size.coerceAtLeast(1)
                            val w = slot * 0.5f
                            ui.days.forEachIndexed { i, d ->
                                val h = (size.height * d.minutes / max).coerceAtLeast(6f)
                                drawRoundRect(
                                    if (d.today) c.textPrimary else c.surfaceAlt,
                                    topLeft = Offset(slot * i + (slot - w) / 2, size.height - h),
                                    size = Size(w, h),
                                    cornerRadius = CornerRadius(w / 3, w / 3),
                                )
                            }
                        }
                        Spacer(Modifier.height(Space.x2))
                        Row {
                            ui.days.forEach { d ->
                                Text(
                                    d.label, style = Rosto.type.caption, color = if (d.today) c.textPrimary else c.textMuted,
                                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f), maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
            if (ui.history.isNotEmpty()) {
                item { Text(stringResource(R.string.stats_history), style = Rosto.type.title, color = c.textPrimary, modifier = Modifier.padding(top = Space.x2)) }
                itemsIndexed(ui.history, key = { _, h -> "${h.playedAt}:${h.song.id}" }) { i, h ->
                    // The same card as the library's song list.
                    com.rostomusic.app.ui.library.LibrarySongCard(
                        h.song, first = i == 0, last = i == ui.history.lastIndex,
                        isCurrent = false, isPlaying = false,
                        onClick = { app.play(ui.history.map { it.song }, i) }, onPlay = { app.play(ui.history.map { it.song }, i) },
                        onMenu = { app.songMenu.value = com.rostomusic.app.ui.SongMenu(h.song) },
                        inset = false, showQuality = false,
                        detail = DateUtils.getRelativeTimeSpanString(h.playedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
                    )
                }
            }
        }
    }
}
