package com.stickly.core

import com.stickly.core.model.Frequency
import com.stickly.core.model.Recurrence
import com.stickly.core.engine.PinnedState
import com.stickly.core.model.Reminder
import com.stickly.core.shade.PinnedItem
import com.stickly.core.shade.RingState
import com.stickly.core.shade.ShadePlan
import com.stickly.core.shade.ShadePlanner
import com.stickly.core.shade.ShadeSnapshot
import com.stickly.core.shade.scheduleKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class ShadePlannerTest {
    private val UTC = TimeZone.UTC
    private val NOON = LocalDateTime(2026, 3, 10, 12, 0)
    private fun reminder(id: Long, at: LocalDateTime = NOON) = Reminder(
        id = id, title = "Напоминание $id", startDate = at.date, time = at.time, next = at,
        createdAt = Instant.fromEpochMilliseconds(0),
    )
    private fun pinned(r: Reminder, due: Int = 1, occurrence: LocalDateTime = r.next!!): PinnedItem {
        val at = occurrence.toInstant(UTC)
        return PinnedItem(r, PinnedState(occurrence, due - 1, at, maxOf(at, r.snoozedUntil ?: at)))
    }

    private val now = NOON.toInstant(UTC)
    private var rings = emptyMap<Long, RingState>()

    private fun step(vararg items: PinnedItem, waiting: List<Reminder> = emptyList(), at: Instant = now): ShadePlan =
        ShadePlanner.plan(items.map { it.reminder } + waiting, ShadeSnapshot(items.toList(), null), rings, at, maxVisible = 45)
            .also { rings = it.rings }

    private fun ShadePlan.alert() = posts.single().alert

    @Test fun ringsOncePerOccurrence() {
        val r = reminder(1)
        assertTrue(step(pinned(r)).alert())
        assertFalse(step(pinned(r)).alert())
        val nextDay = LocalDateTime(2026, 3, 11, 12, 0)
        assertTrue(step(pinned(r, due = 2, occurrence = nextDay)).alert())
        assertFalse(step(pinned(r, due = 2, occurrence = nextDay)).alert())
    }

    @Test fun everyReturnFromSnoozeRings() {
        val r = reminder(1)
        step(pinned(r))
        for (until in listOf(now + 10.minutes, now + 1.hours)) {
            val snoozed = r.copy(snoozedUntil = until)
            step(waiting = listOf(snoozed))
            assertTrue(step(pinned(snoozed)).alert())
            assertFalse(step(pinned(snoozed)).alert())
        }
    }

    @Test fun editIsSilentRescheduleRings() {
        val r = reminder(1)
        step(pinned(r))
        assertFalse(step(pinned(r.copy(title = "Другое"))).alert())
        val earlier = reminder(1, LocalDateTime(2026, 3, 10, 11, 30))
        assertFalse(step(pinned(earlier)).alert())
        val moved = reminder(1, LocalDateTime(2026, 3, 10, 11, 45))
        step(waiting = listOf(moved))
        assertTrue(step(pinned(moved)).alert())
    }

    @Test fun undoIsSilent() {
        val r = reminder(1)
        step(pinned(r))
        step(waiting = listOf(r.copy(next = null)))
        assertFalse(step(pinned(r)).alert())
        step()
        assertFalse(step(pinned(r)).alert())
        step()
        step(at = now + 2.days)
        assertTrue(rings.isEmpty())
    }

    @Test fun showsFreshestAndRemembersRest() {
        val items = (1L..60L).map { pinned(reminder(it, LocalDateTime(2026, 3, 10, 10, it.toInt() - 1))) }
        val plan = step(*items.toTypedArray())
        assertEquals((60L downTo 16L).toList(), plan.posts.map { it.item.reminder.id })
        assertEquals(15, plan.overflow)
        // Место освободилось: старое показываем без звука.
        assertTrue(step(*items.take(50).toTypedArray()).posts.none { it.alert })
    }

    @Test fun scheduleKeyIgnoresDayOrder() {
        fun key(vararg d: DayOfWeek) =
            reminder(1).copy(recurrence = Recurrence.Rule(Frequency.WEEKLY, weekDays = linkedSetOf(*d))).scheduleKey()
        assertEquals(key(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), key(DayOfWeek.FRIDAY, DayOfWeek.MONDAY))
    }

    @Test fun leadRingsAgainAtTheEvent() {
        val r = reminder(1).copy(leadMinutes = 30)
        assertTrue(step(pinned(r), at = now - 30.minutes).alert())
        assertFalse(step(pinned(r), at = now - 1.minutes).alert())
        assertTrue(step(pinned(r), at = now).alert())
        assertFalse(step(pinned(r), at = now + 1.minutes).alert())
    }

    @Test fun memoryFromRunawayClockDoesNotSilence() {
        val r = reminder(1).copy(recurrence = Recurrence.Rule(Frequency.DAILY))
        step(pinned(r, occurrence = LocalDateTime(2027, 3, 10, 12, 0)), at = now + 365.days)
        assertTrue(step(pinned(r)).alert())
    }
}
