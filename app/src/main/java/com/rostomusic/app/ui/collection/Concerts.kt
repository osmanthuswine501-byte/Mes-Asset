package com.rostomusic.app.ui.collection

import androidx.compose.foundation.layout.height
import com.rostomusic.app.core.design.SecondaryButton
import com.rostomusic.app.core.design.PrimaryButton
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.runtime.remember
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.fillMaxSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rostomusic.app.R
import com.rostomusic.app.core.design.IconBtn
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.SectionHeader
import com.rostomusic.app.core.design.Space
import com.rostomusic.app.data.apple.Concert
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * The artist's upcoming concerts: the three soonest, every date behind "Tout afficher". Dates and
 * times are the venue's own, never the phone's time zone. A row opens the concert's details
 * (tickets, calendar); the calendar button adds it to the phone's agenda at once.
 */
@Composable
fun ConcertsSection(artist: String, concerts: List<Concert>, onSeeAll: () -> Unit) {
    var open by remember { mutableStateOf<Concert?>(null) }
    Column {
        Row(
            Modifier.fillMaxWidth().padding(start = Space.screen, end = Space.x2).heightIn(min = Space.touch),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.concerts_upcoming), style = Rosto.type.title, color = Rosto.colors.textPrimary,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() },
            )
            if (concerts.size > 3) TextButton(onSeeAll, Modifier.heightIn(min = Space.touch)) {
                Text(stringResource(R.string.see_all_label), style = Rosto.type.label, color = Rosto.colors.accentText)
            }
        }
        ConcertList(artist, concerts.take(3), weekday = false) { open = it }
    }
    open?.let { ConcertSheet(artist, it) { open = null } }
}

/** "Concerts à venir": every date, under its month (in the venue's time zone). */
@Composable
fun ConcertsPage(nav: androidx.navigation.NavController, vm: CollectionViewModel = androidx.hilt.navigation.compose.hiltViewModel()) {
    val c = Rosto.colors
    val concerts by vm.concerts.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val locale = Locale.getDefault()
    val artist = ui.name.ifEmpty { vm.key }
    var open by remember { mutableStateOf<Concert?>(null) }
    val months = remember(concerts) {
        concerts.groupBy {
            localTime(it).format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar { ch -> ch.titlecase(locale) }
        }
    }
    Column(Modifier.fillMaxSize().background(c.background)) {
        com.rostomusic.app.core.design.TopBar(stringResource(R.string.concerts_upcoming), onBack = { nav.popBackStack() })
        Text(
            pluralStringResource(R.plurals.concert_dates, concerts.size, artist, concerts.size),
            style = Rosto.type.label, color = c.textSecondary, modifier = Modifier.padding(horizontal = Space.screen),
        )
        androidx.compose.foundation.lazy.LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = com.rostomusic.app.ui.LocalBottomInset.current + Space.x4)) {
            months.forEach { (month, list) ->
                item(key = "m$month") {
                    Text(
                        month, style = Rosto.type.label, color = c.accentText,
                        modifier = Modifier.padding(start = Space.screen, end = Space.screen, top = Space.x5, bottom = Space.x2).semantics { heading() },
                    )
                    ConcertList(artist, list, weekday = true) { open = it }
                }
            }
        }
    }
    open?.let { ConcertSheet(artist, it) { open = null } }
}

private fun localTime(concert: Concert) =
    Instant.ofEpochMilli(concert.startMs).atZone(runCatching { ZoneId.of(concert.timeZone) }.getOrDefault(ZoneId.systemDefault()))

/** Dates as one segmented group: 16 dp outer corners, 4 dp between rows. */
@Composable
private fun ConcertList(artist: String, concerts: List<Concert>, weekday: Boolean, onOpen: (Concert) -> Unit) {
    Column(Modifier.padding(horizontal = Space.screen - Space.x1), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        concerts.forEachIndexed { i, concert ->
            val top = if (i == 0) 16.dp else 4.dp
            val bottom = if (i == concerts.lastIndex) 16.dp else 4.dp
            ConcertRow(artist, concert, weekday, RoundedCornerShape(top, top, bottom, bottom)) { onOpen(concert) }
        }
    }
}

@Composable
private fun ConcertRow(artist: String, concert: Concert, weekday: Boolean, shape: RoundedCornerShape, onOpen: () -> Unit) {
    val c = Rosto.colors
    val context = LocalContext.current
    val at = localTime(concert)
    val locale = Locale.getDefault()
    val top = at.format(DateTimeFormatter.ofPattern(if (weekday) "EEE" else "MMM", locale)).trimEnd('.').uppercase(locale) + "."
    val time = at.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
    val full = at.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.FULL, FormatStyle.SHORT).withLocale(locale))
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.card)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.concert_details), onClick = onOpen)
            .semantics(mergeDescendants = true) { contentDescription = "${concert.city}, ${concert.venue}, $full" }
            .heightIn(min = 72.dp)
            .padding(start = Space.x4, end = Space.x2, top = Space.x3, bottom = Space.x3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Month (or weekday) over the day, like a calendar page.
        Column(Modifier.width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(top, style = Rosto.type.caption, color = c.accentText, maxLines = 1)
            Text(at.dayOfMonth.toString().padStart(2, '0'), style = Rosto.type.title, color = c.textPrimary, maxLines = 1)
        }
        Spacer(Modifier.width(Space.x4))
        Column(Modifier.weight(1f)) {
            Text(concert.city, style = Rosto.type.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(concert.venue, time).filter { it.isNotBlank() }.joinToString(" · "), style = Rosto.type.label, color = c.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        IconBtn(R.drawable.ic_calendar_add, stringResource(R.string.add_to_calendar), { addToCalendar(context, concert, artist) }, tint = c.textSecondary)
    }
}

/** A concert's details: date, place, and its two actions. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ConcertSheet(artist: String, concert: Concert, onDismiss: () -> Unit) {
    val c = Rosto.colors
    val context = LocalContext.current
    val at = localTime(concert)
    val locale = Locale.getDefault()
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.surfaceAlt) {
        Column(Modifier.fillMaxWidth().padding(start = Space.screen, end = Space.screen, bottom = Space.x6)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)).background(c.accentContainer),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Text(at.format(DateTimeFormatter.ofPattern("MMM", locale)).trimEnd('.').uppercase(locale) + ".", style = Rosto.type.caption, color = c.onAccentContainer)
                    Text(at.dayOfMonth.toString().padStart(2, '0'), style = Rosto.type.title, color = c.onAccentContainer)
                }
                Spacer(Modifier.width(Space.x4))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.concert_sheet_title, artist), style = Rosto.type.title, color = c.textPrimary)
                    Text(
                        at.format(DateTimeFormatter.ofPattern("EEEE d MMM · HH:mm", locale)).replaceFirstChar { it.titlecase(locale) } + " · " + concert.city,
                        style = Rosto.type.label, color = c.textSecondary,
                    )
                    if (concert.venue.isNotBlank()) Text(concert.venue, style = Rosto.type.label, color = c.textSecondary)
                }
            }
            Spacer(Modifier.height(Space.x5))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.x3)) {
                if (concert.url.isNotEmpty()) SecondaryButton(stringResource(R.string.concert_tickets), {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(concert.url))) }
                }, Modifier.weight(1f), icon = R.drawable.ic_ticket)
                PrimaryButton(stringResource(R.string.add_to_calendar), { addToCalendar(context, concert, artist); onDismiss() }, Modifier.weight(1.6f), icon = R.drawable.ic_calendar_add)
            }
        }
    }
}

private fun addToCalendar(context: android.content.Context, concert: Concert, artist: String) {
    val zone = runCatching { ZoneId.of(concert.timeZone) }.getOrDefault(ZoneId.systemDefault())
    val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, concert.startMs)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, concert.startMs + 3 * 3_600_000L)
        .putExtra(CalendarContract.Events.TITLE, context.getString(R.string.concert_calendar_title, artist))
        .putExtra(CalendarContract.Events.EVENT_LOCATION, listOf(concert.venue, concert.city).filter { it.isNotBlank() }.joinToString(", "))
        .putExtra(CalendarContract.Events.EVENT_TIMEZONE, zone.id)
        .putExtra(CalendarContract.Events.DESCRIPTION, concert.url)
    runCatching { context.startActivity(intent) }
}
