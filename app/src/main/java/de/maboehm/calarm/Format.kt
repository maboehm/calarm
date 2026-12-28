package de.maboehm.calarm

import android.content.Context
import android.content.res.Resources
import android.text.format.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun clock(ctx: Context, millis: Long, seconds: Boolean = false): String {
    val s = if (seconds && millis % MINUTE != 0L) ":ss" else ""
    val pattern = if (DateFormat.is24HourFormat(ctx)) "HH:mm$s" else "h:mm$s a"
    return DateTimeFormatter.ofPattern(pattern).format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
}

fun duration(res: Resources, millis: Long): String {
    val sec = (millis + 500) / 1000
    return when {
        sec < 60 -> res.getString(R.string.seconds, sec)
        sec < 3600 -> if (sec % 60 == 0L) res.getString(R.string.minutes, sec / 60) else res.getString(R.string.minutes_seconds, sec / 60, sec % 60)
        else -> minutes(res, (sec / 60).toInt())
    }
}

fun minutes(res: Resources, min: Int): String = when {
    min < 60 -> res.getString(R.string.minutes, min)
    min % 60 == 0 -> res.getString(R.string.hours, min / 60)
    else -> res.getString(R.string.hours_minutes, min / 60, min % 60)
}

fun leadText(res: Resources, min: Int) = if (min == 0) res.getString(R.string.at_start_time) else res.getString(R.string.before, minutes(res, min))

fun startsIn(res: Resources, begin: Long, now: Long): String {
    val min = Math.floorDiv(begin - now + MINUTE / 2, MINUTE).toInt()
    return when {
        min > 0 -> res.getString(R.string.starts_in, minutes(res, min))
        min == 0 -> res.getString(R.string.starts_now)
        else -> res.getString(R.string.started_ago, minutes(res, -min))
    }
}

/** Formats a date the way the current language does, e.g. "Tuesday, 29 December" or "Dienstag, 29. Dezember". */
fun LocalDate.localized(skeleton: String): String {
    val locale = Locale.getDefault()
    return format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale))
}
