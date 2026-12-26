package com.stickly.core.engine

import com.stickly.core.data.ReminderRepository
import com.stickly.core.model.Completion
import com.stickly.core.model.DeletedReminder
import com.stickly.core.model.Reminder
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone

/** Порт к платформе: привести шторку и будильники в соответствие с состоянием. Идемпотентен. */
fun interface ReminderPlatform {
    suspend fun sync(reminders: List<Reminder>)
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

    fun now(): Instant = clock.now()
    fun timeZone(): TimeZone = zone()

    suspend fun get(id: Long): Reminder? = repository.get(id)

    /** Создать (id == 0) или изменить. next/snoozedUntil вычисляются здесь, значения из [reminder] не важны. */
    suspend fun save(reminder: Reminder): Long = mutate {
        val previous = if (reminder.id == 0L) null else repository.get(reminder.id)
        repository.save(ReminderEngine.schedule(reminder, previous, clock.now(), zone()))
    }

    /**
     * Возвращает запись истории (с id) для «Отменить», null — нечего выполнять.
     * [occurrence] — какое повторение видел пользователь (reminder.next): если текущее уже другое,
     * ничего не делаем. Так двойное нажатие в шторке не закроет заодно следующее повторение.
     */
    suspend fun complete(id: Long, skipped: Boolean = false, occurrence: LocalDateTime? = null): Completion? = mutate {
        val current = repository.get(id)?.takeIf { it.next != null } ?: return@mutate null
        if (occurrence != null && occurrence != current.next) return@mutate null
        val t = ReminderEngine.complete(current, clock.now(), zone(), skipped)
        val historyId = repository.apply(t.reminder, t.completion)
        if (historyId == null) null else t.completion?.copy(id = historyId)
    }

    suspend fun snooze(id: Long, until: Instant) = mutate {
        repository.get(id)?.takeIf { it.next != null }?.let { repository.apply(ReminderEngine.snooze(it, until), null) }
        Unit
    }

    /** Отмена «Выполнено». Повторный вызов с той же записью безвреден. */
    suspend fun undo(completion: Completion) = mutate {
        repository.get(completion.reminderId)?.let {
            repository.restore(ReminderEngine.restore(it, completion), completion.id)
        }
        Unit
    }

    /** Удалить. Результат передать в [restoreDeleted] для «Отменить»; null — уже удалено. */
    suspend fun delete(id: Long): DeletedReminder? = mutate { repository.delete(id) }

    /** Отмена удаления: то же напоминание с тем же id, историей и состоянием. Повторный вызов безвреден. */
    suspend fun restoreDeleted(deleted: DeletedReminder): Boolean = mutate { repository.restoreDeleted(deleted) }

    /** Вызывать при старте, перезагрузке, будильнике, смене времени/пояса, смахивании уведомления. */
    suspend fun resync() = mutate { }

    /** Начатое изменение доводится до шторки, даже если экран, который его вызвал, уже закрыт. */
    private suspend fun <T> mutate(block: suspend () -> T): T = mutex.withLock {
        withContext(NonCancellable) { block().also { platform.sync(repository.getAll()) } }
    }
}
