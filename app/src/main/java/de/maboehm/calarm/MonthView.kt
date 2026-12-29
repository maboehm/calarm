package de.maboehm.calarm

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

@Composable
fun MonthView(ui: CalendarUi, toToday: Int, onMonth: (YearMonth) -> Unit) {
    val res = LocalResources.current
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

    Column(Modifier.fillMaxSize()) {
        HorizontalPager(pager, Modifier.fillMaxWidth()) { page ->
            val month = base.plusMonths((page - CENTER).toLong())
            val start = month.atDay(1).weekStart()
            val until = start.plusDays(42)
            val events = byDay(rememberEvents(ui, start, until), start, until)
            Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                Row {
                    for (i in 0L..6L) Text(
                        start.plusDays(i).show("EEEEE"), Modifier.weight(1f), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                for (week in 0L..5L) Row {
                    for (i in 0L..6L) {
                        val d = start.plusDays(week * 7 + i)
                        Column(
                            Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(12.dp)).clickable { selectedDay = d.toEpochDay() },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            DayNumber(d, d == today(), d == selected, dim = YearMonth.from(d) != month)
                            Dots(events[d].orEmpty(), ui)
                        }
                    }
                }
            }
        }
        HorizontalDivider()
        val events = byDay(rememberEvents(ui, selected, selected.plusDays(1)), selected, selected.plusDays(1))[selected].orEmpty()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item { Text(selected.localized("EEEEdMMMM"), style = MaterialTheme.typography.titleSmall) }
            if (events.isEmpty()) item { Text(res.getString(R.string.no_events), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(events) { EventCard(it, ui) }
        }
    }
}

/** An alarm icon if anything rings that day, then one dot per event. */
@Composable
private fun Dots(events: List<Event>, ui: CalendarUi) {
    val res = LocalResources.current
    val armed = events.any { ui.armed(it) }
    Row(Modifier.height(12.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        if (armed) Icon(painterResource(R.drawable.ic_alarm), res.getString(R.string.alarm_set), Modifier.size(12.dp), tint = MaterialTheme.colorScheme.primary)
        events.take(if (armed) 2 else 3).forEach {
            Box(Modifier.size(5.dp).clip(CircleShape).background(Color(it.color).copy(alpha = 1f)))
        }
    }
}
