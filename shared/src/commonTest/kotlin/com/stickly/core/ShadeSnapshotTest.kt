package com.stickly.core

import com.stickly.core.engine.ReminderEngine
import com.stickly.core.model.Frequency
import com.stickly.core.model.Recurrence
import com.stickly.core.model.RecurrenceEnd
import com.stickly.core.model.Reminder
import com.stickly.core.shade.ShadeSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class ShadeSnapshotTest {
    private val start = LocalDateTime(2026, 3, 10, 12, 0)
    private val noon = start.toInstant(TimeZone.UTC)
    private fun reminder(id: Long, at: LocalDateTime = start) = Reminder(
        id = id, title = "t", startDate = at.date, time = at.time, next = at, createdAt = noon,
    )
    private val daily = reminder(1).copy(recurrence = Recurrence.Rule(Frequency.DAILY))
    private fun snapshot(now: Instant, vararg r: Reminder) = ShadeSnapshot.of(r.toList(), now, TimeZone.UTC) { _, e -> throw e }

    @Test fun waitingWakesAtPinMoment() {
        val s = snapshot(noon - 1.hours, reminder(1).copy(leadMinutes = 30), reminder(2))
        assertTrue(s.pinned.isEmpty())
        assertEquals(noon - 30.minutes, s.nextWake)
    }

    @Test fun pinnedSingleDoesNotWakeAgain() {
        val s = snapshot(noon + 1.hours, reminder(1))
        assertEquals(0, s.pinned.single().state.missed)
        assertNull(s.nextWake)
    }

    @Test fun accumulatedShowsLatestAndWakesForNext() {
        val s = snapshot(noon + 2.days + 1.hours, daily)
        assertEquals(LocalDateTime(2026, 3, 12, 12, 0) to 2, s.pinned.single().state.let { it.occurrence to it.missed })
        assertEquals(noon + 3.days, s.nextWake)
    }

    @Test fun leadWakesForPinAndForEvent() {
        val r = daily.copy(leadMinutes = 60)
        assertEquals(noon + 1.days - 1.hours, snapshot(noon + 1.hours, r).nextWake)
        val s = snapshot(noon + 1.days - 1.hours, r)
        assertEquals(1, s.pinned.single().state.missed)
        assertEquals(noon + 1.days, s.nextWake)
    }

    @Test fun snoozedDoneAndFinished() {
        val snoozed = ReminderEngine.snooze(daily, noon + 3.hours, noon, TimeZone.UTC)
        assertEquals(ShadeSnapshot(emptyList(), noon + 3.hours), snapshot(noon + 1.hours, snoozed))
        assertEquals(noon + 3.hours, snapshot(noon + 3.hours, snoozed).pinned.single().state.pinnedAt)
        assertEquals(ShadeSnapshot(emptyList(), null), snapshot(noon, daily.copy(next = null)))
        val ended = daily.copy(recurrence = Recurrence.Rule(Frequency.DAILY, end = RecurrenceEnd.Count(2)))
        assertNull(snapshot(noon + 5.days, ended).nextWake)
        assertEquals(1, snapshot(noon + 5.days, ended).pinned.single().state.missed)
    }

    @Test fun extremeDates() {
        val far = LocalDateTime(9999, 12, 31, 23, 59)
        val s = snapshot(noon, reminder(1, far), reminder(2, LocalDateTime(1, 1, 1, 0, 0)))
        assertEquals(listOf(2L), s.pinned.map { it.reminder.id })
        assertEquals(far.toInstant(TimeZone.UTC), s.nextWake)
    }

    @Test fun brokenReminderIsReportedNotDropped() {
        val beyond = Instant.fromEpochSeconds(Long.MAX_VALUE)
        val errors = mutableListOf<Long>()
        val broken = daily.copy(id = 7, heldThrough = LocalDateTime(999_999_999, 12, 31, 0, 0), leadMinutes = Int.MAX_VALUE)
        val s = ShadeSnapshot.of(listOf(broken, reminder(2)), beyond, TimeZone.UTC) { id, _ -> errors += id }
        assertEquals(s.unresolved, errors.toSet())
        assertEquals(setOf(7L, 2L), s.unresolved + s.pinned.map { it.reminder.id })
    }
}
