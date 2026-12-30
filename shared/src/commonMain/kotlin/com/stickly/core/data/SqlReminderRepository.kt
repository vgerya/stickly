package com.stickly.core.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.db.SqlDriver
import com.stickly.core.model.Completion
import com.stickly.core.calendar.EventOrigin
import com.stickly.core.model.DeletedFolder
import com.stickly.core.model.DeletedReminder
import com.stickly.core.model.Folder
import com.stickly.core.model.GeoPoint
import com.stickly.core.model.Place
import com.stickly.core.model.PlaceTrigger
import com.stickly.core.model.Reminder
import com.stickly.core.model.ReminderColor
import com.stickly.core.model.ReminderSound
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
    private val folders = db.folderQueries
    private val skipped = db.skippedEventQueries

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
            EventOrigin.keyOf(reminder)?.let(skipped::skip)
            DeletedReminder(reminder, history)
        }
    }

    override suspend fun restoreDeleted(deleted: DeletedReminder): Boolean = transaction {
        val missing = !q.exists(deleted.reminder.id).executeAsOne()
        if (missing) {
            insert(deleted.reminder, deleted.reminder.id)
            EventOrigin.keyOf(deleted.reminder)?.let(skipped::unskip)
            deleted.history.forEach { insert(it, it.id) }
        }
        missing
    }

    override suspend fun skippedEvents(): Set<String> = read { skipped.selectAll().executeAsList().toSet() }

    override suspend fun dropEvent(id: Long): Unit = transaction { q.deleteReminder(id) }

    override suspend fun forgetSkippedEvents(): Unit = transaction { skipped.forget() }

    override fun observeFolders(): Flow<List<Folder>> =
        folders.selectAll(::toFolder).asFlow().mapToList(dispatcher).retryAfterRecovery()

    override suspend fun getFolders(): List<Folder> = read { folders.selectAll(::toFolder).executeAsList() }

    override suspend fun saveFolder(folder: Folder): Long = transaction {
        when {
            folder.id == 0L -> {
                insert(folder.copy(position = folders.nextPosition().executeAsOne().toInt()), null)
                folders.lastInsertId().executeAsOne()
            }
            folders.exists(folder.id).executeAsOne() -> folder.id.also {
                folders.updateFolder(name = folder.name, color = folder.color.name, position = folder.position.toLong(),
                    sound = folder.sound?.encode(), id = it)
            }
            else -> folder.id.also { insert(folder, it) }
        }
    }

    override suspend fun deleteFolder(id: Long): DeletedFolder? = transaction {
        folders.selectById(id, ::toFolder).executeAsOneOrNull()?.let { folder ->
            val ids = q.idsInFolder(id).executeAsList()
            q.clearFolder(id) // явно, а не только через ON DELETE: так узнают и подписчики таблицы напоминаний
            folders.deleteFolder(id)
            DeletedFolder(folder, ids)
        }
    }

    override suspend fun restoreFolder(deleted: DeletedFolder): Boolean = transaction {
        val missing = !folders.exists(deleted.folder.id).executeAsOne()
        if (missing) {
            insert(deleted.folder, deleted.folder.id)
            deleted.reminderIds.forEach { q.moveBack(folder = deleted.folder.id, id = it) }
        }
        missing
    }

    override suspend fun moveToFolder(reminderIds: Collection<Long>, folderId: Long?): Boolean = transaction {
        val possible = folderId == null || folders.exists(folderId).executeAsOne()
        if (possible) reminderIds.forEach { q.move(folder = folderId, id = it) }
        possible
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
            r.createdAt.toEpochMilliseconds(), r.livingFolder(),
            r.place?.name, r.place?.address, r.place?.point?.lat, r.place?.point?.lon, r.sound?.encode(),
            r.nagMinutes.toLong(), r.photos.joinToString(",").ifEmpty { null }, r.placeTrigger?.name, r.origin,
        )
    }

    private fun update(r: Reminder) {
        q.updateReminder(
            title = r.title, notes = r.notes, color = r.color.name, start_date = r.startDate.toEpochDays(),
            time_of_day = r.time.toSecondOfDay().toLong(), all_day = r.allDay.toLong(),
            lead_minutes = r.leadMinutes.toLong(), recurrence = r.recurrence?.let(RecurrenceCodec::encode),
            next_at = r.next?.toLocalSeconds(), snoozed_until = r.snoozedUntil?.toEpochMilliseconds(),
            held_through = r.heldThrough?.toLocalSeconds(), created_at = r.createdAt.toEpochMilliseconds(),
            folder_id = r.livingFolder(),
            place_name = r.place?.name, place_address = r.place?.address,
            place_lat = r.place?.point?.lat, place_lon = r.place?.point?.lon, sound = r.sound?.encode(), nag_minutes = r.nagMinutes.toLong(),
            photos = r.photos.joinToString(",").ifEmpty { null }, place_trigger = r.placeTrigger?.name, origin = r.origin, id = r.id,
        )
    }

    /** Группу могли удалить, пока напоминание правили, ждало «Отменить» или висело в шторке. */
    private fun Reminder.livingFolder(): Long? = folderId?.takeIf { folders.exists(it).executeAsOne() }

    private fun insert(f: Folder, id: Long?) {
        folders.insertFolder(id, f.name, f.color.name, f.position.toLong(), f.sound?.encode())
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

private fun toColor(name: String) = ReminderColor.entries.firstOrNull { it.name == name } ?: ReminderColor.CORAL

private fun toFolder(id: Long, name: String, color: String, position: Long, sound: String?) =
    Folder(id, name, toColor(color), position.toInt(), ReminderSound.decode(sound))

private fun toReminder(
    id: Long, title: String, notes: String, color: String, startDate: Long, timeOfDay: Long, allDay: Long,
    leadMinutes: Long, recurrence: String?, nextAt: Long?, snoozedUntil: Long?, heldThrough: Long?, createdAt: Long,
    folderId: Long?, placeName: String?, placeAddress: String?, placeLat: Double?, placeLon: Double?, sound: String?,
    nagMinutes: Long, photos: String?, placeTrigger: String?, origin: String?,
) = Reminder(
    id = id,
    title = title,
    notes = notes,
    color = toColor(color),
    startDate = LocalDate.fromEpochDays(startDate),
    time = LocalTime.fromSecondOfDay(timeOfDay.toInt()),
    allDay = allDay != 0L,
    leadMinutes = leadMinutes.toInt(),
    recurrence = RecurrenceCodec.decode(recurrence),
    next = nextAt?.let(::localDateTime),
    snoozedUntil = snoozedUntil?.let(Instant::fromEpochMilliseconds),
    heldThrough = heldThrough?.let(::localDateTime),
    createdAt = Instant.fromEpochMilliseconds(createdAt),
    folderId = folderId,
    place = placeName?.let { name ->
        Place(name, placeAddress.orEmpty(), if (placeLat != null && placeLon != null) GeoPoint(placeLat, placeLon) else null)
    },
    sound = ReminderSound.decode(sound),
    nagMinutes = nagMinutes.toInt(),
    photos = photos?.split(',').orEmpty(),
    placeTrigger = PlaceTrigger.entries.firstOrNull { it.name == placeTrigger },
    origin = origin,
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
