package com.stickly.core.engine

import com.stickly.core.data.ReminderRepository
import com.stickly.core.data.StorageRecovery
import com.stickly.core.model.Completion
import com.stickly.core.model.DeletedFolder
import com.stickly.core.model.DeletedReminder
import com.stickly.core.model.Folder
import com.stickly.core.model.PlaceTrigger
import com.stickly.core.calendar.CalendarEvent
import com.stickly.core.calendar.CalendarPlanner
import com.stickly.core.model.Reminder
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone

/** Порт к платформе: привести шторку и будильники в соответствие с состоянием. Идемпотентен. */
fun interface ReminderPlatform {
    suspend fun sync(reminders: List<Reminder>)

    /** Группы на момент ближайшего [sync], вызывается перед ним: от группы зависит звук. */
    fun groups(folders: List<Folder>) {}

    /** Напоминания, которые сейчас видны в шторке, — последняя надежда, когда база погибла. */
    suspend fun hanging(): List<Reminder> = emptyList()

    /** Данные сохранены, но сверить с ними шторку не вышло: назначить повтор. */
    fun syncFailed(cause: Exception) {}
}

sealed interface SaveFolderResult {
    data class Saved(val id: Long) : SaveFolderResult
    /** Пустое или длиннее [Folder.MAX_NAME_LENGTH]. */
    data object InvalidName : SaveFolderResult
    /** Такое имя (без учёта регистра) уже носит другая группа. */
    data class DuplicateName(val existing: Folder) : SaveFolderResult
}

/** Единственная точка изменения данных: и UI, и кнопки уведомления ходят только сюда. */
class ReminderService(
    private val repository: ReminderRepository,
    private val platform: ReminderPlatform,
    private val clock: Clock = Clock.System,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    private val mutex = Mutex()

    val reminders: Flow<List<Reminder>> = repository.observeAll()
    val history: Flow<List<Completion>> = repository.observeHistory()

    /** В порядке position. Сводки с сортировкой экрана — [FolderOverview.summaries]. */
    val folders: Flow<List<Folder>> = repository.observeFolders()

    /** Не null — показать сообщение о пострадавшей базе; закрыли — [acknowledgeRecovery]. */
    val recovery: StateFlow<StorageRecovery?> get() = repository.recovery

    suspend fun acknowledgeRecovery() = repository.acknowledgeRecovery()

    fun now(): Instant = clock.now()
    fun timeZone(): TimeZone = zone()

    suspend fun get(id: Long): Reminder? = repository.get(id)

    /** Создать (id == 0) или изменить. next/snoozedUntil вычисляются здесь, значения из [reminder] не важны. */
    suspend fun save(reminder: Reminder): Long = mutate {
        val previous = if (reminder.id == 0L) null else repository.get(reminder.id)
        repository.save(ReminderEngine.schedule(reminder, previous, clock.now(), zone()))
    }

    /**
     * Закрывает и всё накопившееся. Возвращает запись о последнем повторении — её groupId достаточно для [undo];
     * null — нечего выполнять.
     * [occurrence] — какое повторение видел пользователь (reminder.next): если текущее уже другое,
     * ничего не делаем. Так двойное нажатие в шторке не закроет заодно следующее повторение.
     */
    suspend fun complete(id: Long, skipped: Boolean = false, occurrence: LocalDateTime? = null): Completion? = mutate {
        val current = repository.get(id)?.takeIf { it.next != null } ?: return@mutate null
        if (occurrence != null && occurrence != current.next) return@mutate null
        val t = ReminderEngine.complete(current, clock.now(), zone(), skipped)
        repository.apply(t.reminder, t.completions).lastOrNull()
    }

    /**
     * Отложить. Возвращает фактический срок — его и показывать: он может оказаться раньше [until],
     * если следующее повторение наступит раньше. null — откладывать нечего (или [occurrence] уже не текущее).
     */
    suspend fun snooze(id: Long, until: Instant, occurrence: LocalDateTime? = null): Instant? = mutate {
        val current = repository.get(id)?.takeIf { it.next != null } ?: return@mutate null
        if (occurrence != null && occurrence != current.next) return@mutate null
        ReminderEngine.snooze(current, until, clock.now(), zone()).also { repository.apply(it) }.snoozedUntil
    }

    /** Отмена «Выполнено»: возвращает всё, что закрыло то же нажатие. Повторный вызов безвреден. */
    suspend fun undo(completion: Completion) = mutate {
        val group = repository.completionGroup(completion.groupId)
        repository.get(completion.reminderId)?.takeIf { group.isNotEmpty() }?.let {
            repository.restore(ReminderEngine.restore(it, group), completion.groupId)
        }
        Unit
    }

    /** Удалить. Результат передать в [restoreDeleted] для «Отменить»; null — уже удалено. */
    suspend fun delete(id: Long): DeletedReminder? = mutate { repository.delete(id) }

    /** Отмена удаления: то же напоминание с тем же id, историей и состоянием. Повторный вызов безвреден. */
    suspend fun restoreDeleted(deleted: DeletedReminder): Boolean = mutate { repository.restoreDeleted(deleted) }

    /** Создать (id == 0) или изменить группу. Имя чистится: [Folder.cleanName]. */
    suspend fun saveFolder(folder: Folder): SaveFolderResult = mutate {
        val name = Folder.cleanName(folder.name)
        if (name.isEmpty() || name.length > Folder.MAX_NAME_LENGTH) return@mutate SaveFolderResult.InvalidName
        val twin = repository.getFolders().firstOrNull { it.id != folder.id && Folder.sameName(it.name, name) }
        if (twin != null) SaveFolderResult.DuplicateName(twin)
        else SaveFolderResult.Saved(repository.saveFolder(folder.copy(name = name)))
    }

    /** Удалить группу. Напоминания остаются и висят как висели. Результат — для [restoreFolder]; null — уже удалена. */
    suspend fun deleteFolder(id: Long): DeletedFolder? = mutate { repository.deleteFolder(id) }

    /**
     * Отмена удаления группы вместе с составом. Напоминания, которые успели переложить в другую группу, там и остаются.
     * Если имя за это время заняли, к нему добавится номер. Повторный вызов безвреден.
     */
    suspend fun restoreFolder(deleted: DeletedFolder): Boolean = mutate {
        val taken = repository.getFolders()
        val name = generateSequence(1) { it + 1 }
            .map { n -> if (n == 1) deleted.folder.name else deleted.folder.name.take(Folder.MAX_NAME_LENGTH - 4).trimEnd() + " $n" }
            .first { candidate -> taken.none { Folder.sameName(it.name, candidate) } }
        repository.restoreFolder(deleted.copy(folder = deleted.folder.copy(name = name)))
    }

    /**
     * Переложить напоминания в группу; null — «Без группы». Расписание, отсрочка и удержание не меняются.
     * false — группы уже нет, ничего не изменилось.
     */
    suspend fun moveToFolder(reminderIds: Collection<Long>, folderId: Long?): Boolean =
        mutate { repository.moveToFolder(reminderIds, folderId) }

    /** Система сообщила, что человек пришёл в место или ушёл. Событие могло опоздать: проверяем, что его ещё ждут. */
    suspend fun reachPlace(ids: Collection<Long>, trigger: PlaceTrigger) = mutate {
        val marks = ids.mapNotNull { repository.get(it) }.filter { it.placeTrigger == trigger }
            .mapNotNull { r -> ReminderEngine.reachPlace(r, clock.now(), zone()).takeIf { it != r }?.let { r.id to it.heldThrough!! } }
        if (marks.isNotEmpty()) repository.hold(marks.toMap())
    }

    /** Привести напоминания в соответствие с календарём телефона. [events] — всё, что в нём есть в окне сверки. */
    suspend fun syncCalendar(events: List<CalendarEvent>) = mutate {
        val plan = CalendarPlanner.plan(events, repository.getAll(), repository.skippedEvents(), clock.now(), zone())
        plan.save.forEach { r ->
            val previous = if (r.id == 0L) null else repository.get(r.id)
            repository.save(ReminderEngine.schedule(r, previous, clock.now(), zone()))
        }
        plan.drop.forEach { repository.dropEvent(it) }
    }

    /** Календарь отключили или выбрали заново: удалённое раньше можно предлагать снова. */
    suspend fun forgetSkippedEvents() = repository.forgetSkippedEvents()

    /** Вызывать при старте, перезагрузке, будильнике, смене времени/пояса, смахивании уведомления. */
    suspend fun resync() = mutate { }

    /** Начатое изменение доводится до шторки, даже если экран, который его вызвал, уже закрыт. */
    private suspend fun <T> mutate(block: suspend () -> T): T = mutex.withLock {
        withContext(NonCancellable) {
            salvageIfNeeded()
            val result = try {
                block()
            } catch (e: Exception) {
                // База погибла прямо во время записи и уже заменена: возвращаем висевшее и повторяем.
                if (!salvageIfNeeded()) throw e
                block()
            }
            // Данные уже сохранены: сбой шторки не должен выглядеть как ошибка сохранения.
            try { reconcile() } catch (e: Exception) { platform.syncFailed(e) }
            result
        }
    }

    private suspend fun salvageIfNeeded(): Boolean {
        if (!repository.needsSalvage()) return false
        repository.salvage(platform.hanging())
        return true
    }

    /**
     * Единственное место, где пишется heldThrough: сначала запоминаем закрепившееся, потом показываем.
     * Пишем только изменившееся, и сама запись новых сверок не вызывает, поэтому цикла нет.
     */
    private suspend fun reconcile() {
        val now = clock.now()
        val zone = zone()
        var stored = repository.getAll()
        // Порчу могло заметить только это чтение: сначала возвращаем висящее в базу и лишь потом трогаем шторку.
        if (salvageIfNeeded()) stored = repository.getAll()
        // Ошибка расчёта одного напоминания не должна оставить без шторки остальные.
        val held = stored.map { runCatching { ReminderEngine.hold(it, now, zone) }.getOrDefault(it) }
        val marks = held.zip(stored).filter { (new, old) -> new != old }.associate { (new, _) -> new.id to new.heldThrough!! }
        if (marks.isNotEmpty()) repository.hold(marks)
        // Без групп изменится только звук: их сбой не повод не показывать напоминания.
        runCatching { repository.getFolders() }.onSuccess(platform::groups)
        platform.sync(held)
    }
}
