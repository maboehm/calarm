package de.maboehm.calarm

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.os.UserManager
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** Reads the calendar store shared by all accounts on the device. Never writes to it. */
object CalendarSource {

    // Google appends this when "this and following events" splits a series; the rest stays the same.
    private val splitSuffix = Regex("_R\\d{8}(T\\d{6}Z?)?$")

    fun hasPermission(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun canRead(ctx: Context) = hasPermission(ctx) && ctx.getSystemService(UserManager::class.java).isUserUnlocked

    fun calendars(ctx: Context): List<CalendarInfo> {
        val cols = arrayOf(
            Calendars._ID, Calendars.ACCOUNT_TYPE, Calendars.ACCOUNT_NAME, Calendars.OWNER_ACCOUNT,
            Calendars.CALENDAR_DISPLAY_NAME, Calendars.CALENDAR_COLOR, Calendars.VISIBLE,
        )
        return ctx.contentResolver.query(Calendars.CONTENT_URI, cols, null, null, null).rows {
            val name = getString(4).orEmpty()
            CalendarInfo(
                id = getLong(0),
                key = listOf(getString(1), getString(2), getString(3) ?: name).joinToString("|"),
                name = name.ifBlank { getString(2).orEmpty() },
                account = getString(2).orEmpty(),
                color = getInt(5),
                visible = getInt(6) == 1,
            )
        }.sortedWith(compareBy({ it.account }, { it.name.lowercase() }))
    }

    fun isEnabled(c: CalendarInfo, s: Settings) = s.calendars[c.key]?.enabled ?: c.visible

    /** Events overlapping the range, or null if the calendar can't be read right now. */
    fun events(ctx: Context, from: Long, to: Long, settings: Settings): List<Event>? {
        if (!canRead(ctx)) return null
        val all = calendars(ctx)
        if (all.isEmpty()) return null
        val calendars = all.filter { isEnabled(it, settings) }.associateBy { it.id }

        val uri = Instances.CONTENT_URI.buildUpon()
            .let { ContentUris.appendId(it, from); ContentUris.appendId(it, to); it.build() }
        val cols = arrayOf(
            Instances.EVENT_ID, Instances.BEGIN, Instances.END, Instances.TITLE, Instances.ALL_DAY,
            Instances.EVENT_LOCATION, Instances.DISPLAY_COLOR, Instances.CALENDAR_ID, Instances.RRULE, Instances.RDATE,
            Instances.ORIGINAL_ID, Instances.ORIGINAL_SYNC_ID, Instances.ORIGINAL_INSTANCE_TIME,
            Instances.SELF_ATTENDEE_STATUS, Instances.AVAILABILITY, Instances.STATUS,
        )
        class Row(val event: Event, val originalSyncId: String?, val slot: Long)

        val rows = (ctx.contentResolver.query(uri, cols, null, null, "${Instances.BEGIN} ASC") ?: return null).rows {
            val calendar = calendars[getLong(7)] ?: return@rows null
            val id = getLong(0)
            val originalId = if (isNull(10)) null else getLong(10)
            val recurring = !getString(8).isNullOrEmpty() || !getString(9).isNullOrEmpty() ||
                originalId != null || !getString(11).isNullOrEmpty()
            val slot = if (isNull(12)) getLong(1) else getLong(12)
            val altSeries = "id:${originalId ?: id}"
            val alt = if (recurring) "$altSeries@$slot" else altSeries
            Row(
                Event(
                    eventId = id, seriesKey = altSeries, key = alt, altSeriesKey = altSeries, altKey = alt,
                    title = getString(3)?.takeIf { it.isNotBlank() } ?: ctx.getString(R.string.no_title),
                    begin = getLong(1), end = getLong(2), allDay = getInt(4) == 1,
                    location = getString(5).orEmpty(),
                    color = if (isNull(6)) calendar.color else getInt(6),
                    calendarKey = calendar.key, recurring = recurring,
                    declined = getInt(13) == Attendees.ATTENDEE_STATUS_DECLINED,
                    unanswered = getInt(13) == Attendees.ATTENDEE_STATUS_INVITED,
                    free = getInt(14) == Events.AVAILABILITY_FREE,
                    canceled = !isNull(15) && getInt(15) == Events.STATUS_CANCELED,
                ),
                getString(11)?.takeIf { it.isNotEmpty() }, slot,
            )
        }.filterNotNull()

        val syncIds = syncIds(ctx, rows.map { it.event.eventId }.distinct())
        return rows.map { r ->
            val sync = (r.originalSyncId ?: syncIds[r.event.eventId])?.replace(splitSuffix, "") ?: return@map r.event
            r.event.copy(seriesKey = sync, key = if (r.event.recurring) "$sync@${r.slot}" else sync)
        }
    }

    private fun syncIds(ctx: Context, ids: List<Long>): Map<Long, String> = ids.chunked(400).flatMap { chunk ->
        ctx.contentResolver.query(
            Events.CONTENT_URI, arrayOf(Events._ID, Events._SYNC_ID),
            "${Events._ID} IN (${chunk.joinToString(",")})", null, null,
        ).rows { getString(1)?.takeIf { it.isNotEmpty() }?.let { getLong(0) to it } }.filterNotNull()
    }.toMap()

    private fun <T> Cursor?.rows(read: Cursor.() -> T): List<T> =
        this?.use { c -> buildList { while (c.moveToNext()) add(c.read()) } } ?: emptyList()
}

/** All-day events are stored in UTC; everything else is in real time. */
fun Event.firstDay(zone: ZoneId): LocalDate =
    Instant.ofEpochMilli(begin).atZone(if (allDay) ZoneOffset.UTC else zone).toLocalDate()

fun Event.lastDay(zone: ZoneId): LocalDate =
    Instant.ofEpochMilli(maxOf(begin, end - 1)).atZone(if (allDay) ZoneOffset.UTC else zone).toLocalDate()
