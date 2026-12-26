package com.stickly.core

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.stickly.core.data.createReminderRepository
import com.stickly.core.engine.ReminderPlatform
import com.stickly.core.engine.ReminderService
import com.stickly.core.engine.SaveFolderResult
import com.stickly.core.model.Completion
import com.stickly.core.model.Folder
import com.stickly.core.model.Frequency
import com.stickly.core.model.Recurrence
import com.stickly.core.model.Reminder
import com.stickly.core.model.ReminderColor
import com.stickly.db.SticklyDb
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone

private fun memoryDriver(): SqlDriver =
    JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties().apply { put("foreign_keys", "true") })
        .also { SticklyDb.Schema.create(it) }

private val sample = Reminder(
    title = "Полить цветы", notes = "много\nстрок; 'кавычки'", color = ReminderColor.VIOLET,
    startDate = LocalDate(2026, 1, 5), time = LocalTime(9, 0), allDay = true, leadMinutes = 15,
    recurrence = Recurrence.Rule(Frequency.DAILY), next = LocalDateTime(2026, 1, 5, 9, 0),
    snoozedUntil = Instant.parse("2026-01-05T12:00:00.123Z"), heldThrough = LocalDateTime(2026, 1, 6, 9, 0), createdAt = Instant.parse("2026-01-01T00:00:00Z"),
)

class SqlReminderRepositoryTest {
    private val driver = memoryDriver()
    private val repo = createReminderRepository(driver, Dispatchers.Unconfined)
    private fun completion(id: Long) = Completion(0, id, sample.next!!, Instant.parse("2026-01-05T10:00:00Z"), true, sample.snoozedUntil, sample.heldThrough)

    @AfterTest fun close() = driver.close()

    @Test fun roundTripAndUpdate() = runTest {
        val id = repo.save(sample)
        assertEquals(sample.copy(id = id), repo.get(id))
        val old = sample.copy(id = id, startDate = LocalDate(1950, 2, 28), next = null, snoozedUntil = null, recurrence = null)
        assertEquals(id, repo.save(old))
        assertEquals(listOf(old), repo.getAll())
        assertEquals(listOf(old), repo.observeAll().first())
        assertNull(repo.get(99))
    }

    @Test fun applyAndRestore() = runTest {
        val r = sample.copy(id = repo.save(sample))
        val done = r.copy(next = null, snoozedUntil = null)
        val other = repo.apply(done, listOf(completion(r.id))).single()
        val saved = repo.apply(done, listOf(completion(r.id), completion(r.id).copy(occurrence = LocalDateTime(2026, 1, 6, 9, 0))))
        val historyId = saved.first().groupId
        assertEquals(listOf(historyId, historyId), saved.map { it.groupId })
        assertEquals(saved, repo.completionGroup(historyId))
        assertEquals(done, repo.get(r.id))
        assertEquals(saved.reversed() + other, repo.observeHistory().first())

        assertTrue(repo.restore(r, historyId))
        assertEquals(listOf(other), repo.observeHistory().first())
        assertFalse(repo.restore(r.copy(title = "испорчено"), historyId))
        assertEquals(r, repo.get(r.id))
    }

    @Test fun applyDoesNotResurrectDeleted() = runTest {
        val r = sample.copy(id = repo.save(sample))
        repo.delete(r.id)
        assertEquals(emptyList(), repo.apply(r, listOf(completion(r.id))))
        assertEquals(emptyList(), repo.getAll())
    }

    @Test fun deleteCascadesAndRestores() = runTest {
        val r = sample.copy(id = repo.save(sample))
        repo.apply(r, List(2) { completion(r.id) })
        val history = repo.observeHistory().first()
        val deleted = assertNotNull(repo.delete(r.id))
        assertEquals(emptyList(), repo.observeHistory().first())
        assertNull(repo.delete(r.id))
        val other = repo.save(sample)
        assertTrue(other > r.id) // id удалённого не переиспользуется

        assertTrue(repo.restoreDeleted(deleted))
        assertFalse(repo.restoreDeleted(deleted))
        assertEquals(r, repo.get(r.id))
        assertEquals(history, repo.observeHistory().first())
    }

    @Test fun failedTransactionRollsBack() = runTest {
        val r = sample.copy(id = repo.save(sample))
        val historyId = repo.apply(r, listOf(completion(r.id))).single().id
        val deleted = repo.delete(r.id)!!
        val broken = deleted.copy(history = deleted.history + Completion(historyId, r.id, sample.next!!, sample.createdAt)) // дубль id
        assertTrue(runCatching { repo.restoreDeleted(broken) }.isFailure)
        assertNull(repo.get(r.id))
        assertTrue(repo.restoreDeleted(deleted))
    }

    @Test fun toleratesUnknownColorAndRecurrence() = runTest {
        val id = repo.save(sample)
        driver.execute(null, "UPDATE reminder SET color = 'NEON', recurrence = '???'", 0)
        assertEquals(sample.copy(id = id, color = ReminderColor.CORAL, recurrence = null), repo.get(id))
    }

    @Test fun indexesAreUsed() {
        val plan = driver.executeQuery(null, "EXPLAIN QUERY PLAN SELECT * FROM completion WHERE reminder_id = 1", { c ->
            c.next(); QueryResult.Value(c.getString(3))
        }, 0).value
        assertTrue(plan!!.contains("completion_reminder"), plan)
    }
}

class ReminderServiceTest {
    private class FakeClock(var time: Instant) : Clock { override fun now() = time }
    private val driver = memoryDriver()
    private val clock = FakeClock(Instant.parse("2026-01-05T08:00:00Z"))
    private val synced = mutableListOf<List<Reminder>>()
    private var platform = ReminderPlatform { synced += it }
    private val service = ReminderService(
        createReminderRepository(driver, Dispatchers.Unconfined), { platform.sync(it) }, clock, { TimeZone.UTC },
    )
    private val input = sample.copy(next = null, snoozedUntil = null, heldThrough = null, leadMinutes = 0)

    @AfterTest fun close() = driver.close()

    @Test fun lifecycle() = runTest {
        val id = service.save(input)
        assertEquals(LocalDateTime(2026, 1, 5, 9, 0), service.get(id)!!.next)
        clock.time += 2.days + 2.hours
        service.resync() // будильник: повторения закрепились
        val before = service.get(id)!!
        val completion = assertNotNull(service.complete(id))
        assertEquals(LocalDateTime(2026, 1, 8, 9, 0), service.get(id)!!.next)
        // по записи на каждый день, выполнен только последний
        assertEquals(listOf(7 to false, 6 to true, 5 to true), service.history.first().map { it.occurrence.day to it.skipped })
        service.undo(completion)
        assertEquals(before, service.get(id))
        service.undo(completion)
        assertEquals(before, service.get(id))
        assertEquals(emptyList(), service.history.first())
        assertEquals(listOf(before), synced.last())
    }

    @Test fun lateDoubleUndoDoesNotRollBackNewProgress() = runTest {
        val id = service.save(input)
        clock.time += 2.hours
        val first = service.complete(id)!!
        service.undo(first)
        service.complete(id)
        val state = service.get(id)
        service.undo(first)
        assertEquals(state, service.get(id))
        assertEquals(1, service.history.first().size)
    }

    @Test fun doubleTapCompletesOnce() = runTest {
        val id = service.save(input)
        clock.time += 2.hours
        val seen = service.get(id)!!.next
        assertNotNull(service.complete(id, occurrence = seen))
        assertNull(service.complete(id, occurrence = seen))
        assertEquals(LocalDateTime(2026, 1, 6, 9, 0), service.get(id)!!.next)
        assertEquals(1, service.history.first().size)
    }

    @Test fun staleEditorDoesNotRevertCompletion() = runTest {
        val id = service.save(input)
        val editor = service.get(id)!!
        clock.time += 2.hours
        service.complete(id)
        service.save(editor.copy(title = "Новое"))
        assertEquals("Новое", service.get(id)!!.title)
        assertEquals(LocalDateTime(2026, 1, 6, 9, 0), service.get(id)!!.next)
    }

    @Test fun snoozeSurvivesTitleEdit() = runTest {
        val id = service.save(input)
        val until = clock.time + 5.hours
        service.snooze(id, until)
        service.save(service.get(id)!!.copy(title = "x"))
        assertEquals(until, service.get(id)!!.snoozedUntil)
    }

    @Test fun snoozeReportsRealMomentAndIgnoresStaleOccurrence() = runTest {
        val id = service.save(input)
        clock.time += 2.hours
        val next = service.get(id)!!.next
        assertEquals(Instant.parse("2026-01-06T09:00:00Z"), service.snooze(id, clock.time + 5.days, next))
        assertNull(service.snooze(id, clock.time + 5.days, LocalDateTime(2026, 1, 1, 9, 0)))
        assertNull(service.snooze(99, clock.time))
    }

    @Test fun holdIsPersistedOnceAndSurvivesClockChange() = runTest {
        val id = service.save(input)
        assertNull(service.get(id)!!.heldThrough)
        clock.time += 1.days + 2.hours
        var emissions = 0
        val watcher = backgroundScope.launch(Dispatchers.Unconfined) { service.reminders.collect { emissions++ } }
        repeat(3) { service.resync() }
        assertEquals(LocalDateTime(2026, 1, 6, 9, 0), service.get(id)!!.heldThrough)
        assertEquals(2, emissions) // начальное состояние и одна запись удержания
        watcher.cancel()
        clock.time -= 1.days + 2.hours
        service.resync()
        assertEquals(service.get(id), synced.last().single())
        service.complete(id)
        assertEquals(LocalDateTime(2026, 1, 7, 9, 0), service.get(id)!!.next)
        assertNull(service.get(id)!!.heldThrough)
    }

    @Test fun deleteAndRestore() = runTest {
        val id = service.save(input)
        clock.time += 2.hours
        val completion = service.complete(id)!!
        val before = service.get(id)
        val deleted = assertNotNull(service.delete(id))
        assertEquals(emptyList(), synced.last())
        assertNull(service.delete(id))
        assertNull(service.complete(id))
        service.snooze(id, clock.time)
        service.undo(completion)
        assertNull(service.get(id))
        assertTrue(service.restoreDeleted(deleted))
        assertFalse(service.restoreDeleted(deleted))
        assertEquals(before, service.get(id))
        assertEquals(listOf(completion), service.history.first())
        assertEquals(listOf(before), synced.last())
    }

    @Test fun missingIdsAreHarmless() = runTest {
        assertNull(service.complete(7)); service.snooze(7, clock.time); assertNull(service.delete(7)); service.resync()
        assertEquals(emptyList(), service.reminders.first())
        assertEquals(4, synced.size)
    }

    @Test fun concurrentCompletesAreSerialized() = runTest {
        val id = service.save(input)
        clock.time += 2.hours
        val results = List(20) { async(Dispatchers.Default) { service.complete(id, occurrence = LocalDateTime(2026, 1, 5, 9, 0)) } }.awaitAll()
        assertEquals(1, results.count { it != null })
        assertEquals(1, service.history.first().size)
    }

    @Test fun cancelledCallerStillSyncsPlatform() = runTest {
        val entered = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        var finished = false
        platform = ReminderPlatform { entered.complete(Unit); release.await(); finished = true }
        val job = launch { service.save(input) }
        entered.await(); job.cancel(); release.complete(Unit); job.join()
        assertTrue(finished)
    }

    // --- группы

    private suspend fun folder(name: String) = (service.saveFolder(Folder(name = name)) as SaveFolderResult.Saved).id

    @Test fun folderNamesAreCleanedAndUnique() = runTest {
        val home = folder("  Мой  дом ")
        assertEquals(Folder(home, "Мой дом", position = 0), service.folders.first().single())
        assertEquals(SaveFolderResult.DuplicateName(Folder(home, "Мой дом")), service.saveFolder(Folder(name = "мой ДОМ")))
        assertEquals(SaveFolderResult.InvalidName, service.saveFolder(Folder(name = " \n ")))
        assertEquals(SaveFolderResult.InvalidName, service.saveFolder(Folder(name = "а".repeat(41))))
        // себя переименовать в другой регистр можно
        assertEquals(SaveFolderResult.Saved(home), service.saveFolder(Folder(home, "МОЙ ДОМ", ReminderColor.SKY)))
        folder("а".repeat(40))
        assertEquals(listOf("МОЙ ДОМ" to 0, "а".repeat(40) to 1), service.folders.first().map { it.name to it.position })
    }

    @Test fun movingChangesOnlyFolder() = runTest {
        val home = folder("Дом")
        val hanging = service.save(input)
        val snoozed = service.save(input)
        clock.time += 2.days
        service.snooze(snoozed, clock.time + 3.hours)
        val before = service.reminders.first()
        assertNotNull(before.first { it.id == hanging }.heldThrough)
        val syncs = synced.size
        assertTrue(service.moveToFolder(listOf(hanging, snoozed, 999), home))
        assertEquals(before.map { it.copy(folderId = home) }, service.reminders.first())
        assertEquals(syncs + 1, synced.size)
        assertFalse(service.moveToFolder(listOf(hanging), 77))
        assertEquals(before.map { it.copy(folderId = home) }, service.reminders.first())
        assertTrue(service.moveToFolder(listOf(hanging, snoozed), null))
        assertEquals(before, service.reminders.first())
    }

    @Test fun deletedFolderReturnsWithItsReminders() = runTest {
        val home = folder("Дом"); val work = folder("Работа")
        val ids = List(4) { service.save(input.copy(folderId = home)) }
        val before = service.reminders.first()
        val deleted = assertNotNull(service.deleteFolder(home))
        assertEquals(ids, deleted.reminderIds)
        assertNull(service.deleteFolder(home))
        assertEquals(before.map { it.copy(folderId = null) }, service.reminders.first())
        // пока не отменили: одно переложили, другое удалили, имя заняли
        service.moveToFolder(listOf(ids[1]), work)
        service.delete(ids[2])
        folder("дом")
        assertTrue(service.restoreFolder(deleted))
        assertFalse(service.restoreFolder(deleted))
        assertEquals(listOf<Long?>(home, work, home), service.reminders.first().sortedBy { it.id }.map { it.folderId })
        assertEquals("Дом 2", service.folders.first().first { it.id == home }.name)
    }

    @Test fun missingFolderNeverBlocksReminder() = runTest {
        assertNull(service.get(service.save(input.copy(folderId = 55)))!!.folderId)
        val home = folder("Дом")
        val id = service.save(input.copy(folderId = home))
        val editor = service.get(id)!!
        val deleted = assertNotNull(service.delete(id))
        service.deleteFolder(home)
        assertTrue(service.restoreDeleted(deleted))
        assertEquals(deleted.reminder.copy(folderId = null), service.get(id))
        service.save(editor.copy(title = "из старого редактора"))
        assertNull(service.get(id)!!.folderId)
    }

    @Test fun folderSubscribersSeeDeletion() = runTest {
        val home = folder("Дом")
        service.save(input.copy(folderId = home))
        val seen = mutableListOf<Long?>()
        val watcher = backgroundScope.launch(Dispatchers.Unconfined) { service.reminders.collect { seen += it.single().folderId } }
        service.deleteFolder(home)
        assertEquals(listOf(home, null), seen)
        watcher.cancel()
    }

    @Test fun deletingFolderRowDirectlyOnlyClearsLink() = runTest {
        val home = folder("Дом")
        val id = service.save(input.copy(folderId = home))
        driver.execute(null, "DELETE FROM folder", 0)
        assertNull(service.get(id)!!.folderId)
    }
}
