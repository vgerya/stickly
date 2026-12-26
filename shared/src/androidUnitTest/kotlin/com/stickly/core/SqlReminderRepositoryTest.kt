package com.stickly.core

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.stickly.core.data.createReminderRepository
import com.stickly.core.engine.ReminderPlatform
import com.stickly.core.engine.ReminderService
import com.stickly.core.model.Completion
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
    snoozedUntil = Instant.parse("2026-01-05T12:00:00.123Z"), createdAt = Instant.parse("2026-01-01T00:00:00Z"),
)

class SqlReminderRepositoryTest {
    private val driver = memoryDriver()
    private val repo = createReminderRepository(driver, Dispatchers.Unconfined)
    private fun completion(id: Long) = Completion(0, id, sample.next!!, Instant.parse("2026-01-05T10:00:00Z"), true, sample.snoozedUntil)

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
        val historyId = assertNotNull(repo.apply(done, completion(r.id)))
        assertEquals(done, repo.get(r.id))
        assertEquals(listOf(completion(r.id).copy(id = historyId)), repo.observeHistory().first())

        assertTrue(repo.restore(r, historyId))
        assertEquals(emptyList(), repo.observeHistory().first())
        assertFalse(repo.restore(r.copy(title = "испорчено"), historyId))
        assertEquals(r, repo.get(r.id))
    }

    @Test fun applyDoesNotResurrectDeleted() = runTest {
        val r = sample.copy(id = repo.save(sample))
        repo.delete(r.id)
        assertNull(repo.apply(r, completion(r.id)))
        assertEquals(emptyList(), repo.getAll())
    }

    @Test fun deleteCascadesAndRestores() = runTest {
        val r = sample.copy(id = repo.save(sample))
        repo.apply(r, completion(r.id)); repo.apply(r, completion(r.id))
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
        val historyId = repo.apply(r, completion(r.id))!!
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
    private val input = sample.copy(next = null, snoozedUntil = null, leadMinutes = 0)

    @AfterTest fun close() = driver.close()

    @Test fun lifecycle() = runTest {
        val id = service.save(input)
        assertEquals(LocalDateTime(2026, 1, 5, 9, 0), service.get(id)!!.next)
        clock.time += 2.days + 2.hours
        val before = service.get(id)!!
        val completion = assertNotNull(service.complete(id))
        assertEquals(LocalDateTime(2026, 1, 8, 9, 0), service.get(id)!!.next)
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
}
