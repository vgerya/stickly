package com.stickly.app.platform

import com.stickly.core.engine.ReminderService
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class NotificationActions(private val service: ReminderService, private val onDismissed: (Long?) -> Unit) {
    // Проверка и действие неделимы: второе быстрое нажатие увидит уже новое состояние.
    private val mutex = Mutex()

    suspend fun handle(action: String?, id: Long?, token: String?): Unit = mutex.withLock {
        val current = when (action) {
            Intents.DONE, Intents.PLUS_HOUR ->
                id?.let { service.get(it) }?.takeIf { it.next != null && Intents.tokenOf(it) == token }
            else -> null
        }
        when {
            action == Intents.DISMISSED -> { onDismissed(id); service.resync() }
            // Кнопка устарела (уже выполнено, отложено, изменено) — просто приводим шторку в порядок.
            current == null -> service.resync()
            action == Intents.DONE -> service.complete(current.id, occurrence = current.next)
            else -> service.snooze(current.id, service.now() + 1.hours, current.next)
        }
        Unit
    }
}
