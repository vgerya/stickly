package com.stickly.core.shade

import com.stickly.core.engine.PinnedState
import com.stickly.core.engine.ReminderEngine
import com.stickly.core.model.Reminder
import com.stickly.core.model.ReminderSound
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

/** Напоминание, которое сейчас должно висеть, и что у него показать. [groupSound] — звук его группы, если задан;
 * [early] — повисло по месту, а срок ещё впереди. */
data class PinnedItem(val reminder: Reminder, val state: PinnedState, val groupSound: ReminderSound? = null, val early: Boolean = false)

/** Порядок висящих: закрепившиеся последними — первыми. Общий для шторки и виджета. */
val FreshestFirst: Comparator<PinnedItem> =
    compareByDescending<PinnedItem> { it.state.pinnedAt }.thenByDescending { it.reminder.id }

/** Что должно быть в шторке и когда проснуться в следующий раз. */
data class ShadeSnapshot(
    val pinned: List<PinnedItem>,
    val nextWake: Instant?,
    /** Не удалось вычислить: их уведомления не трогаем, чтобы ошибка не сняла напоминание. */
    val unresolved: Set<Long> = emptySet(),
) {
    companion object {
        fun of(
            reminders: List<Reminder>, now: Instant, zone: TimeZone, onError: (Long, Throwable) -> Unit = { _, _ -> },
        ): ShadeSnapshot {
            val pinned = mutableListOf<PinnedItem>()
            val wakes = mutableListOf<Instant>()
            val unresolved = mutableSetOf<Long>()
            for (reminder in reminders) {
                try {
                    ReminderEngine.pinned(reminder, now, zone)?.let { pinned += PinnedItem(reminder, it) }
                    ReminderEngine.nextChange(reminder, now, zone)?.let { wakes += it }
                } catch (e: Exception) {
                    unresolved += reminder.id
                    onError(reminder.id, e)
                }
            }
            return ShadeSnapshot(pinned, wakes.minOrNull(), unresolved)
        }
    }
}
