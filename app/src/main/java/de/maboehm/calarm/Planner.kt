package de.maboehm.calarm

const val TEST_KEY = "test"

/** All decisions about what rings when. Free of Android code so it can be unit tested. */
object Planner {

    private fun AppState.occurrence(e: Event) = overrides[e.key] ?: overrides[e.altKey]
    private fun AppState.series(e: Event) =
        if (e.recurring) overrides[e.seriesKey] ?: overrides[e.altSeriesKey] else null

    fun ruleMatches(e: Event, s: Settings): Boolean {
        if (s.skipDeclined && e.declined || s.skipFree && e.free || s.skipUnanswered && e.unanswered) return false
        return s.ruleEveryEvent || s.ruleTitles.any { it.isNotBlank() && e.title.contains(it.trim(), ignoreCase = true) }
    }

    /** This occurrence's own setting wins over the series, which wins over the rules. */
    fun isArmed(e: Event, state: AppState): Boolean {
        if (e.allDay || e.canceled) return false
        return state.occurrence(e)?.armed ?: state.series(e)?.armed ?: ruleMatches(e, state.settings)
    }

    /** Whether the calendar views show this event. */
    fun isShown(e: Event, state: AppState): Boolean = when (state.settings.filter) {
        Filter.ALL -> true
        Filter.WITH_ALARM -> isArmed(e, state)
        Filter.WITHOUT_ALARM -> !isArmed(e, state)
    }

    fun ownLead(e: Event, state: AppState): Int? = state.occurrence(e)?.leadMin ?: state.series(e)?.leadMin

    fun inheritedLead(e: Event, state: AppState): Int =
        state.settings.calendars[e.calendarKey]?.leadMin ?: state.settings.leadMin

    fun lead(e: Event, state: AppState): Int = ownLead(e, state) ?: inheritedLead(e, state)

    fun handledId(key: String, kind: Kind) = "$key|$kind"

    private fun AppState.wasHandled(e: Event, kind: Kind) =
        handled[handledId(e.key, kind)] == e.begin || handled[handledId(e.altKey, kind)] == e.begin

    fun planEvent(e: Event, state: AppState, now: Long): List<Planned> {
        if (!isArmed(e, state) || e.end <= now && e.begin <= now) return emptyList()
        val lead = lead(e, state)

        fun time(kind: Kind, wanted: Long, fallbacks: List<Long>): Long? {
            if (state.wasHandled(e, kind)) return null
            // Was due but has not rung yet (phone was off, or we are racing the alarm itself): still due.
            state.planned.find {
                (it.key == e.key || it.key == e.altKey) && it.kind == kind && it.begin == e.begin && it.trigger <= now
            }?.let { return it.trigger }
            return (listOf(wanted) + fallbacks).firstOrNull { it > now }
        }

        // Armed too late for the wanted lead time: ring at the next sensible moment before the start instead.
        val main = time(Kind.MAIN, e.begin - lead * MINUTE, listOf(5, 1, 0).map { e.begin - it * MINUTE })
        val s = state.settings
        val final = if (s.finalAlarm && s.finalLeadMin < lead)
            time(Kind.FINAL, e.begin - s.finalLeadMin * MINUTE, emptyList()).takeIf { it != main } else null

        fun planned(kind: Kind, at: Long) = Planned(e.key, e.altKey, kind, at, e.begin, e.end, e.title, e.location)
        return listOfNotNull(main?.let { planned(Kind.MAIN, it) }, final?.let { planned(Kind.FINAL, it) })
    }

    /** Recomputes the plan from the calendar. [windowStart] is where the queried range began. */
    fun reconcile(state: AppState, events: List<Event>, now: Long, windowStart: Long): AppState {
        val byKey = events.associateBy { it.key }
        val byAlt = events.associateBy { it.altKey }
        val planned = events.distinctBy { it.key }.flatMap { planEvent(it, state, now) } +
            state.planned.filter { it.key == TEST_KEY }
        // Takes over title and location as well: they may have changed, or be hidden no longer.
        val active = state.active.map { a ->
            val e = byKey[a.alarm.key] ?: byAlt[a.alarm.key]
            if (e == null) a else a.copy(alarm = a.alarm.copy(title = e.title, location = e.location))
        }.filter { a ->
            val e = byKey[a.alarm.key] ?: byAlt[a.alarm.key]
            when {
                a.alarm.key == TEST_KEY -> true
                e == null -> a.alarm.end <= windowStart // too old to be in the range; otherwise it was deleted
                else -> isArmed(e, state) && e.begin == a.alarm.begin
            }
        }
        return state.copy(
            planned = planned.sortedBy { it.trigger },
            active = active,
            handled = state.handled.filterValues { it > now - 2 * DAY },
        )
    }

    /** Applied to every state before it is shown or saved, so hidden details can't get out. */
    fun hideDetails(state: AppState): AppState {
        if (!state.settings.hideDetails) return state
        fun Planned.hidden() = if (key == TEST_KEY) this else copy(title = "", location = "")
        return state.copy(
            planned = state.planned.map { it.hidden() },
            active = state.active.map { it.copy(alarm = it.alarm.hidden()) },
        )
    }

    /** Moves everything that is due into the ringing state. */
    fun fire(state: AppState, now: Long): AppState {
        val (due, later) = state.planned.partition { it.trigger <= now }
        val dueByKey = due.sortedBy { it.trigger }.associateBy { it.key }
        val kept = state.active.filter { it.alarm.key !in dueByKey }
            .map { if (it.nextRing <= now) it.copy(ringing = true) else it }
        return state.copy(
            planned = later,
            active = kept + dueByKey.values.map { Active(it, now, true) },
            handled = state.handled + due.filter { it.key != TEST_KEY }.associate { handledId(it.key, it.kind) to it.begin },
        )
    }

    fun snoozeMillis(begin: Long, now: Long, s: Settings): Long {
        val left = begin - now
        val late = s.snoozeLateSec * 1000L
        if (left <= s.lateThresholdMin * MINUTE) return late
        // A long snooze must never carry past the start of the meeting.
        return minOf(s.snoozeEarlySec * 1000L, left - MINUTE).coerceAtLeast(late)
    }

    fun snoozeMillis(state: AppState, now: Long): Long =
        state.ringing.minOfOrNull { snoozeMillis(it.alarm.begin, now, state.settings) } ?: 0

    fun snooze(state: AppState, now: Long, auto: Boolean): AppState {
        val until = now + if (auto) state.settings.autoSnoozeMin * MINUTE else snoozeMillis(state, now)
        return state.copy(active = state.active.map { if (it.ringing) it.copy(ringing = false, nextRing = until) else it })
    }

    fun nextWake(state: AppState): Long? =
        (state.planned.map { it.trigger } + state.active.filter { !it.ringing }.map { it.nextRing }).minOrNull()

    private fun edit(state: AppState, e: Event, scope: Scope, change: (Override) -> Override, clear: (Override) -> Override): AppState {
        val key = if (scope == Scope.SERIES) e.seriesKey else e.key
        val alt = if (scope == Scope.SERIES) e.altSeriesKey else e.altKey
        val map = state.overrides.toMutableMap()
        val new = change(map[key] ?: map[alt] ?: Override())
        fun ofSeries(k: String) = k.startsWith(e.seriesKey + "@") || k.startsWith(e.altSeriesKey + "@")
        if (scope == Scope.SERIES) map.keys.filter(::ofSeries).forEach { map[it] = clear(map.getValue(it)) }
        map.remove(alt)
        map[key] = new
        // A deliberate change means the user wants to hear from this event again.
        val handled = state.handled.filterKeys { h ->
            val k = h.substringBeforeLast('|')
            !(k == key || k == alt || scope == Scope.SERIES && ofSeries(k))
        }
        return state.copy(overrides = map.filterValues { !it.isEmpty }, handled = handled)
    }

    fun setArmed(state: AppState, e: Event, armed: Boolean, scope: Scope) =
        edit(state, e, scope, { it.copy(armed = armed) }, { it.copy(armed = null) })

    /** Choosing the default time removes the event's own setting, so it follows later changes of the default. */
    fun setLead(state: AppState, e: Event, leadMin: Int, scope: Scope): AppState {
        val seriesDiffers = scope == Scope.OCCURRENCE && state.series(e)?.leadMin != null
        val own = leadMin.takeIf { it != inheritedLead(e, state) || seriesDiffers }
        return edit(state, e, scope, { it.copy(leadMin = own) }, { it.copy(leadMin = null) })
    }

    /** The times to offer for an event, longest first. Always includes the one in use, and 0 for "at start". */
    fun leadChoices(e: Event, state: AppState): List<Int> =
        (state.settings.leadChoices + lead(e, state) + inheritedLead(e, state) + 0).distinct().sortedDescending()
}
