package com.stickly.app.platform

import com.stickly.core.model.Frequency
import com.stickly.core.model.Recurrence
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.toInstant
import org.junit.Test

class ShadePlannerTest {
    private val now = NOON.toInstant(UTC)
    private var rings = emptyMap<Long, RingState>()

    private fun step(vararg items: PinnedItem, waiting: List<com.stickly.core.model.Reminder> = emptyList(), at: kotlin.time.Instant = now): ShadePlan =
        ShadePlanner.plan(items.map { it.reminder } + waiting, ShadeSnapshot(items.toList(), null), rings, at)
            .also { rings = it.rings }

    private fun ShadePlan.alert() = posts.single().alert

    @Test fun `звенит один раз на повторение`() {
        val r = reminder(1)
        assertTrue(step(pinned(r)).alert())
        assertFalse(step(pinned(r)).alert())
        val nextDay = LocalDateTime(2026, 3, 11, 12, 0)
        assertTrue(step(pinned(r, due = 2, occurrence = nextDay)).alert())
        assertFalse(step(pinned(r, due = 2, occurrence = nextDay)).alert())
    }

    @Test fun `возврат из отложенного звенит каждый раз`() {
        val r = reminder(1)
        step(pinned(r))
        for (until in listOf(now + 10.minutes, now + 1.hours)) {
            val snoozed = r.copy(snoozedUntil = until)
            step(waiting = listOf(snoozed))
            assertTrue(step(pinned(snoozed)).alert())
            assertFalse(step(pinned(snoozed)).alert())
        }
    }

    @Test fun `правка висящего бесшумна, а перенос на будущее звенит в срок`() {
        val r = reminder(1)
        step(pinned(r))
        assertFalse(step(pinned(r.copy(title = "Другое"))).alert())
        val earlier = reminder(1, LocalDateTime(2026, 3, 10, 11, 30))
        assertFalse(step(pinned(earlier)).alert())
        val moved = reminder(1, LocalDateTime(2026, 3, 10, 11, 45))
        step(waiting = listOf(moved))
        assertTrue(step(pinned(moved)).alert())
    }

    @Test fun `отмена выполнения и отмена удаления бесшумны`() {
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

    @Test fun `показывает 45 самых свежих, об остальных помнит`() {
        val items = (1L..60L).map { pinned(reminder(it, LocalDateTime(2026, 3, 10, 10, it.toInt() - 1))) }
        val plan = step(*items.toTypedArray())
        assertEquals((60L downTo 16L).toList(), plan.posts.map { it.item.reminder.id })
        assertEquals(15, plan.overflow)
        // Место освободилось: старое показываем без звука.
        assertTrue(step(*items.take(50).toTypedArray()).posts.none { it.alert })
    }

    @Test fun `отпечаток расписания не зависит от порядка дней`() {
        fun key(vararg d: DayOfWeek) =
            reminder(1).copy(recurrence = Recurrence.Rule(Frequency.WEEKLY, weekDays = linkedSetOf(*d))).scheduleKey()
        assertEquals(key(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), key(DayOfWeek.FRIDAY, DayOfWeek.MONDAY))
    }
}
