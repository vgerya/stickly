package com.stickly.app.platform

import com.stickly.app.AppGraph
import com.stickly.app.SticklyApplication
import com.stickly.core.data.ReminderRepository
import com.stickly.core.engine.ReminderService
import com.stickly.core.model.Completion
import com.stickly.core.model.DeletedReminder
import com.stickly.core.model.Reminder
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

val UTC = TimeZone.UTC
val NOON = LocalDateTime(2026, 3, 10, 12, 0)

fun reminder(id: Long, at: LocalDateTime = NOON, title: String = "Напоминание $id", notes: String = "") = Reminder(
    id = id, title = title, notes = notes, startDate = at.date, time = at.time, next = at,
    createdAt = Instant.fromEpochMilliseconds(0),
)

fun pinned(r: Reminder, due: Int = 1, occurrence: LocalDateTime = r.next!!): PinnedItem {
    val at = occurrence.toInstant(UTC)
    return PinnedItem(r, occurrence, at, maxOf(at, r.snoozedUntil ?: at), due)
}

class FakeClock(var now: Instant = NOON.toInstant(UTC)) : Clock {
    override fun now() = now
}

class MemoryRepository : ReminderRepository {
    val items = MutableStateFlow<Map<Long, Reminder>>(emptyMap())
    var failing = false
    override fun observeAll(): Flow<List<Reminder>> = MutableStateFlow(items.value.values.toList())
    override fun observeHistory(): Flow<List<Completion>> = MutableStateFlow(emptyList())
    override suspend fun getAll(): List<Reminder> {
        if (failing) throw IllegalStateException("база недоступна")
        return items.value.values.toList()
    }
    override suspend fun get(id: Long) = items.value[id]
    override suspend fun save(reminder: Reminder): Long { put(reminder); return reminder.id }
    override suspend fun apply(reminder: Reminder, completion: Completion?): Long? { put(reminder); return null }
    override suspend fun restore(reminder: Reminder, completionId: Long): Boolean { put(reminder); return true }
    override suspend fun delete(id: Long): DeletedReminder? { items.value -= id; return null }
    override suspend fun restoreDeleted(deleted: DeletedReminder) = false
    fun put(r: Reminder) { items.value += r.id to r }
}

/** Приложение с базой в памяти и простой моделью «наступило — висит» вместо движка. */
class TestApp : SticklyApplication() {
    override val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    val repository = MemoryRepository()
    val clock = FakeClock()

    /** Ежедневные: сколько накопилось, считаем по целым суткам. */
    val daily = mutableSetOf<Long>()

    val snapshots = SnapshotSource { reminders, now, zone, held ->
        val (due, later) = reminders.filter { it.next != null }
            .partition { it.id in held || (it.snoozedUntil ?: it.next!!.toInstant(zone)) <= now }
        val wakes = later.map { it.snoozedUntil ?: it.next!!.toInstant(zone) }.toMutableList()
        val items = due.map { r ->
            if (r.id !in daily) return@map pinned(r)
            val missed = (now - r.next!!.toInstant(zone)).inWholeDays.coerceAtLeast(0)
            wakes += r.next!!.toInstant(zone) + (missed + 1).days
            pinned(r, missed.toInt() + 1, LocalDateTime(plusDays(r.next!!.date, missed), r.time))
        }
        ShadeSnapshot(items, wakes.minOrNull())
    }

    override fun createGraph(): AppGraph {
        val platform = AndroidReminderPlatform(this, snapshots, clock, { UTC }, Dispatchers.Unconfined)
        val service = ReminderService(repository, platform, clock) { UTC }
        val commands = object : ReminderCommands {
            override fun now() = clock.now
            override suspend fun get(id: Long) = repository.get(id)
            override suspend fun complete(id: Long, occurrence: LocalDateTime?) {
                repository.put(repository.get(id)!!.copy(next = null, snoozedUntil = null)); resync()
            }
            override suspend fun snooze(id: Long, until: Instant) {
                repository.put(repository.get(id)!!.copy(snoozedUntil = until)); resync()
            }
            override suspend fun resync() = service.resync()
        }
        return AppGraph(service, platform, commands)
    }

    private fun plusDays(date: kotlinx.datetime.LocalDate, days: Long) =
        kotlinx.datetime.LocalDate.fromEpochDays(date.toEpochDays() + days)
}
