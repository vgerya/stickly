package com.stickly.app.platform

import com.stickly.app.widget.UndoOffer
import com.stickly.app.widget.UndoOffers
import com.stickly.core.engine.ReminderEngine
import com.stickly.core.engine.ReminderService
import com.stickly.core.model.Reminder
import com.stickly.core.shade.PinnedItem
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class NotificationActions(
    private val service: ReminderService,
    private val offers: UndoOffers,
    private val onDismissed: (Long?) -> Unit,
) {
    // Проверка и действие неделимы: второе быстрое нажатие увидит уже новое состояние.
    private val mutex = Mutex()

    suspend fun handle(action: String?, id: Long?, token: String?): Unit = mutex.withLock {
        val current = when (action) {
            Intents.DONE, Intents.WIDGET_DONE, Intents.PLUS_HOUR ->
                id?.let { service.get(it) }?.takeIf { it.next != null && Intents.tokenOf(it) == token }
            else -> null
        }
        when {
            action == Intents.DISMISSED -> { onDismissed(id); service.resync() }
            action == Intents.WIDGET_UNDO -> undo(id, token)
            // Кнопка устарела (уже выполнено, отложено, изменено) — просто приводим шторку в порядок.
            current == null -> service.resync()
            action == Intents.WIDGET_DONE -> completeWithOffer(current)
            action == Intents.DONE -> service.complete(current.id, occurrence = current.next)
            else -> service.snooze(current.id, service.now() + 1.hours, current.next)
        }
        Unit
    }

    /** Предложение отменить — до выполнения: тогда его покажет та же сверка, что уберёт напоминание. */
    private suspend fun completeWithOffer(reminder: Reminder) {
        val now = service.now()
        ReminderEngine.pinned(reminder, now, service.timeZone())
            ?.let { offers.add(UndoOffer(PinnedItem(reminder, it), now)) }
        val done = try {
            service.complete(reminder.id, occurrence = reminder.next)
        } catch (e: Exception) {
            offers.remove(reminder.id)
            throw e
        }
        if (done == null) {
            offers.remove(reminder.id)
            service.resync()
        }
    }

    /** Запись ищем в истории, а не в памяти: «Отменить» сработает, даже если процесс успели убить. */
    private suspend fun undo(id: Long?, token: String?) {
        if (id == null || offers.isDoubleTap(id, service.now())) return
        val occurrence = Intents.occurrence(token)
        val done = service.history.first()
            .filter { it.reminderId == id && it.occurrence == occurrence }
            .maxByOrNull { it.completedAt }
        offers.remove(id)
        if (done == null) service.resync() else service.undo(done)
    }
}
