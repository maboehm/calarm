package de.maboehm.calarm

import org.junit.Assert.*
import org.junit.Test

class PlannerTest {
    private val now = 1_800_000_000_000L
    private fun ev(inMin: Int, key: String = "a", title: String = "Planning", recurring: Boolean = false, begin: Long = now + inMin * MINUTE) = Event(
        eventId = 1, seriesKey = key, altSeriesKey = "id:$key", title = title, begin = begin, end = begin + 30 * MINUTE,
        key = if (recurring) "$key@$begin" else key, altKey = if (recurring) "id:$key@$begin" else "id:$key",
        recurring = recurring, calendarKey = "cal",
    )
    private fun armed(e: Event, s: Settings = Settings()) = Planner.setArmed(AppState(s), e, true, Scope.OCCURRENCE)
    private fun AppState.sync(vararg e: Event, at: Long = now) = Planner.reconcile(this, e.toList(), at, at - DAY)
    private fun AppState.minutesBefore(e: Event) = planned.map { (e.begin - it.trigger) / MINUTE }

    @Test fun nothingRingsByDefault() = assertTrue(AppState().sync(ev(120)).planned.isEmpty())

    @Test fun leadPrecedenceIsEventThenCalendarThenDefault() {
        val e = ev(120)
        assertEquals(listOf(30L), armed(e).sync(e).minutesBefore(e))
        val cal = armed(e, Settings(calendars = mapOf("cal" to CalendarPref(leadMin = 10))))
        assertEquals(listOf(10L), cal.sync(e).minutesBefore(e))
        assertEquals(listOf(2L), Planner.setLead(cal, e, 2, Scope.OCCURRENCE).sync(e).minutesBefore(e))
    }

    @Test fun rulesMatchTitlesAndSkip() {
        val s = Settings(ruleTitles = listOf("plan"))
        assertTrue(Planner.isArmed(ev(60), AppState(s)))
        assertFalse(Planner.isArmed(ev(60, title = "Lunch"), AppState(s)))
        val all = AppState(Settings(ruleEveryEvent = true))
        assertTrue(Planner.isArmed(ev(60), all))
        assertFalse(Planner.isArmed(ev(60).copy(declined = true), all))
        assertFalse(Planner.isArmed(ev(60).copy(free = true), all))
        assertFalse(Planner.isArmed(ev(60).copy(unanswered = true), all))
        assertFalse(Planner.isArmed(ev(60).copy(allDay = true), all))
        // Turning on by hand beats the skip, turning off by hand beats the rule.
        val declined = ev(60).copy(declined = true)
        assertTrue(Planner.isArmed(declined, Planner.setArmed(all, declined, true, Scope.OCCURRENCE)))
        assertFalse(Planner.isArmed(ev(60), Planner.setArmed(all, ev(60), false, Scope.OCCURRENCE)))
    }

    @Test fun seriesAndSingleOccurrence() {
        val a = ev(60, "s", recurring = true); val b = ev(1500, "s", recurring = true)
        val single = Planner.setArmed(AppState(), a, true, Scope.OCCURRENCE)
        assertTrue(Planner.isArmed(a, single)); assertFalse(Planner.isArmed(b, single))
        val series = Planner.setArmed(AppState(), a, true, Scope.SERIES)
        assertTrue(Planner.isArmed(b, series))
        val except = Planner.setArmed(series, b, false, Scope.OCCURRENCE)
        assertFalse(Planner.isArmed(b, except)); assertTrue(Planner.isArmed(a, except))
        assertTrue(Planner.isArmed(b, Planner.setArmed(except, a, true, Scope.SERIES)))
    }

    @Test fun armedLateFallsBackToNextSensibleMoment() {
        for ((left, expected) in listOf(20 to 5L, 4 to 1L, 1 to 0L)) {
            val e = ev(left)
            assertEquals(listOf(expected), armed(e).sync(e).minutesBefore(e))
        }
        val started = ev(-1)
        assertTrue(armed(started).sync(started).planned.isEmpty())
    }

    @Test fun ringsOnceEvenIfCalendarIsReadAgain() {
        val e = ev(60)
        var s = armed(e).sync(e)
        val t = s.planned.single().trigger
        s = s.sync(e, at = t) // refresh in the very moment the alarm is due must not lose it
        assertEquals(t, s.planned.single().trigger)
        s = Planner.fire(s, t)
        assertEquals(1, s.ringing.size)
        s = s.copy(active = emptyList()).sync(e, at = t + 1000)
        assertTrue(s.planned.isEmpty())
    }

    @Test fun alarmMissedWhilePhoneWasOffStillRings() {
        val e = ev(60)
        val s = armed(e).sync(e).sync(e, at = e.begin + 5 * MINUTE)
        assertEquals(1, Planner.fire(s, e.begin + 5 * MINUTE).ringing.size)
        assertTrue(armed(e).sync(e).sync(e, at = e.end + MINUTE).planned.isEmpty())
    }

    @Test fun movedMeetingRingsAgainAndCancelledOneStops() {
        val e = ev(60)
        val t = e.begin - 30 * MINUTE
        val rung = Planner.fire(armed(e).sync(e), t)
        val moved = e.copy(begin = e.begin + 120 * MINUTE, end = e.end + 120 * MINUTE)
        val s = rung.sync(moved, at = t)
        assertTrue(s.active.isEmpty())
        assertEquals(listOf(30L), s.minutesBefore(moved))
        assertTrue(rung.sync(at = t).active.isEmpty())
        assertTrue(rung.sync(e.copy(canceled = true), at = t).active.isEmpty())
        assertEquals(1, rung.sync(e, at = t).active.size)
    }

    @Test fun newEventKeepsAlarmAfterFirstSync() {
        val local = ev(60).copy(key = "id:a", seriesKey = "id:a")
        val s = armed(local)
        assertTrue(Planner.isArmed(ev(60), s))
        val off = Planner.setArmed(s, ev(60), false, Scope.OCCURRENCE)
        assertFalse(Planner.isArmed(ev(60), off))
    }

    @Test fun secondAlarm() {
        val e = ev(60); val conf = Settings(finalAlarm = true)
        var s = armed(e, conf).sync(e)
        assertEquals(listOf(30L, 1L), s.minutesBefore(e))
        s = Planner.fire(s, s.planned.first().trigger).copy(active = emptyList())
        s = s.sync(e, at = e.begin - 20 * MINUTE)
        assertEquals(listOf(1L), s.minutesBefore(e))
        assertEquals(1, armed(e, conf.copy(finalLeadMin = 45)).sync(e).planned.size)
    }

    @Test fun snoozeLengths() {
        val s = Settings()
        fun at(min: Int) = Planner.snoozeMillis(now + min * MINUTE, now, s) / 1000
        assertEquals(300, at(30))
        assertEquals(30, at(5)); assertEquals(30, at(-10))
        assertEquals(300, at(6))
        assertEquals(60 * 9, Planner.snoozeMillis(now + 10 * MINUTE, now, s.copy(snoozeEarlySec = 1800)) / 1000)
    }

    @Test fun snoozeThenRingAgain() {
        val e = ev(60); val t = e.begin - 30 * MINUTE
        var s = Planner.snooze(Planner.fire(armed(e).sync(e), t), t, auto = false)
        assertTrue(s.ringing.isEmpty())
        assertEquals(t + 5 * MINUTE, Planner.nextWake(s))
        assertTrue(Planner.fire(s, t + MINUTE).ringing.isEmpty())
        s = Planner.fire(s, t + 5 * MINUTE)
        assertEquals(1, s.ringing.size)
        assertNull(Planner.nextWake(s))
    }

    @Test fun choosingTheDefaultTimeFollowsTheDefaultAgain() {
        val e = ev(120)
        val own = Planner.setLead(armed(e), e, 5, Scope.OCCURRENCE)
        val back = Planner.setLead(own, e, 30, Scope.OCCURRENCE)
        assertEquals(20, Planner.lead(e, back.copy(settings = Settings(leadMin = 20))))
        // But if the series has its own time, going back to 30 for one event must stick.
        val a = ev(60, "s", recurring = true)
        val series = Planner.setLead(AppState(), a, 5, Scope.SERIES)
        assertEquals(30, Planner.lead(a, Planner.setLead(series, a, 30, Scope.OCCURRENCE)))
    }

    @Test fun offeredTimes() {
        val e = ev(120)
        assertEquals(listOf(30, 5, 0), Planner.leadChoices(e, AppState()))
        assertEquals(listOf(30, 12, 5, 0), Planner.leadChoices(e, Planner.setLead(armed(e), e, 12, Scope.OCCURRENCE)))
        assertEquals(listOf(30, 0), Planner.leadChoices(e, AppState(Settings(leadChoices = emptyList()))))
    }

    @Test fun filterShowsEventsByAlarm() {
        val byRule = ev(60); val plain = ev(60, "b", "Lunch"); val byHand = ev(60, "c", "Lunch")
        val base = Planner.setArmed(AppState(Settings(ruleTitles = listOf("plan"))), byHand, true, Scope.OCCURRENCE)
        fun shown(f: Filter) = base.copy(settings = base.settings.copy(filter = f)).let { s ->
            listOf(byRule, plain, byHand).filter { Planner.isShown(it, s) }
        }
        assertEquals(listOf(byRule, plain, byHand), shown(Filter.ALL))
        assertEquals(listOf(byRule, byHand), shown(Filter.WITH_ALARM))
        assertEquals(listOf(plain), shown(Filter.WITHOUT_ALARM))
    }

    @Test fun hiddenDetailsAreRemovedAndComeBack() {
        val e = ev(60).copy(location = "Room"); val t = e.begin - 30 * MINUTE
        val s = armed(e, Settings(hideDetails = true, finalAlarm = true)).sync(e)
        assertEquals(listOf("", ""), Planner.hideDetails(s).planned.map { it.title + it.location })
        val ringing = Planner.hideDetails(Planner.fire(s, t))
        assertEquals("", ringing.ringing.single().alarm.run { title + location })
        val shown = ringing.copy(settings = Settings()).sync(e, at = t)
        assertEquals("PlanningRoom", Planner.hideDetails(shown).ringing.single().alarm.run { title + location })
    }

    @Test fun changingAnEventMakesItRingAgain() {
        val e = ev(60); val t = e.begin - 30 * MINUTE
        val dismissed = Planner.fire(armed(e).sync(e), t).copy(active = emptyList())
        assertEquals(listOf(10L), Planner.setLead(dismissed, e, 10, Scope.OCCURRENCE).sync(e, at = t).minutesBefore(e))
    }
}
