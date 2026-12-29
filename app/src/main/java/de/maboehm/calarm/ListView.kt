package de.maboehm.calarm

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.YearMonth

@Composable
fun ListView(ui: CalendarUi, toToday: Int, onMonth: (YearMonth) -> Unit) {
    val start = remember(ui.now / MINUTE) { today() }
    var days by rememberSaveable { mutableLongStateOf(45L) }
    val until = start.plusDays(days)
    val events = rememberEvents(ui, start, until)
    val groups = byDay(events.orEmpty(), start, until, once = true).toList()
    val list = rememberLazyListState()
    LaunchedEffect(toToday) { if (toToday > 0) list.animateScrollToItem(0) }
    val first by remember { derivedStateOf { list.firstVisibleItemIndex } }
    LaunchedEffect(first, groups) { onMonth(YearMonth.from(groups.getOrNull(first)?.first ?: start)) }

    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = 16.dp)) {
        items(groups, { it.first.toEpochDay() }) { (day, events) ->
            Row(Modifier.fillMaxWidth().padding(end = 16.dp, top = 8.dp, bottom = 8.dp)) {
                DayLabel(day, Modifier.width(64.dp))
                Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) { events.forEach { EventCard(it, ui) } }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (events?.isEmpty() == true) Text(
                    stringResource(R.string.nothing_until, noEvents(ui), until.localized("dMMMM")),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (days < 720) TextButton({ days += 45 }) { Text(stringResource(R.string.show_more)) }
            }
        }
    }
}
