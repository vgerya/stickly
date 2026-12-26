package com.stickly.core.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.db.SqlDriver
import com.stickly.core.model.Completion
import com.stickly.core.model.DeletedReminder
import com.stickly.core.model.Reminder
import com.stickly.core.model.ReminderColor
import com.stickly.db.SticklyDb
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

internal const val DATABASE_NAME = "stickly.db"

/** Хранилище поверх готового драйвера. Приложению нужна фабрика его платформы: она ещё и бережёт файл базы. */
fun createReminderRepository(
    driver: SqlDriver,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
): ReminderRepository = createReminderRepository(driver, dispatcher, StorageGuard.None)

internal fun createReminderRepository(
    driver: SqlDriver, dispatcher: CoroutineDispatcher, guard: StorageGuard,
): ReminderRepository = SqlReminderRepository(SticklyDb(driver), dispatcher, guard)

internal class SqlReminderRepository(
    db: SticklyDb,
    private val dispatcher: CoroutineDispatcher,
    private val guard: StorageGuard,
) : ReminderRepository {
    private val q = db.reminderQueries

    override fun observeAll(): Flow<List<Reminder>> = q.selectAll(::toReminder).asFlow().mapToList(dispatcher).retryAfterRecovery()

    override fun observeHistory(): Flow<List<Completion>> = q.selectHistory(::toCompletion).asFlow().mapToList(dispatcher).retryAfterRecovery()

    override suspend fun getAll(): List<Reminder> = read { q.selectAll(::toReminder).executeAsList() }

    override suspend fun get(id: Long): Reminder? =
        read { q.selectById(id, ::toReminder).executeAsOneOrNull() }

    override suspend fun save(reminder: Reminder): Long = transaction {
        when {
            reminder.id == 0L -> {
                insert(reminder, null)
                q.lastInsertId().executeAsOne()
            }
            q.exists(reminder.id).executeAsOne() -> reminder.id.also { update(reminder) }
            else -> reminder.id.also { insert(reminder, it) }
        }
    }

    override suspend fun apply(reminder: Reminder, completions: List<Completion>): List<Completion> = transaction {
        if (!q.exists(reminder.id).executeAsOne()) return@transaction emptyList()
        update(reminder)
        val saved = completions.map {
            val entry = it.copy(reminderId = reminder.id)
            insert(entry, null)
            entry.copy(id = q.lastInsertId().executeAsOne())
        }
        // id никогда не переиспользуются, поэтому id первой записи годится в номера группы.
        val group = saved.firstOrNull()?.id ?: return@transaction emptyList()
        q.assignGroup(group = group, reminder = reminder.id)
        saved.map { it.copy(groupId = group) }
    }

    override suspend fun completionGroup(groupId: Long): List<Completion> =
        read { q.selectGroup(groupId, ::toCompletion).executeAsList() }

    override suspend fun hold(marks: Map<Long, LocalDateTime>) = transaction {
        marks.forEach { (id, through) -> q.hold(through.toLocalSeconds(), id) }
    }

    override suspend fun restore(reminder: Reminder, groupId: Long): Boolean = transaction {
        val exists = q.groupExists(groupId, reminder.id).executeAsOne()
        if (exists) {
            q.deleteGroup(groupId)
            update(reminder)
        }
        exists
    }

    override suspend fun delete(id: Long): DeletedReminder? = transaction {
        q.selectById(id, ::toReminder).executeAsOneOrNull()?.let { reminder ->
            val history = q.selectHistoryOf(id, ::toCompletion).executeAsList()
            q.deleteReminder(id)
            DeletedReminder(reminder, history)
        }
    }

    override suspend fun restoreDeleted(deleted: DeletedReminder): Boolean = transaction {
        val missing = !q.exists(deleted.reminder.id).executeAsOne()
        if (missing) {
            insert(deleted.reminder, deleted.reminder.id)
            deleted.history.forEach { insert(it, it.id) }
        }
        missing
    }

    override val recovery: StateFlow<StorageRecovery?> get() = guard.recovery

    override suspend fun acknowledgeRecovery() = withContext(dispatcher) { guard.acknowledge() }

    override suspend fun needsSalvage(): Boolean = read {
        q.exists(0).executeAsOne() // повреждение обнаружится при первом обращении к файлу
        guard.needsSalvage
    }

    override suspend fun salvage(hanging: List<Reminder>) {
        transaction { hanging.filterNot { q.exists(it.id).executeAsOne() }.forEach { insert(it, it.id) } }
        withContext(dispatcher) { guard.salvaged() }
    }

    /** Чтение безопасно повторить, если за это время повреждённую базу подменили. Записи повторяет ReminderService. */
    private suspend fun <T> read(body: () -> T): T = withContext(dispatcher) {
        val before = guard.generation
        try {
            body()
        } catch (e: Exception) {
            if (guard.generation == before) throw e
            body()
        }
    }

    private fun <T> Flow<T>.retryAfterRecovery(): Flow<T> = flow {
        var seen = guard.generation
        emitAll(retryWhen { _, _ -> (guard.generation != seen).also { seen = guard.generation } })
    }

    private suspend fun <T> transaction(body: () -> T): T =
        withContext(dispatcher) { q.transactionWithResult { body() } }

    private fun insert(r: Reminder, id: Long?) {
        q.insertReminder(
            id, r.title, r.notes, r.color.name, r.startDate.toEpochDays(), r.time.toSecondOfDay().toLong(),
            r.allDay.toLong(), r.leadMinutes.toLong(), r.recurrence?.let(RecurrenceCodec::encode),
            r.next?.toLocalSeconds(), r.snoozedUntil?.toEpochMilliseconds(), r.heldThrough?.toLocalSeconds(),
            r.createdAt.toEpochMilliseconds(),
        )
    }

    private fun update(r: Reminder) {
        q.updateReminder(
            title = r.title, notes = r.notes, color = r.color.name, start_date = r.startDate.toEpochDays(),
            time_of_day = r.time.toSecondOfDay().toLong(), all_day = r.allDay.toLong(),
            lead_minutes = r.leadMinutes.toLong(), recurrence = r.recurrence?.let(RecurrenceCodec::encode),
            next_at = r.next?.toLocalSeconds(), snoozed_until = r.snoozedUntil?.toEpochMilliseconds(),
            held_through = r.heldThrough?.toLocalSeconds(), created_at = r.createdAt.toEpochMilliseconds(), id = r.id,
        )
    }

    private fun insert(c: Completion, id: Long?) {
        q.insertCompletion(
            id, c.reminderId, c.occurrence.toLocalSeconds(), c.completedAt.toEpochMilliseconds(),
            c.skipped.toLong(), c.snoozedUntil?.toEpochMilliseconds(), c.heldThrough?.toLocalSeconds(), c.groupId,
        )
    }
}

private fun Boolean.toLong() = if (this) 1L else 0L

/** Местные дата-время как число; UTC здесь лишь способ счёта, без смысла пояса. */
private fun LocalDateTime.toLocalSeconds(): Long = toInstant(TimeZone.UTC).epochSeconds

private fun localDateTime(seconds: Long): LocalDateTime = Instant.fromEpochSeconds(seconds).toLocalDateTime(TimeZone.UTC)

private fun toReminder(
    id: Long, title: String, notes: String, color: String, startDate: Long, timeOfDay: Long, allDay: Long,
    leadMinutes: Long, recurrence: String?, nextAt: Long?, snoozedUntil: Long?, heldThrough: Long?, createdAt: Long,
) = Reminder(
    id = id,
    title = title,
    notes = notes,
    color = ReminderColor.entries.firstOrNull { it.name == color } ?: ReminderColor.CORAL,
    startDate = LocalDate.fromEpochDays(startDate),
    time = LocalTime.fromSecondOfDay(timeOfDay.toInt()),
    allDay = allDay != 0L,
    leadMinutes = leadMinutes.toInt(),
    recurrence = RecurrenceCodec.decode(recurrence),
    next = nextAt?.let(::localDateTime),
    snoozedUntil = snoozedUntil?.let(Instant::fromEpochMilliseconds),
    heldThrough = heldThrough?.let(::localDateTime),
    createdAt = Instant.fromEpochMilliseconds(createdAt),
)

private fun toCompletion(
    id: Long, reminderId: Long, occurrenceAt: Long, completedAt: Long, skipped: Long, snoozedUntil: Long?,
    heldThrough: Long?, groupId: Long,
) = Completion(
    id = id,
    reminderId = reminderId,
    occurrence = localDateTime(occurrenceAt),
    completedAt = Instant.fromEpochMilliseconds(completedAt),
    skipped = skipped != 0L,
    snoozedUntil = snoozedUntil?.let(Instant::fromEpochMilliseconds),
    heldThrough = heldThrough?.let(::localDateTime),
    groupId = groupId,
)
