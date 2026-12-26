package com.stickly.app.widget

import com.stickly.core.model.Reminder
import com.stickly.core.shade.PinnedItem
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Напоминание, которое только что закрыли галочкой виджета: [item] — каким оно висело до этого. */
data class UndoOffer(val item: PinnedItem, val doneAt: Instant) {
    val expiresAt: Instant get() = doneAt + UndoOffers.SHOWN
}

/**
 * Что сейчас показать строкой «Выполнено · Отменить». Только в памяти: процесс убили — строка исчезнет
 * при следующем обновлении, а сама отмена берёт всё нужное из истории в базе и работает и без этой записи.
 */
class UndoOffers {
    private val offers = ConcurrentHashMap<Long, UndoOffer>()

    fun add(offer: UndoOffer) { offers[offer.item.reminder.id] = offer }

    fun remove(reminderId: Long) { offers.remove(reminderId) }

    /** «Отменить» появляется там же, где была галочка: второй удар двойного касания — не отмена. */
    fun isDoubleTap(reminderId: Long, now: Instant): Boolean =
        offers[reminderId]?.let { now - it.doneAt in 0.milliseconds..DOUBLE_TAP } == true

    /** Действующие; уже возвращённые другим путём и удалённые напоминания не предлагаются. */
    fun current(reminders: List<Reminder>, now: Instant): List<UndoOffer> {
        // Часы могли перевести назад: «в будущем» закрыть не могли, такую запись тоже убираем.
        offers.values.removeIf { now < it.doneAt || now >= it.expiresAt }
        val byId = reminders.associateBy { it.id }
        return offers.values.filter { offer ->
            val reminder = byId[offer.item.reminder.id] ?: return@filter false
            val next = reminder.next
            next == null || next > offer.item.reminder.next!!
        }
    }

    fun nextExpiry(now: Instant): Instant? = offers.values.map { it.expiresAt }.filter { it > now }.minOrNull()

    companion object {
        val SHOWN = 10.seconds
        val DOUBLE_TAP = 700.milliseconds
    }
}
