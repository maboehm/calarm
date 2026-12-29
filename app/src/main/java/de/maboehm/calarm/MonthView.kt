package de.maboehm.calarm

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

@Composable
fun MonthView(ui: CalendarUi, toToday: Int, onMonth: (YearMonth) -> Unit) {
    val base = remember { YearMonth.now() }
    val pager = rememberPagerState(CENTER) { 2 * CENTER }
    var selectedDay by rememberSaveable { mutableLongStateOf(today().toEpochDay()) }
    val selected = LocalDate.ofEpochDay(selectedDay)
    LaunchedEffect(toToday) {
        if (toToday > 0) {
            selectedDay = today().toEpochDay()
            pager.animateScrollToPage(CENTER + ChronoUnit.MONTHS.between(base, YearMonth.now()).toInt())
        }
    }
    LaunchedEffect(pager.currentPage) { onMonth(base.plusMonths((pager.currentPage - CENTER).toLong())) }

    val grid: @Composable (Modifier) -> Unit = { modifier ->
        HorizontalPager(pager, modifier) { page ->
            MonthGrid(base.plusMonths((page - CENTER).toLong()), selected, ui) { selectedDay = it.toEpochDay() }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // In landscape the grid would leave no room for the events below it.
        if (maxWidth > maxHeight) Row {
            grid(Modifier.weight(1f).fillMaxHeight())
            VerticalDivider()
            DayEvents(selected, ui, Modifier.weight(1f).fillMaxHeight())
        } else Column {
            grid(Modifier.fillMaxWidth())
            HorizontalDivider()
            DayEvents(selected, ui, Modifier.fillMaxWidth().weight(1f))
        }
    }
}

@Composable
private fun MonthGrid(month: YearMonth, selected: LocalDate, ui: CalendarUi, onSelect: (LocalDate) -> Unit) {
    val start = month.atDay(1).weekStart()
    val until = start.plusDays(42)
    val events = byDay(rememberEvents(ui, start, until).orEmpty(), start, until)
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
        Row(Modifier.clearAndSetSemantics { }) { // every day says its weekday itself
            for (i in 0L..6L) Text(
                start.plusDays(i).show("EEEEE"), Modifier.weight(1f), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        for (week in 0L..5L) Row {
            for (i in 0L..6L) {
                val day = start.plusDays(week * 7 + i)
                DayCell(day, events[day].orEmpty(), day == selected, YearMonth.from(day) != month, ui, Modifier.weight(1f)) {
                    onSelect(day)
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    day: LocalDate, events: List<Event>, selected: Boolean, dim: Boolean, ui: CalendarUi, modifier: Modifier, onSelect: () -> Unit,
) {
    val armed = events.any { ui.armed(it) }
    val spoken = listOfNotNull(
        day.localized("EEEEdMMMM"),
        if (events.isEmpty()) stringResource(R.string.no_events) else pluralStringResource(R.plurals.events, events.size, events.size),
        if (armed) stringResource(R.string.alarm_set) else null,
    ).joinToString(", ")
    Column(
        modifier.height(52.dp).clip(RoundedCornerShape(12.dp)).selectable(selected, onClick = onSelect)
            .semantics { contentDescription = spoken },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DayNumber(day, day == today(), selected, dim)
        Dots(events, armed)
    }
}

@Composable
private fun DayEvents(day: LocalDate, ui: CalendarUi, modifier: Modifier) {
    val loaded = rememberEvents(ui, day, day.plusDays(1))
    val events = byDay(loaded.orEmpty(), day, day.plusDays(1))[day].orEmpty()
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { Text(day.localized("EEEEdMMMM"), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall) }
        if (loaded != null && events.isEmpty()) item {
            Text(stringResource(R.string.no_events), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(events) { EventCard(it, ui) }
    }
}

/** An alarm icon if anything rings that day, then one dot per event. */
@Composable
private fun Dots(events: List<Event>, armed: Boolean) {
    Row(Modifier.height(12.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        if (armed) Icon(painterResource(R.drawable.ic_alarm), null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.primary)
        events.take(if (armed) 2 else 3).forEach {
            Box(Modifier.size(5.dp).clip(CircleShape).background(Color(it.color).copy(alpha = 1f)))
        }
    }
}
