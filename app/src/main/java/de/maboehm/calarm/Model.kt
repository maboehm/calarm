package de.maboehm.calarm

import kotlinx.serialization.Serializable

const val MINUTE = 60_000L
const val DAY = 24 * 60 * MINUTE

/** One occurrence of a calendar event, as read from the device calendar. */
data class Event(
    val eventId: Long,
    /** Stable identity of the event or of its whole series. */
    val seriesKey: String,
    /** Stable identity of this occurrence. Equals [seriesKey] for non-recurring events. */
    val key: String,
    /** Same two keys based on the local row id: used until a new event has synced and got its sync id. */
    val altSeriesKey: String,
    val altKey: String,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean = false,
    val location: String = "",
    val color: Int = 0,
    val calendarKey: String = "",
    val recurring: Boolean = false,
    val declined: Boolean = false,
    val unanswered: Boolean = false,
    val free: Boolean = false,
    val canceled: Boolean = false,
)

data class CalendarInfo(
    val id: Long,
    val key: String,
    val name: String,
    val account: String,
    val color: Int,
    val visible: Boolean,
)

@Serializable
data class CalendarPref(val enabled: Boolean? = null, val leadMin: Int? = null)

@Serializable
data class Override(val armed: Boolean? = null, val leadMin: Int? = null) {
    val isEmpty get() = armed == null && leadMin == null
}

/** Which events the calendar views show. Has no influence on what rings. */
@Serializable
enum class Filter { ALL, WITH_ALARM, WITHOUT_ALARM }

@Serializable
data class Settings(
    val leadMin: Int = 30,
    /** Times offered when changing a single event, besides "at start" and "other". */
    val leadChoices: List<Int> = listOf(30, 5),
    val finalAlarm: Boolean = false,
    val finalLeadMin: Int = 1,
    val snoozeEarlySec: Int = 300,
    val snoozeLateSec: Int = 30,
    /** From this many minutes before the start on, the short snooze applies. */
    val lateThresholdMin: Int = 5,
    val ringMinutes: Int = 10,
    val autoSnoozeMin: Int = 5,
    val soundUri: String? = null,
    val vibrate: Boolean = true,
    val fadeIn: Boolean = true,
    /** A button on the alarm screen instead of the slider. */
    val tapToDismiss: Boolean = false,
    /** Alarms don't say which event they are for, and its title and location are never saved. */
    val hideDetails: Boolean = false,
    val ruleEveryEvent: Boolean = false,
    val ruleTitles: List<String> = emptyList(),
    val skipDeclined: Boolean = true,
    val skipFree: Boolean = true,
    val skipUnanswered: Boolean = true,
    val calendars: Map<String, CalendarPref> = emptyMap(),
    val view: Int = 0,
    val filter: Filter = Filter.ALL,
    /** 0 follows the system, 1 is light, 2 is dark. */
    val theme: Int = 0,
)

@Serializable
enum class Kind { MAIN, FINAL }

@Serializable
data class Planned(
    val key: String,
    val altKey: String,
    val kind: Kind,
    val trigger: Long,
    val begin: Long,
    val end: Long,
    /** Empty if hidden, see [Settings.hideDetails]. */
    val title: String,
    val location: String = "",
)

/** An alarm that went off and has not been dismissed: ringing now, or snoozed until [nextRing]. */
@Serializable
data class Active(val alarm: Planned, val nextRing: Long, val ringing: Boolean)

@Serializable
data class AppState(
    val settings: Settings = Settings(),
    val overrides: Map<String, Override> = emptyMap(),
    val planned: List<Planned> = emptyList(),
    val active: List<Active> = emptyList(),
    /** "key|kind" to the start time it already rang for, so nothing rings twice. */
    val handled: Map<String, Long> = emptyMap(),
) {
    val ringing get() = active.filter { it.ringing }
}

enum class Scope { OCCURRENCE, SERIES }
