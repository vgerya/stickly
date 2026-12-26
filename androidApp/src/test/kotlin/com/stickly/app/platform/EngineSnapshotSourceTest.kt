package com.stickly.app.platform

import com.stickly.core.engine.ReminderEngine
import com.stickly.core.model.Frequency
import com.stickly.core.model.Recurrence
import com.stickly.core.model.RecurrenceEnd
import com.stickly.core.model.Reminder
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
import org.junit.Test

class EngineSnapshotSourceTest {
    private val noon = NOON.toInstant(UTC)
    private val source = object {
        private val engine = EngineSnapshotSource { _, e -> throw e }
        fun snapshot(
            reminders: List<Reminder>, now: Instant, zone: TimeZone, held: Map<Long, LocalDateTime> = emptyMap(),
        ) = engine.snapshot(reminders, now, zone, held)
    }
    private val daily = reminder(1).copy(recurrence = Recurrence.Rule(Frequency.DAILY))

    @Test fun `ждущее будит в момент закрепления`() {
        val s = source.snapshot(listOf(reminder(1).copy(leadMinutes = 30), reminder(2)), noon - 1.hours, UTC)
        assertTrue(s.pinned.isEmpty())
        assertEquals(noon - 30.minutes, s.nextWake)
    }

    @Test fun `висящее разовое больше не будит`() {
        val s = source.snapshot(listOf(reminder(1)), noon + 1.hours, UTC)
        assertEquals(1, s.pinned.single().dueCount)
        assertNull(s.nextWake)
    }

    @Test fun `накопившееся ежедневное показывает последнее и будит к следующему`() {
        val s = source.snapshot(listOf(daily), noon + 2.days + 1.hours, UTC)
        val item = s.pinned.single()
        assertEquals(3, item.dueCount)
        assertEquals(LocalDateTime(2026, 3, 12, 12, 0), item.occurrence)
        assertEquals(noon + 3.days, s.nextWake)
    }

    @Test fun `следующее повторение закрепляется заранее поверх просроченного`() {
        val r = daily.copy(leadMinutes = 60)
        assertEquals(noon + 1.days - 1.hours, source.snapshot(listOf(r), noon + 1.hours, UTC).nextWake)
        val s = source.snapshot(listOf(r), noon + 1.days - 1.hours, UTC)
        assertEquals(2, s.pinned.single().dueCount)
        assertEquals(noon + 1.days, s.nextWake)
    }

    @Test fun `отложенное возвращается в свой срок, выполненное и конец правила не будят`() {
        val snoozed = ReminderEngine.snooze(daily, noon + 3.hours)
        val waiting = source.snapshot(listOf(snoozed), noon + 1.hours, UTC)
        assertTrue(waiting.pinned.isEmpty())
        assertEquals(noon + 3.hours, waiting.nextWake)
        assertEquals(noon + 3.hours, source.snapshot(listOf(snoozed), noon + 3.hours, UTC).pinned.single().pinnedAt)

        assertEquals(ShadeSnapshot(emptyList(), null), source.snapshot(listOf(daily.copy(next = null)), noon, UTC))
        val ended = daily.copy(recurrence = Recurrence.Rule(Frequency.DAILY, end = RecurrenceEnd.Count(2)))
        assertNull(source.snapshot(listOf(ended), noon + 5.days, UTC).nextWake)
        assertEquals(2, source.snapshot(listOf(ended), noon + 5.days, UTC).pinned.single().dueCount)
    }

    @Test fun `крайние даты не ломают расчёт`() {
        val far = reminder(1, LocalDateTime(9999, 12, 31, 23, 59))
        val past = reminder(2, LocalDateTime(1, 1, 1, 0, 0))
        val s = source.snapshot(listOf(far, past), noon, UTC)
        assertEquals(listOf(2L), s.pinned.map { it.reminder.id })
        assertEquals(LocalDateTime(9999, 12, 31, 23, 59).toInstant(UTC), s.nextWake)
    }

    @Test fun `удержанное висит с тем же счётчиком, даже если часы ушли назад`() {
        val upTo = LocalDateTime(2026, 3, 12, 12, 0)
        val s = source.snapshot(listOf(daily), noon - 5.days, UTC, mapOf(1L to upTo))
        assertEquals(3, s.pinned.single().dueCount)
        assertEquals(upTo, s.pinned.single().occurrence)
    }
}
