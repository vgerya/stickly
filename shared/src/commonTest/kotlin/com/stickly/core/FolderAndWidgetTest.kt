package com.stickly.core

import com.stickly.core.engine.FolderOverview
import com.stickly.core.model.Folder
import com.stickly.core.model.Reminder
import com.stickly.core.widget.widgetContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class FolderAndWidgetTest {
    private val zone = TimeZone.of("Europe/Berlin")
    private fun at(s: String): Instant = LocalDateTime.parse(s).toInstant(zone)
    private val now = at("2026-03-28T12:00") // ночью часы переводят вперёд
    private fun r(id: Long, next: String?, folder: Long? = null, lead: Int = 0, snoozed: String? = null): Reminder {
        val event = LocalDateTime.parse(next ?: "2026-03-01T09:00")
        return Reminder(
            id = id, title = "r$id", startDate = event.date, time = event.time, leadMinutes = lead,
            next = event.takeIf { next != null }, snoozedUntil = snoozed?.let(::at), createdAt = now, folderId = folder,
        )
    }

    @Test fun summariesAreCountedAndSorted() {
        val folders = listOf(
            Folder(1, "яблоки"), Folder(2, "Арбузы"), Folder(3, "Скоро"), Folder(4, "Позже"), Folder(5, "Висит"),
        )
        val reminders = listOf(
            r(1, "2026-03-28T18:00", 3), r(2, "2026-03-28T17:00", 3, lead = 0, snoozed = "2026-03-28T20:00"), r(3, null, 3),
            r(4, "2026-03-29T10:00", 4, lead = 60),
            r(5, "2026-03-28T10:00", 5), r(6, "2026-05-01T10:00", 5), r(7, "2026-03-27T10:00", 5),
            r(8, null), r(9, "2026-03-28T10:00", 99), // группы 99 уже нет
        )
        val s = FolderOverview.summaries(folders, reminders, now, zone)
        assertEquals(listOf("Висит", "Скоро", "Позже", "Арбузы", "яблоки", null), s.map { it.folder?.name })
        assertEquals(listOf(2, 0, 0, 0, 0, 1), s.map { it.pinned })
        assertEquals(listOf(3, 2, 1, 0, 0, 1), s.map { it.active })
        assertEquals(listOf(0, 1, 0, 0, 0, 1), s.map { it.done })
        assertEquals(listOf<Long?>(6, 1, 4, null, null, null), s.map { it.next?.id })
        assertEquals(at("2026-03-29T10:00"), s[2].nextAt) // само событие, а не закрепление за час
        assertNull(s[3].nextAt)
    }

    @Test fun nextIncludesRepeatOfPinned() {
        val daily = com.stickly.core.model.Recurrence.Rule(com.stickly.core.model.Frequency.DAILY)
        val vitamins = r(1, "2026-03-28T09:00", 1).copy(recurrence = daily)
        val alone = FolderOverview.summaries(listOf(Folder(1, "Здоровье")), listOf(vitamins), now, zone).single()
        assertEquals(1, alone.pinned)
        assertEquals(at("2026-03-29T09:00"), alone.nextAt)
        val both = FolderOverview.summaries(
            listOf(Folder(1, "Здоровье")), listOf(vitamins, r(2, "2026-03-30T10:00", 1)), now, zone,
        ).single()
        assertEquals(1L, both.next?.id)
        val single = FolderOverview.summaries(listOf(Folder(1, "А")), listOf(r(3, "2026-03-28T09:00", 1)), now, zone).single()
        assertNull(single.next)
    }

    @Test fun looseGroupOnlyWhenNotEmpty() {
        assertEquals(emptyList(), FolderOverview.summaries(emptyList(), emptyList(), now, zone))
        assertEquals(1, FolderOverview.summaries(listOf(Folder(1, "А")), listOf(r(1, null, 1)), now, zone).size)
    }

    @Test fun folderNames() {
        assertEquals("Мой дом", Folder.cleanName("  Мой \n  дом\t"))
        assertTrue(Folder.sameName("ДОМ ", "дом"))
        assertFalse(Folder.sameName("Дом", "Дома"))
    }

    private val sample = listOf(
        r(1, "2026-03-28T10:00", 1), r(2, "2026-03-28T11:00"), r(3, "2026-03-27T10:00", 1), r(4, null, 1),
        r(5, "2026-03-29T10:00", 1, lead = 60), r(6, "2026-03-28T09:00", snoozed = "2026-03-28T19:00"), r(7, "2026-03-28T18:00"),
    )
    private val home = Folder(1, "Дом")

    @Test fun widgetShowsPinnedThenUpcoming() {
        val c = widgetContent(sample, listOf(home), null, now, zone)
        assertNull(c.folder)
        assertEquals(listOf(2L, 1, 3), c.pinned.map { it.reminder.id })
        assertEquals(3, c.pinnedTotal)
        assertEquals(listOf(7L, 6, 5), c.upcoming.map { it.reminder.id })
        // показываем срок отсрочки и само событие, а не момент закрепления
        assertEquals(listOf(at("2026-03-28T18:00"), at("2026-03-28T19:00"), at("2026-03-29T10:00")), c.upcoming.map { it.at })
        assertEquals(LocalDateTime.parse("2026-03-28T09:00"), c.upcoming[1].occurrence)
    }

    @Test fun widgetFiltersByFolderAndForgetsDeletedOne() {
        val c = widgetContent(sample, listOf(home), 1, now, zone)
        assertEquals(home, c.folder)
        assertEquals(listOf(1L, 3), c.pinned.map { it.reminder.id })
        assertEquals(listOf(5L), c.upcoming.map { it.reminder.id })
        assertEquals(widgetContent(sample, listOf(home), null, now, zone), widgetContent(sample, listOf(home), 77, now, zone))
    }

    @Test fun widgetLimit() {
        fun rows(limit: Int) = widgetContent(sample, emptyList(), null, now, zone, limit).let { it.pinned.size to it.upcoming.size }
        assertEquals(3 to 1, rows(4))
        assertEquals(2 to 0, rows(2))
        assertEquals(0 to 0, rows(0))
        assertEquals(3, widgetContent(sample, emptyList(), null, now, zone, 1).pinnedTotal)
    }

    @Test fun widgetUpdatesAtLocalMidnight() {
        assertEquals(at("2026-03-29T00:00"), widgetContent(emptyList(), emptyList(), null, now, zone).updateAt)
        val sunday = at("2026-03-29T00:00") // сутки в 23 часа
        assertEquals(sunday + 23.hours, widgetContent(emptyList(), emptyList(), null, sunday, zone).updateAt)
    }
}
