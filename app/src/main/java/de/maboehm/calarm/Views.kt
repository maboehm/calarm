package de.maboehm.calarm

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale

private const val CENTER = 5000 // pagers start in the middle so you can swipe both ways

private fun today() = LocalDate.now()
private fun LocalDate.weekStart(): LocalDate = with(WeekFields.of(Locale.getDefault()).dayOfWeek(), 1)
private fun LocalDate.show(pattern: String) = format(DateTimeFormatter.ofPattern(pattern))

/** Events under every day they touch, or with [once] only under their first day in the range. */
private fun byDay(events: List<Event>, from: LocalDate, until: LocalDate, once: Boolean = false): Map<LocalDate, List<Event>> {
    val zone = ZoneId.systemDefault()
    val out = sortedMapOf<LocalDate, MutableList<Event>>()
    for (e in events) {
        var d = maxOf(e.firstDay(zone), from)
        val last = if (once) d else minOf(e.lastDay(zone), until.minusDays(1))
        while (d <= last) { out.getOrPut(d) { mutableListOf() }.add(e); d = d.plusDays(1) }
    }
    out.values.forEach { l -> l.sortWith(compareBy({ !it.allDay }, { it.begin })) }
    return out
}

/** Armed events are filled with the calendar color, others only tinted, so alarms stand out at a glance. */
@Composable
private fun colors(e: Event, armed: Boolean): Pair<Color, Color> {
    val base = Color(e.color).copy(alpha = 1f)
    if (armed) return base to if (base.luminance() > 0.4f) Color.Black else Color.White
    return base.copy(alpha = 0.16f).compositeOver(MaterialTheme.colorScheme.surface) to MaterialTheme.colorScheme.onSurface
}

@Composable
private fun EventCard(e: Event, ui: CalendarUi) {
    val res = LocalResources.current
    val ctx = LocalContext.current
    val armed = ui.armed(e)
    val (bg, fg) = colors(e, armed)
    val past = e.end <= ui.now
    val zone = ZoneId.systemDefault()
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (e.allDay) 36.dp else 56.dp).clip(RoundedCornerShape(12.dp))
            .background(if (past) bg.copy(alpha = bg.alpha * 0.5f) else bg).clickable { ui.open(e) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(
                e.title, color = fg, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textDecoration = if (e.declined) TextDecoration.LineThrough else null,
            )
            if (e.allDay && e.firstDay(zone) != e.lastDay(zone)) Text(
                "${e.firstDay(zone).localized("dMMM")} – ${e.lastDay(zone).localized("dMMM")}",
                color = fg.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall, maxLines = 1,
            )
            if (!e.allDay) {
                // From a day on, times alone would be misleading.
                val long = e.end - e.begin >= DAY
                val from = if (long) e.firstDay(zone).localized("dMMM") + " " else ""
                val to = if (long) e.lastDay(zone).localized("dMMM") + " " else ""
                val ring = if (armed) Planner.planEvent(e, ui.state, ui.now).firstOrNull() else null
                Text(
                    "$from${clock(ctx, e.begin)} – $to${clock(ctx, e.end)}" + (ring?.let { res.getString(R.string.rings_short, clock(ctx, it.trigger)) } ?: ""),
                    color = fg.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall, maxLines = 1,
                )
            }
        }
        if (ui.canArm(e)) IconButton({ ui.toggle(e) }) {
            Icon(
                painterResource(if (armed) R.drawable.ic_alarm else R.drawable.ic_alarm_add),
                if (armed) res.getString(R.string.alarm_turn_off) else res.getString(R.string.alarm_turn_on),
                tint = if (armed) fg else fg.copy(alpha = 0.55f),
            )
        }
    }
}

@Composable
private fun DayLabel(day: LocalDate, modifier: Modifier = Modifier) {
    val isToday = day == today()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            day.show("EEE"), style = MaterialTheme.typography.labelMedium,
            color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        DayNumber(day, isToday, false)
    }
}

@Composable
private fun DayNumber(day: LocalDate, isToday: Boolean, selected: Boolean, dim: Boolean = false) {
    val c = MaterialTheme.colorScheme
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(
            when { isToday -> c.primary; selected -> c.secondaryContainer; else -> Color.Transparent }
        ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "${day.dayOfMonth}", style = MaterialTheme.typography.titleMedium,
            color = when {
                isToday -> c.onPrimary; selected -> c.onSecondaryContainer
                dim -> c.onSurfaceVariant.copy(alpha = 0.5f); else -> c.onSurface
            },
        )
    }
}

@Composable
fun ListView(ui: CalendarUi, toToday: Int, onMonth: (YearMonth) -> Unit) {
    val res = LocalResources.current
    val start = remember(ui.now / MINUTE) { today() }
    var days by rememberSaveable { mutableLongStateOf(45L) }
    val until = start.plusDays(days)
    val groups = byDay(rememberEvents(ui, start, until), start, until, once = true).toList()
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
                if (groups.isEmpty()) Text(res.getString(R.string.no_events_until, until.localized("dMMMM")), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (days < 720) TextButton({ days += 45 }) { Text(res.getString(R.string.show_more)) }
            }
        }
    }
}

private class Slot(val event: Event, val column: Int, var columns: Int)

/** Places overlapping events side by side. */
private fun layout(events: List<Event>): List<Slot> {
    val out = mutableListOf<Slot>()
    var cluster = mutableListOf<Slot>()
    val ends = mutableListOf<Long>()
    fun close() { cluster.forEach { it.columns = ends.size }; out += cluster; cluster = mutableListOf(); ends.clear() }
    for (e in events.sortedWith(compareBy({ it.begin }, { -it.end }))) {
        if (ends.isNotEmpty() && ends.all { it <= e.begin }) close()
        val end = maxOf(e.end, e.begin + 20 * MINUTE) // very short events still need room
        val free = ends.indexOfFirst { it <= e.begin }
        if (free >= 0) ends[free] = end else ends += end
        cluster += Slot(e, if (free >= 0) free else ends.size - 1, 1)
    }
    close()
    return out
}

private val HOUR: Dp = 56.dp
private val GUTTER = 44.dp
private val LINE = 12.sp // line height of titles in the week view

@Composable
fun WeekView(ui: CalendarUi, toToday: Int, onMonth: (YearMonth) -> Unit) {
    val base = remember { today().weekStart() }
    val pager = rememberPagerState(CENTER) { 2 * CENTER }
    val density = LocalDensity.current
    val hourSize = with(density) { minOf(10.sp.toDp(), 12.dp).toSp() } // the column does not grow with the font
    val scroll = rememberScrollState(with(density) { (HOUR * 7).roundToPx() })
    LaunchedEffect(toToday) { if (toToday > 0) pager.animateScrollToPage(CENTER + ChronoUnit.WEEKS.between(base, today().weekStart()).toInt()) }
    LaunchedEffect(pager.currentPage) { onMonth(YearMonth.from(base.plusWeeks((pager.currentPage - CENTER).toLong()).plusDays(3))) }

    HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
        val start = base.plusWeeks((page - CENTER).toLong())
        val days = List(7) { start.plusDays(it.toLong()) }
        val events = rememberEvents(ui, start, start.plusDays(7))
        val zone = ZoneId.systemDefault()
        // Events of a day or longer go to the top, like all-day events.
        val (long, timed) = events.partition { it.allDay || it.end - it.begin >= DAY }
        val longByDay = byDay(long, start, start.plusDays(7))
        val line = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = GUTTER)) {
                days.forEach { d ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        DayLabel(d)
                        val all = longByDay[d].orEmpty()
                        all.take(2).forEach { Block(it, ui, with(density) { LINE.toDp() } + 6.dp, Modifier.fillMaxWidth().padding(vertical = 1.dp)) }
                        if (all.size > 2) Text("+${all.size - 2}", fontSize = 10.sp)
                    }
                }
            }
            HorizontalDivider(Modifier.padding(top = 4.dp), color = line)
            Row(Modifier.weight(1f).verticalScroll(scroll).height(HOUR * 24)) {
                Box(Modifier.width(GUTTER).fillMaxHeight()) {
                    for (h in 1..23) Text(
                        "%02d:00".format(h), Modifier.offset(y = HOUR * h - 8.dp).fillMaxWidth().padding(end = 6.dp),
                        textAlign = TextAlign.End, fontSize = hourSize, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    for (h in 1..23) HorizontalDivider(Modifier.offset(y = HOUR * h), color = line)
                    Row(Modifier.fillMaxSize()) {
                        days.forEach { d -> DayColumn(d, byDay(timed, d, d.plusDays(1))[d].orEmpty(), ui, zone, Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayColumn(day: LocalDate, events: List<Event>, ui: CalendarUi, zone: ZoneId, modifier: Modifier) {
    fun hour(millis: Long): Float {
        val t = Instant.ofEpochMilli(millis).atZone(zone)
        return when {
            t.toLocalDate() < day -> 0f
            t.toLocalDate() > day -> 24f
            else -> t.hour + t.minute / 60f
        }
    }
    BoxWithConstraints(modifier.fillMaxHeight().padding(end = 1.dp)) {
        layout(events).forEach { s ->
            val top = hour(s.event.begin)
            val height = (HOUR * (hour(s.event.end) - top)).coerceAtLeast(18.dp)
            val w = maxWidth / s.columns
            Block(s.event, ui, height, Modifier.offset(w * s.column, HOUR * top).width(w))
        }
        if (day == today()) HorizontalDivider(
            Modifier.offset(y = HOUR * hour(ui.now)), 2.dp, MaterialTheme.colorScheme.error,
        )
    }
}

/** Shows only as many lines of the title as fit completely into [height], and the alarm icon if there is room for it. */
@Composable
private fun Block(e: Event, ui: CalendarUi, height: Dp, modifier: Modifier) {
    val res = LocalResources.current
    val armed = ui.armed(e)
    val (bg, fg) = colors(e, armed)
    val shape = RoundedCornerShape(4.dp)
    val line = with(LocalDensity.current) { LINE.toDp() }
    val room = height - 1.dp
    val icon = armed && room >= line + 14.dp
    val lines = ((room - if (icon) 14.dp else 0.dp) / line).toInt().coerceAtLeast(1)
    Column(
        modifier.height(height).padding(0.5.dp).clip(shape).background(bg)
            .border(BorderStroke(1.dp, Color(e.color).copy(alpha = if (armed) 1f else 0.5f)), shape)
            .clickable { ui.open(e) }
            .semantics { if (armed && !icon) stateDescription = res.getString(R.string.alarm_on) }.padding(horizontal = 2.dp),
    ) {
        Text(
            e.title, color = fg, fontSize = 10.sp, lineHeight = LINE, overflow = TextOverflow.Clip, maxLines = lines,
            textDecoration = if (e.declined) TextDecoration.LineThrough else null,
        )
        if (icon) Icon(painterResource(R.drawable.ic_alarm), res.getString(R.string.alarm_on), Modifier.padding(top = 2.dp).size(12.dp), tint = fg)
    }
}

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
