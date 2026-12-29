package de.maboehm.calarm

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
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
import java.time.temporal.ChronoUnit

private val HOUR: Dp = 56.dp
private val GUTTER = 44.dp
private val LINE = 12.sp // line height of titles in the week view

@Composable
fun WeekView(ui: CalendarUi, toToday: Int, onMonth: (YearMonth) -> Unit) {
    val ctx = LocalContext.current
    val base = remember { today().weekStart() }
    val pager = rememberPagerState(CENTER) { 2 * CENTER }
    val density = LocalDensity.current
    val hourSize = with(density) { minOf(10.sp.toDp(), 12.dp).toSp() } // the column does not grow with the font
    val scroll = rememberScrollState(with(density) { (HOUR * 7).roundToPx() })
    LaunchedEffect(toToday) {
        if (toToday > 0) pager.animateScrollToPage(CENTER + ChronoUnit.WEEKS.between(base, today().weekStart()).toInt())
    }
    LaunchedEffect(pager.currentPage) { onMonth(YearMonth.from(base.plusWeeks((pager.currentPage - CENTER).toLong()).plusDays(3))) }

    HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
        val start = base.plusWeeks((page - CENTER).toLong())
        val days = List(7) { start.plusDays(it.toLong()) }
        val events = rememberEvents(ui, start, start.plusDays(7)).orEmpty()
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
                        all.take(2).forEach {
                            Block(it, ui, with(density) { LINE.toDp() } + 6.dp, Modifier.fillMaxWidth().padding(vertical = 1.dp))
                        }
                        if (all.size > 2) Text("+${all.size - 2}", fontSize = 10.sp)
                    }
                }
            }
            HorizontalDivider(Modifier.padding(top = 4.dp), color = line)
            Row(Modifier.weight(1f).verticalScroll(scroll).height(HOUR * 24)) {
                Box(Modifier.width(GUTTER).fillMaxHeight()) {
                    for (h in 1..23) Text(
                        hourLabel(ctx, h), Modifier.offset(y = HOUR * h - 8.dp).fillMaxWidth().padding(end = 6.dp),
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
    val ctx = LocalContext.current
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
            // The visible text is cut to fit, so screen readers get all of it.
            .semantics {
                contentDescription = "${e.title}, ${eventTime(ctx, e)}"
                if (armed) stateDescription = res.getString(R.string.alarm_on)
            }
            .padding(horizontal = 2.dp),
    ) {
        Text(
            e.title, color = fg, fontSize = 10.sp, lineHeight = LINE, overflow = TextOverflow.Clip, maxLines = lines,
            textDecoration = if (e.declined) TextDecoration.LineThrough else null,
        )
        if (icon) Icon(painterResource(R.drawable.ic_alarm), null, Modifier.padding(top = 2.dp).size(12.dp), tint = fg)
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
