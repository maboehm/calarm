package de.maboehm.calarm

import android.content.Context
import android.text.format.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun clock(ctx: Context, millis: Long, seconds: Boolean = false): String {
    val s = if (seconds && millis % MINUTE != 0L) ":ss" else ""
    val pattern = if (DateFormat.is24HourFormat(ctx)) "HH:mm$s" else "h:mm$s a"
    return DateTimeFormatter.ofPattern(pattern).format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
}

fun duration(millis: Long): String {
    val sec = (millis + 500) / 1000
    return when {
        sec < 60 -> "$sec s"
        sec < 3600 -> if (sec % 60 == 0L) "${sec / 60} min" else "${sec / 60} min ${sec % 60} s"
        else -> minutes((sec / 60).toInt())
    }
}

fun minutes(min: Int): String = when {
    min < 60 -> "$min min"
    min % 60 == 0 -> "${min / 60} h"
    else -> "${min / 60} h ${min % 60} min"
}

fun leadText(min: Int) = if (min == 0) "At start time" else "${minutes(min)} before"

fun startsIn(begin: Long, now: Long): String {
    val min = Math.floorDiv(begin - now + MINUTE / 2, MINUTE).toInt()
    return when {
        min > 0 -> "Starts in ${minutes(min)}"
        min == 0 -> "Starts now"
        else -> "Started ${minutes(-min)} ago"
    }
}
