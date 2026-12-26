package com.stickly.core

import com.stickly.core.engine.OccurrenceStatus.*
import com.stickly.core.engine.ReminderEngine
import com.stickly.core.model.Completion
import com.stickly.core.model.Frequency
import com.stickly.core.model.Recurrence
import com.stickly.core.model.Recurrence.Rule
import com.stickly.core.model.RecurrenceEnd
import com.stickly.core.model.Reminder
import com.stickly.core.model.ReminderColor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class ReminderEngineTest {
    private val berlin = TimeZone.of("Europe/Berlin")
    private val daily = Rule(Frequency.DAILY)
    private fun at(s: String, zone: TimeZone = berlin): Instant = LocalDateTime.parse(s).toInstant(zone)
    private fun ldt(s: String) = LocalDateTime.parse(s)
    private fun d(s: String) = LocalDate.parse(s)

    private fun reminder(start: String, time: String = "09:00", rule: Recurrence? = null, lead: Int = 0) = Reminder(
        id = 1, title = "t", startDate = d(start), time = LocalTime.parse(time), recurrence = rule, leadMinutes = lead, createdAt = at("2026-01-01T00:00"),
    )
    private fun create(r: Reminder, now: String) = ReminderEngine.schedule(r, null, at(now), berlin)
    private fun edit(old: Reminder, now: String, change: Reminder.() -> Reminder) = ReminderEngine.schedule(old.change(), old, at(now), berlin)
    private fun Reminder.done(now: String) = ReminderEngine.complete(this, at(now), berlin).reminder
    private fun Reminder.due(now: String) = ReminderEngine.dueCount(this, at(now), berlin)
    private fun Reminder.pinned(now: String) = ReminderEngine.isPinned(this, at(now), berlin)
    private fun Reminder.snoozed(until: String, now: String) = ReminderEngine.snooze(this, at(until), at(now), berlin)
    private fun Reminder.hold(now: String) = ReminderEngine.hold(this, at(now), berlin)
    private fun Reminder.shown(now: String) = ReminderEngine.pinned(this, at(now), berlin)?.let { it.occurrence.toString() to it.missed }
    private fun Reminder.assertNext(s: String?) = assertEquals(s, next?.toString())

    // --- создание

    @Test fun pastSinglePinsAtOnce() {
        val r = create(reminder("2025-12-01"), "2026-01-10T12:00")
        r.assertNext("2025-12-01T09:00")
        assertTrue(r.pinned("2026-01-10T12:00"))
        assertEquals(1, r.due("2026-01-10T12:00"))
        r.done("2026-01-10T12:01").assertNext(null)
    }

    @Test fun createIgnoresStaleState() {
        val r = create(reminder("2026-02-01").copy(next = ldt("2020-01-01T00:00"), snoozedUntil = at("2030-01-01T00:00")), "2026-01-10T12:00")
        r.assertNext("2026-02-01T09:00")
        assertNull(r.snoozedUntil)
    }

    @Test fun repeatingFromPastStartsToday() {
        val r = create(reminder("2025-06-01", rule = daily), "2026-01-10T12:00")
        r.assertNext("2026-01-10T09:00")
        assertEquals(1, r.due("2026-01-10T12:00"))
        create(reminder("1990-05-20", rule = Rule(Frequency.YEARLY)), "2026-01-10T12:00").assertNext("2026-05-20T09:00")
    }

    @Test fun repeatingEntirelyInPastKeepsLast() {
        val rule = Rule(Frequency.DAILY, end = RecurrenceEnd.Count(3))
        val r = create(reminder("2025-06-01", rule = rule), "2026-01-10T12:00")
        r.assertNext("2025-06-03T09:00")
        assertEquals(1, r.due("2026-01-10T12:00"))
    }

    @Test fun ruleWithoutOccurrencesIsNotLost() {
        val rule = Rule(Frequency.DAILY, end = RecurrenceEnd.Until(d("2026-01-01")))
        create(reminder("2026-02-01", rule = rule), "2026-01-10T12:00").assertNext("2026-02-01T09:00")
    }

    @Test fun timeIsTruncatedToSeconds() {
        val r = create(reminder("2026-01-10").copy(time = LocalTime(12, 0, 5, 999_000_000)), "2026-01-10T12:00:06")
        assertEquals(LocalTime(12, 0, 5), r.time)
        assertTrue(r.pinned("2026-01-10T12:00:06"))
    }

    // --- редактирование

    @Test fun cosmeticEditKeepsProgressAndSnooze() {
        val old = create(reminder("2026-01-01", rule = daily), "2026-01-01T08:00").done("2026-01-05T10:00")
            .snoozed("2026-01-06T19:00", "2026-01-05T12:00")
        val new = edit(old, "2026-01-07T12:00") { copy(title = "x", color = ReminderColor.SKY, leadMinutes = 10, next = null, snoozedUntil = null) }
        assertEquals(old.copy(title = "x", color = ReminderColor.SKY, leadMinutes = 10), new)
    }

    @Test fun cosmeticEditOfArchivedStaysArchived() {
        val old = create(reminder("2026-01-01"), "2026-01-01T08:00").done("2026-01-01T10:00")
        edit(old, "2026-01-07T12:00") { copy(title = "x") }.assertNext(null)
    }

    @Test fun timeChangeAfterDoneDoesNotRepin() {
        val old = create(reminder("2026-01-01", rule = daily), "2026-01-01T08:00").done("2026-01-05T10:00")
        edit(old, "2026-01-05T14:00") { copy(time = LocalTime(9, 30)) }.assertNext("2026-01-06T09:30")
        edit(old, "2026-01-05T14:00") { copy(time = LocalTime(18, 0)) }.assertNext("2026-01-05T18:00")
    }

    @Test fun overdueStaysPinnedOnTimeChange() {
        val old = create(reminder("2026-01-05", rule = Rule(Frequency.WEEKLY)), "2026-01-05T08:00")
        val new = edit(old, "2026-01-06T12:00") { copy(time = LocalTime(10, 0)) }
        new.assertNext("2026-01-05T10:00")
        assertTrue(new.pinned("2026-01-06T12:00"))
    }

    @Test fun accumulatedCountSurvivesButNeverGrows() {
        val old = create(reminder("2026-01-05", rule = daily), "2026-01-05T08:00")
        assertEquals(3, old.due("2026-01-07T12:00"))
        assertEquals(3, edit(old, "2026-01-07T12:00") { copy(time = LocalTime(10, 0)) }.due("2026-01-07T12:00"))
        val single = create(reminder("2026-01-05"), "2026-01-05T08:00")
        val repeating = edit(single, "2026-01-20T12:00") { copy(recurrence = daily) }
        repeating.assertNext("2026-01-20T09:00")
        assertEquals(1, repeating.due("2026-01-20T12:00"))
    }

    @Test fun overdueMovedToLaterToday() {
        val old = create(reminder("2026-01-05", rule = daily), "2026-01-05T08:00")
        val new = edit(old, "2026-01-05T12:00") { copy(time = LocalTime(18, 0)) }
        new.assertNext("2026-01-05T18:00")
        assertFalse(new.pinned("2026-01-05T12:00"))
    }

    @Test fun changingOnlyEnd() {
        val old = create(reminder("2026-01-05", rule = daily), "2026-01-05T08:00").done("2026-01-05T08:30") // выполнено заранее
        fun until(date: String) = Rule(Frequency.DAILY, end = RecurrenceEnd.Until(d(date)))
        edit(old, "2026-01-05T08:40") { copy(recurrence = until("2026-02-01")) }.assertNext("2026-01-06T09:00")
        edit(old, "2026-01-05T08:40") { copy(recurrence = until("2026-01-05")) }.assertNext(null)
        // уже висит — не исчезает, даже если конец поставили раньше
        edit(old, "2026-01-06T12:00") { copy(recurrence = until("2026-01-05")) }.assertNext("2026-01-06T09:00")
    }

    @Test fun startMovedToNowPins() {
        val old = create(reminder("2026-01-01", rule = daily), "2026-01-01T08:00").done("2026-01-05T10:00")
        val new = edit(old, "2026-01-05T14:00:30") { copy(startDate = d("2026-01-05"), time = LocalTime(14, 0)) }
        assertTrue(new.pinned("2026-01-05T14:00:30"))
        edit(old, "2026-01-05T14:00") { copy(startDate = d("2026-02-05")) }.assertNext("2026-02-05T09:00")
    }

    @Test fun repeatRemovedStaysOnCurrentOccurrence() {
        val old = create(reminder("2026-01-01", rule = daily), "2026-01-01T08:00").done("2026-01-05T10:00")
        val new = edit(old, "2026-01-05T14:00") { copy(recurrence = null) }
        assertEquals(d("2026-01-06"), new.startDate)
        new.assertNext("2026-01-06T09:00")
    }

    @Test fun singleRescheduled() {
        val old = create(reminder("2026-01-01"), "2026-01-01T08:00")
        val snoozed = old.snoozed("2026-01-03T09:00", "2026-01-01T10:00")
        val new = edit(snoozed, "2026-01-02T12:00") { copy(startDate = d("2026-01-09")) }
        new.assertNext("2026-01-09T09:00")
        assertNull(new.snoozedUntil)
        edit(old.done("2026-01-02T12:00"), "2026-01-03T12:00") { copy(startDate = d("2026-01-09")) }.assertNext("2026-01-09T09:00")
    }

    // --- выполнение, lead, отложить

    @Test fun completeInsideLeadWindow() {
        val r = create(reminder("2026-01-05", rule = daily, lead = 60), "2026-01-04T12:00")
        assertFalse(r.pinned("2026-01-05T07:59"))
        assertEquals(0, r.due("2026-01-05T07:59"))
        assertTrue(r.pinned("2026-01-05T08:00"))
        assertEquals(1, r.due("2026-01-05T08:00"))
        val next = r.done("2026-01-05T08:10")
        next.assertNext("2026-01-06T09:00")
        assertFalse(next.pinned("2026-01-05T09:00"))
    }

    @Test fun completeFarAheadAdvancesByOne() {
        val r = create(reminder("2026-01-05", rule = Rule(Frequency.WEEKLY)), "2026-01-01T12:00").done("2026-01-01T12:00")
        r.assertNext("2026-01-12T09:00")
        r.done("2026-01-01T12:00").assertNext("2026-01-19T09:00")
    }

    @Test fun completeClosesAccumulated() {
        val r = create(reminder("2026-01-05", rule = daily), "2026-01-05T08:00")
        val t = ReminderEngine.complete(r, at("2026-01-08T09:00"), berlin, skipped = true)
        assertEquals(4, r.due("2026-01-08T09:00")) // ровно в момент события оно уже наступило
        t.reminder.assertNext("2026-01-09T09:00")
        assertEquals((5..8).map { Completion(0, 1, ldt("2026-01-0${it}T09:00"), at("2026-01-08T09:00"), true) }, t.completions)
        assertEquals(emptyList(), ReminderEngine.complete(r.copy(next = null), at("2026-01-08T09:00"), berlin).completions)
    }

    @Test fun lastOccurrenceArchives() {
        val r = create(reminder("2026-01-05", rule = Rule(Frequency.DAILY, end = RecurrenceEnd.Count(2))), "2026-01-05T08:00")
        r.done("2026-01-05T10:00").apply { assertNext("2026-01-06T09:00") }.done("2026-01-06T10:00").assertNext(null)
    }

    @Test fun snoozeHidesUntilMoment() {
        val r = create(reminder("2026-01-05"), "2026-01-05T08:00")
        val s = r.snoozed("2026-01-05T11:00", "2026-01-05T10:00")
        assertFalse(s.pinned("2026-01-05T10:59"))
        assertTrue(s.pinned("2026-01-05T11:00"))
        assertEquals(1, s.due("2026-01-05T10:00"))
        assertNull(s.done("2026-01-05T10:00").snoozedUntil)
        val archived = r.copy(next = null)
        assertEquals(archived, archived.snoozed("2026-01-05T11:00", "2026-01-05T10:00"))
        assertNull(ReminderEngine.triggerAt(archived, berlin))
    }

    @Test fun restoreReturnsExactState() {
        val before = create(reminder("2026-01-05", rule = daily), "2026-01-05T08:00")
        for (state in listOf(before.snoozed("2026-01-07T11:00", "2026-01-07T10:00"), before.hold("2026-01-07T10:00"))) {
            val t = ReminderEngine.complete(state, at("2026-01-07T10:30"), berlin)
            assertEquals(state, ReminderEngine.restore(t.reminder, t.completions))
        }
    }

    @Test fun restoreOutOfOrderKeepsEarliest() {
        val a = create(reminder("2026-01-05", rule = daily), "2026-01-05T08:00")
        val t1 = ReminderEngine.complete(a, at("2026-01-05T10:00"), berlin)
        val t2 = ReminderEngine.complete(t1.reminder, at("2026-01-06T10:00"), berlin)
        val undoFirst = ReminderEngine.restore(t2.reminder, t1.completions)
        undoFirst.assertNext("2026-01-05T09:00")
        assertEquals(undoFirst, ReminderEngine.restore(undoFirst, t2.completions))
    }

    @Test fun restoreDoesNotOverrideRescheduledSingle() {
        val t = ReminderEngine.complete(create(reminder("2026-01-05"), "2026-01-05T08:00"), at("2026-01-05T10:00"), berlin)
        val moved = edit(t.reminder, "2026-01-05T11:00") { copy(startDate = d("2026-02-01")) }
        assertEquals(moved, ReminderEngine.restore(moved, t.completions))
    }

    // --- отложенное не глушит следующие повторения

    @Test fun snoozeIsLimitedByNextOccurrence() {
        val r = create(reminder("2026-01-07", rule = daily, lead = 30), "2026-01-07T08:00") // среда
        val s = r.snoozed("2026-01-12T09:00", "2026-01-07T10:00") // до понедельника
        assertEquals(at("2026-01-08T08:30"), s.snoozedUntil)
        assertFalse(s.pinned("2026-01-08T08:29"))
        assertEquals("2026-01-08T09:00" to 1, s.shown("2026-01-08T08:30"))
        // короткая отсрочка и разовое — ровно как просили
        assertEquals(at("2026-01-07T11:00"), r.snoozed("2026-01-07T11:00", "2026-01-07T10:00").snoozedUntil)
        assertEquals(at("2026-03-01T11:00"), create(reminder("2026-01-07"), "2026-01-07T08:00").snoozed("2026-03-01T11:00", "2026-01-07T10:00").snoozedUntil)
    }

    @Test fun snoozeOfUpcomingPostponesItself() {
        val r = create(reminder("2026-01-07", rule = daily), "2026-01-06T12:00")
        assertEquals(at("2026-01-07T15:00"), r.snoozed("2026-01-07T15:00", "2026-01-06T12:00").snoozedUntil)
        assertEquals(at("2026-01-08T09:00"), r.snoozed("2026-01-09T15:00", "2026-01-06T12:00").snoozedUntil)
    }

    // --- leadMinutes: наступившее везде считается по моменту закрепления

    @Test fun leadCountsTheSameEverywhere() {
        val r = create(reminder("2026-01-05", rule = daily, lead = 60), "2026-01-05T07:00")
        assertEquals("2026-01-05T09:00" to 0, r.shown("2026-01-06T07:59"))
        assertEquals("2026-01-06T09:00" to 1, r.shown("2026-01-06T08:00"))
        assertEquals(2, r.due("2026-01-06T08:00"))
        val t = ReminderEngine.complete(r, at("2026-01-06T08:00"), berlin)
        assertEquals(listOf("2026-01-05T09:00" to true, "2026-01-06T09:00" to false), t.completions.map { it.occurrence.toString() to it.skipped })
        t.reminder.assertNext("2026-01-07T09:00")
        assertFalse(t.reminder.pinned("2026-01-06T09:00"))
    }

    @Test fun nextChangeCoversPinEventAndNext() {
        val r = create(reminder("2026-01-05", rule = daily, lead = 60), "2026-01-05T07:00")
        fun change(now: String) = ReminderEngine.nextChange(r, at(now), berlin)
        assertEquals(at("2026-01-05T08:00"), change("2026-01-05T07:00"))
        assertEquals(at("2026-01-05T09:00"), change("2026-01-05T08:00"))
        assertEquals(at("2026-01-06T08:00"), change("2026-01-05T09:00"))
        assertNull(ReminderEngine.nextChange(create(reminder("2026-01-05"), "2026-01-05T07:00"), at("2026-01-06T07:00"), berlin))
    }

    @Test fun hugeGroupIsLimitedButUndoReturnsToStart() {
        val r = create(reminder("2025-01-01", rule = daily), "2025-01-01T08:00")
        val t = ReminderEngine.complete(r, at("2026-01-01T10:00"), berlin)
        assertEquals(100, t.completions.size)
        assertEquals(1, t.completions.count { !it.skipped })
        assertEquals(r, ReminderEngine.restore(t.reminder, t.completions))
    }

    // --- удержание

    @Test fun heldSurvivesClockGoingBack() {
        val r = create(reminder("2026-01-05", rule = daily), "2026-01-05T08:00").hold("2026-01-07T10:00")
        assertEquals(r, r.hold("2026-01-07T10:00"))
        assertEquals(ldt("2026-01-07T09:00"), r.heldThrough)
        val back = "2026-01-06T03:00"
        assertEquals("2026-01-07T09:00" to 2, r.shown(back))
        assertEquals(r, r.hold(back))
        assertEquals(3, r.due(back))
        assertEquals(List(3) { OVERDUE }, ReminderEngine.calendar(listOf(r), emptyList(), d("2026-01-01"), d("2026-01-07"), at(back), berlin).map { it.status })
        val done = ReminderEngine.complete(r, at(back), berlin)
        assertEquals(3, done.completions.size)
        done.reminder.assertNext("2026-01-08T09:00")
        assertFalse(done.reminder.pinned(back))
        assertEquals(r, ReminderEngine.restore(done.reminder, done.completions))
    }

    @Test fun heldSurvivesZoneChange() {
        val la = TimeZone.of("America/Los_Angeles")
        val r = create(reminder("2026-01-05"), "2026-01-05T08:00").hold("2026-01-05T09:00")
        assertTrue(ReminderEngine.isPinned(r, at("2026-01-05T09:00"), la))
        assertFalse(ReminderEngine.isPinned(r.copy(heldThrough = null), at("2026-01-05T09:00"), la))
    }

    @Test fun clocksThatRanAheadDoNotEatTheFuture() {
        val r = create(reminder("2026-01-05", rule = daily), "2026-01-05T08:00").hold("2027-01-05T10:00")
        val now = "2026-01-05T10:00"
        assertEquals("2026-01-05T09:00" to 0, r.shown(now))
        r.done(now).assertNext("2026-01-06T09:00")
    }

    @Test fun snoozeReleasesHoldAndEditKeepsIt() {
        val r = create(reminder("2026-01-05", lead = 60), "2026-01-05T07:00").hold("2026-01-05T08:10")
        assertFalse(r.snoozed("2026-01-05T08:30", "2026-01-05T08:10").pinned("2026-01-05T08:20"))
        assertTrue(edit(r, "2026-01-05T08:20") { copy(title = "x", leadMinutes = 0) }.pinned("2026-01-05T08:20"))
        assertFalse(edit(r, "2026-01-05T08:20") { copy(startDate = d("2026-02-01")) }.pinned("2026-01-05T08:20"))
    }

    // --- время и пояса

    @Test fun dstGapAndOverlap() {
        val gap = create(reminder("2026-03-28", "02:30", daily), "2026-03-28T01:00").done("2026-03-28T03:00")
        gap.assertNext("2026-03-29T02:30")
        assertEquals(Instant.parse("2026-03-29T01:30:00Z"), ReminderEngine.triggerAt(gap, berlin)) // показано в 03:30 летнего
        ReminderEngine.complete(gap, Instant.parse("2026-03-29T01:30:00Z"), berlin).reminder.assertNext("2026-03-30T02:30")

        val overlap = create(reminder("2026-10-25", "02:30", daily), "2026-10-24T12:00")
        val first = Instant.parse("2026-10-25T00:30:00Z")
        assertEquals(first, ReminderEngine.triggerAt(overlap, berlin))
        // второй проход 02:30 тем же утром не вызывает повторения
        val done = ReminderEngine.complete(overlap, first, berlin).reminder
        done.assertNext("2026-10-26T02:30")
        assertFalse(ReminderEngine.isPinned(done, Instant.parse("2026-10-25T01:30:00Z"), berlin))
    }

    @Test fun leadIsRealTimeAcrossDst() {
        val r = create(reminder("2026-03-29", "09:00", lead = 24 * 60), "2026-03-01T00:00")
        assertEquals(Instant.parse("2026-03-28T07:00:00Z"), ReminderEngine.triggerAt(r, berlin))
    }

    @Test fun floatingTimeFollowsZone() {
        val tokyo = TimeZone.of("Asia/Tokyo"); val la = TimeZone.of("America/Los_Angeles")
        val r = create(reminder("2026-01-05", rule = daily), "2026-01-04T12:00")
        assertEquals(at("2026-01-05T09:00", tokyo), ReminderEngine.triggerAt(r, tokyo))
        // выполнено утром в Токио, затем перелёт на запад, где 5-е ещё не наступило: 5-е не возвращается
        val done = ReminderEngine.complete(r, at("2026-01-05T09:01", tokyo), tokyo).reminder
        done.assertNext("2026-01-06T09:00")
        assertEquals(at("2026-01-06T09:00", la), ReminderEngine.triggerAt(done, la))
        assertEquals(0, ReminderEngine.dueCount(done, at("2026-01-05T09:00", la), la))
    }

    @Test fun skippedLocalDay() { // Самоа, 30 декабря 2011 не существовало
        val apia = TimeZone.of("Pacific/Apia")
        val r = reminder("2011-12-29", rule = daily).copy(next = ldt("2011-12-29T09:00"))
        val done = ReminderEngine.complete(r, at("2011-12-29T10:00", apia), apia).reminder
        done.assertNext("2011-12-30T09:00")
        assertTrue(ReminderEngine.triggerAt(done, apia)!! > at("2011-12-29T10:00", apia))
    }

    // --- календарь

    private fun calendar(r: Reminder, history: List<Completion>, from: String, to: String, now: String) =
        ReminderEngine.calendar(listOf(r), history, d(from), d(to), at(now), berlin).map { "${it.at} ${it.status}" }

    @Test fun calendarMixesPastPresentFuture() {
        val r0 = create(reminder("2026-01-05", rule = daily), "2026-01-05T08:00")
        val t1 = ReminderEngine.complete(r0, at("2026-01-05T10:00"), berlin)
        val t2 = ReminderEngine.complete(t1.reminder, at("2026-01-06T10:00"), berlin, skipped = true)
        val history = t1.completions + t2.completions
        assertEquals(
            listOf("2026-01-05T09:00 DONE", "2026-01-06T09:00 SKIPPED", "2026-01-07T09:00 OVERDUE", "2026-01-08T09:00 OVERDUE", "2026-01-09T09:00 UPCOMING"),
            calendar(t2.reminder, history, "2026-01-01", "2026-01-09", "2026-01-08T12:00"),
        )
        val snoozed = t2.reminder.snoozed("2026-01-08T19:00", "2026-01-08T12:00")
        assertEquals(
            listOf("2026-01-08T19:00 SNOOZED", "2026-01-09T09:00 UPCOMING", "2026-01-10T09:00 UPCOMING"),
            calendar(snoozed, history, "2026-01-07", "2026-01-10", "2026-01-08T12:00"),
        )
        assertEquals(listOf("2026-01-07T09:00 OVERDUE"), calendar(snoozed, history, "2026-01-07", "2026-01-07", "2026-01-11T12:00"))
        assertEquals(listOf("2026-01-05T09:00 DONE"), calendar(r0.copy(next = null), history.take(1), "2026-01-01", "2026-02-01", "2026-01-08T12:00"))
    }

    @Test fun calendarHasNoDuplicateOccurrences() {
        val r = create(reminder("2026-01-05", rule = daily), "2026-01-05T08:00")
        val history = listOf("2026-01-05T09:00", "2026-01-06T09:00", "2026-01-06T09:00").mapIndexed { i, s ->
            Completion(i + 1L, 1, ldt(s), at("2026-01-07T10:00"))
        }
        val points = ReminderEngine.calendar(listOf(r), history, d("2026-01-01"), d("2026-01-31"), at("2026-01-07T12:00"), berlin)
        assertEquals(points.size, points.distinctBy { it.occurrence }.size)
        assertEquals(27, points.size)
        assertEquals(points.sortedBy { it.at }, points)
        assertEquals(DONE, points[1].status)
    }

    @Test fun calendarFarFutureMonth() {
        val r = create(reminder("2026-01-01", rule = Rule(Frequency.WEEKLY, weekDays = setOf(DayOfWeek.MONDAY))), "2026-01-01T08:00")
        assertEquals(4, calendar(r, emptyList(), "2060-02-01", "2060-02-29", "2026-01-01T08:00").size)
    }

    // --- повторная приёмка

    /** «Заранее» больше суток: повесили раньше самого события и только потом включили повтор. */
    @Test fun repeatEnabledWhilePinnedDaysAhead() {
        val single = create(reminder("2026-01-11", lead = 2 * 24 * 60), "2026-01-10T10:00")
        assertTrue(single.pinned("2026-01-10T10:00"))
        val repeating = edit(single, "2026-01-10T10:00") { copy(recurrence = daily) }
        assertTrue(repeating.pinned("2026-01-10T10:00"))
        repeating.assertNext("2026-01-11T09:00") // завтрашнее событие не потерялось
    }

    @Test fun repeatEnabledAfterSnoozeIsNotMuted() {
        val single = create(reminder("2026-01-07"), "2026-01-07T10:00").snoozed("2026-01-12T09:00", "2026-01-07T10:00")
        val repeating = edit(single, "2026-01-07T11:00") { copy(recurrence = daily) }
        assertFalse(repeating.pinned("2026-01-07T12:00"))
        assertTrue(repeating.pinned("2026-01-08T09:00"))
    }

    @Test fun longerLeadShortensSnooze() {
        val r = create(reminder("2026-01-07", rule = daily), "2026-01-07T10:00").snoozed("2026-01-08T09:00", "2026-01-07T10:00")
        val edited = edit(r, "2026-01-07T11:00") { copy(leadMinutes = 60) }
        assertTrue(edited.pinned("2026-01-08T08:00"))
        assertFalse(edited.pinned("2026-01-08T07:59"))
    }
}
