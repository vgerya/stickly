package com.stickly.core

import com.stickly.core.calendar.CalendarEvent
import com.stickly.core.calendar.CalendarPlanner
import com.stickly.core.calendar.EventOrigin
import com.stickly.core.engine.ReminderEngine
import com.stickly.core.model.Reminder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class CalendarPlannerTest {
    private val zone = TimeZone.UTC
    private var now = Instant.parse("2027-01-02T12:00:00Z")
    private var store = emptyList<Reminder>()
    private var skipped = emptySet<String>()
    private fun event(id: Long, title: String, at: String, repeating: Boolean = false, lead: Int = 0) =
        LocalDateTime.parse(at).let { CalendarEvent(id, title, start = it, end = it.toInstant(zone) + 1.hours, repeating = repeating, leadMinutes = lead) }

    private fun sync(vararg events: CalendarEvent) {
        val plan = CalendarPlanner.plan(events.toList(), store, skipped, now, zone)
        for (r in plan.save) {
            val old = store.find { it.id == r.id && r.id != 0L }
            val saved = ReminderEngine.schedule(r, old, now, zone).copy(id = old?.id ?: ((store.maxOfOrNull { it.id } ?: 0) + 1))
            store = store.filter { it.id != saved.id } + saved
        }
        store = store.filter { it.id !in plan.drop }.map { ReminderEngine.hold(it, now, zone) }
    }
    private val open get() = store.filter { it.next != null }.sortedBy { it.next }.map { "${it.title} ${it.next}" }

    @Test fun followsTheCalendar() {
        sync(event(1, "Врач", "2027-01-05T10:00", lead = 30), event(2, "Прошло", "2027-01-02T09:00"))
        assertEquals(listOf("Врач 2027-01-05T10:00"), open)
        assertEquals(30, store.single().leadMinutes)
        sync(event(1, "Врач", "2027-01-05T10:00", lead = 30)) // без изменений — ничего
        assertEquals(1, store.size)
        // В Stickly поправили название, в календаре перенесли время: событие главнее.
        sync(event(1, "Врач", "2027-01-06T11:00", lead = 30))
        assertEquals(listOf("Врач 2027-01-06T11:00"), open)
        sync()
        assertTrue(store.isEmpty())
    }

    @Test fun editInSticklySurvivesUntilEventChanges() {
        val e = event(1, "Врач", "2027-01-05T10:00")
        sync(e)
        store = store.map { it.copy(title = "Стоматолог!", nagMinutes = 10) }
        sync(e)
        assertEquals("Стоматолог!", store.single().title)
        sync(e.copy(notes = "Кабинет 5"))
        assertEquals("Врач" to 10, store.single().run { title to nagMinutes })
    }

    /** Главное обещание: повисшее не исчезает, даже если событие удалили. */
    @Test fun pinnedStaysWhenEventIsDeleted() {
        val e = event(1, "Врач", "2027-01-02T13:00")
        sync(e)
        now += 2.hours
        sync(e)
        sync()
        assertEquals(listOf("Врач 2027-01-02T13:00"), open)
    }

    @Test fun repeatingShowsOnlyTheNearest() {
        val days = (2..6).map { event(7, "Планёрка", "2027-01-0${it}T15:00", repeating = true) }.toTypedArray()
        sync(*days)
        assertEquals(listOf("Планёрка 2027-01-02T15:00"), open)
        store = store.map { ReminderEngine.complete(it, now, zone).reminder }
        sync(*days)
        assertEquals(listOf("Планёрка 2027-01-03T15:00"), open)
        // Удалили в Stickly: этого дня больше нет, следующий придёт.
        val gone = store.single { it.next != null }
        skipped = setOf(EventOrigin.keyOf(gone)!!); store = store - gone
        sync(*days)
        assertEquals(listOf("Планёрка 2027-01-04T15:00"), open)
    }

    @Test fun doneAndDeletedDoNotComeBack() {
        val e = event(1, "Врач", "2027-01-05T10:00")
        sync(e)
        val done = store.map { ReminderEngine.complete(it, now, zone).reminder }
        store = done
        sync(e)
        assertTrue(open.isEmpty())
        store = emptyList(); skipped = setOf("cal:1")
        sync(e)
        assertTrue(store.isEmpty())
        // Перенесли выполненное — это уже новая встреча.
        store = done; skipped = emptySet()
        sync(event(1, "Врач", "2027-01-20T10:00"))
        assertEquals(listOf("Врач 2027-01-20T10:00"), open)
    }

    @Test fun ownExportIsNotDuplicated() {
        val mine = Reminder(1, "Оплатить интернет", startDate = LocalDateTime.parse("2027-01-05T09:00").date, time = LocalDateTime.parse("2027-01-05T09:00").time, createdAt = now)
        store = listOf(ReminderEngine.schedule(mine, null, now, zone))
        sync(event(3, "оплатить интернет", "2027-01-05T09:00"))
        assertEquals(1, store.size)
        assertNull(EventOrigin.keyOf(store.single()))
    }
}
