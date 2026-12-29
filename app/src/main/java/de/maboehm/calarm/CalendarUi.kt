package de.maboehm.calarm

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the views need to show events and react to taps. */
class CalendarUi(
    val state: AppState,
    val now: Long,
    /** Changes whenever events have to be read again. */
    val version: Int,
    val open: (Event) -> Unit,
    val toggle: (Event) -> Unit,
) {
    fun armed(e: Event) = Planner.isArmed(e, state)
    fun canArm(e: Event) = !e.allDay && !e.canceled && e.begin > now
}

/** Loads the events of whole days [from] until (excluding) [to] and keeps them up to date. */
@Composable
fun rememberEvents(ui: CalendarUi, from: LocalDate, to: LocalDate): List<Event> {
    val ctx = LocalContext.current
    val events by produceState(emptyList<Event>(), from, to, ui.version, ui.state.settings.calendars) {
        val zone = ZoneId.systemDefault()
        value = withContext(Dispatchers.IO) {
            runCatching {
                CalendarSource.events(
                    ctx, from.atStartOfDay(zone).toInstant().toEpochMilli(),
                    to.atStartOfDay(zone).toInstant().toEpochMilli(), ui.state.settings,
                )
            }.getOrNull().orEmpty().filter { !it.canceled && it.firstDay(zone) < to && it.lastDay(zone) >= from }
        }
    }
    return events
}

const val CENTER = 5000 // pagers start in the middle so you can swipe both ways

fun today() = LocalDate.now()
fun LocalDate.weekStart(): LocalDate = with(WeekFields.of(Locale.getDefault()).dayOfWeek(), 1)
fun LocalDate.show(pattern: String) = format(DateTimeFormatter.ofPattern(pattern))

/** Events under every day they touch, or with [once] only under their first day in the range. */
fun byDay(events: List<Event>, from: LocalDate, until: LocalDate, once: Boolean = false): Map<LocalDate, List<Event>> {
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
fun colors(e: Event, armed: Boolean): Pair<Color, Color> {
    val base = Color(e.color).copy(alpha = 1f)
    if (armed) return base to if (base.luminance() > 0.4f) Color.Black else Color.White
    return base.copy(alpha = 0.16f).compositeOver(MaterialTheme.colorScheme.surface) to MaterialTheme.colorScheme.onSurface
}

@Composable
fun EventCard(e: Event, ui: CalendarUi) {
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
fun DayLabel(day: LocalDate, modifier: Modifier = Modifier) {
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
fun DayNumber(day: LocalDate, isToday: Boolean, selected: Boolean, dim: Boolean = false) {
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
