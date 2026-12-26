package com.stickly.app.platform

import com.stickly.core.engine.ReminderService
import com.stickly.core.model.Reminder
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Что кнопкам уведомления нужно от ядра. */
interface ReminderCommands {
    fun now(): Instant
    suspend fun get(id: Long): Reminder?
    suspend fun complete(id: Long)
    suspend fun snooze(id: Long, until: Instant)
    suspend fun resync()
}

class ServiceCommands(private val service: ReminderService) : ReminderCommands {
    override fun now() = service.now()
    override suspend fun get(id: Long) = service.get(id)
    override suspend fun complete(id: Long) { service.complete(id) }
    override suspend fun snooze(id: Long, until: Instant) = service.snooze(id, until)
    override suspend fun resync() = service.resync()
}

class NotificationActions(private val commands: ReminderCommands, private val onDismissed: (Long?) -> Unit) {
    // Проверка и действие неделимы: второе быстрое нажатие увидит уже новое состояние.
    private val mutex = Mutex()

    suspend fun handle(action: String?, id: Long?, token: String?) = mutex.withLock {
        val current = when (action) {
            Intents.DONE, Intents.PLUS_HOUR ->
                id?.let { commands.get(it) }?.takeIf { it.next != null && Intents.tokenOf(it) == token }
            else -> null
        }
        when {
            action == Intents.DISMISSED -> { onDismissed(id); commands.resync() }
            // Кнопка устарела (уже выполнено, отложено, изменено) — просто приводим шторку в порядок.
            current == null -> commands.resync()
            action == Intents.DONE -> commands.complete(current.id)
            else -> commands.snooze(current.id, commands.now() + 1.hours)
        }
    }
}
