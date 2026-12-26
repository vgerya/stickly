package com.stickly.core.engine

import com.stickly.core.data.ReminderRepository
import com.stickly.core.model.Completion
import com.stickly.core.model.Reminder
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    suspend fun save(reminder: Reminder): Long = mutate { repository.save(ReminderEngine.schedule(reminder)) }

    /** Возвращает запись истории (с id) для «Отменить», null — нечего выполнять. */
    suspend fun complete(id: Long, skipped: Boolean = false): Completion? = mutate {
        val current = repository.get(id)?.takeIf { it.next != null } ?: return@mutate null
        val t = ReminderEngine.complete(current, clock.now(), zone(), skipped)
        val historyId = repository.apply(t.reminder, t.completion)
        if (historyId == null) null else t.completion?.copy(id = historyId)
    }

    suspend fun snooze(id: Long, until: Instant) = mutate {
        repository.get(id)?.takeIf { it.next != null }?.let { repository.apply(ReminderEngine.snooze(it, until), null) }
        Unit
    }

    suspend fun undo(completion: Completion) = mutate {
        repository.get(completion.reminderId)?.let {
            repository.restore(ReminderEngine.restore(it, completion), completion.id)
        }
        Unit
    }

    suspend fun delete(id: Long) = mutate { repository.delete(id) }

    /** Вызывать при старте, перезагрузке, будильнике, смене времени/пояса, смахивании уведомления. */
    suspend fun resync() = mutate { }

    private suspend fun <T> mutate(block: suspend () -> T): T = mutex.withLock {
        block().also { platform.sync(repository.getAll()) }
    }
}
