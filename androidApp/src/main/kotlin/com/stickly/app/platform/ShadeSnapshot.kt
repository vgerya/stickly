package com.stickly.app.platform

import com.stickly.core.engine.ReminderEngine
import com.stickly.core.model.Reminder
import com.stickly.core.recurrence.OccurrenceCalculator
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** Напоминание, которое сейчас должно висеть, со всем уже вычисленным. */
data class PinnedItem(
    val reminder: Reminder,
    /** Самое позднее из накопившихся повторений: его и показываем. */
    val occurrence: LocalDateTime,
    /** Момент события [occurrence]. */
    val eventAt: Instant,
    /** Когда закрепилось в последний раз; свежие важнее старых. */
    val pinnedAt: Instant,
    /** Сколько повторений накопилось, включая текущее. */
    val dueCount: Int,
)

/** Что должно быть в шторке и когда проснуться в следующий раз. */
data class ShadeSnapshot(
    val pinned: List<PinnedItem>,
    val nextWake: Instant?,
    /** Не удалось вычислить: их уведомления не трогаем, чтобы ошибка не сняла напоминание. */
    val unresolved: Set<Long> = emptySet(),
)

fun interface SnapshotSource {
    /**
     * [held] — повторения, которые уже висели и не закрыты: они висят дальше, что бы ни стало с часами
     * (время перевели назад, сменился пояс). Снять их может только действие пользователя.
     */
    fun snapshot(
        reminders: List<Reminder>, now: Instant, zone: TimeZone, held: Map<Long, LocalDateTime>,
    ): ShadeSnapshot
}

/** Рабочая реализация поверх [ReminderEngine]. */
class EngineSnapshotSource(private val onError: (Long, Throwable) -> Unit = { _, _ -> }) : SnapshotSource {

    override fun snapshot(
        reminders: List<Reminder>, now: Instant, zone: TimeZone, held: Map<Long, LocalDateTime>,
    ): ShadeSnapshot {
        val pinned = mutableListOf<PinnedItem>()
        val wakes = mutableListOf<Instant>()
        val unresolved = mutableSetOf<Long>()
        for (reminder in reminders) {
            try {
                val next = reminder.next ?: continue
                val trigger = ReminderEngine.triggerAt(reminder, zone) ?: continue
                val heldTo = held[reminder.id]
                if (heldTo == null && !ReminderEngine.isPinned(reminder, now, zone)) {
                    wakes += trigger
                    continue
                }
                val piled = piledUp(reminder, next, heldTo, now, zone)
                val latest = piled.lastOrNull()?.let { LocalDateTime(it, reminder.time) } ?: next
                val eventAt = latest.toInstant(zone)
                pinned += PinnedItem(
                    reminder = reminder,
                    occurrence = latest,
                    eventAt = eventAt,
                    pinnedAt = maxOf(trigger, eventAt - reminder.leadMinutes.minutes),
                    dueCount = 1 + piled.size,
                )
                // Висящее обновляем, когда наступит само событие и когда подойдёт следующее повторение.
                wakes += eventAt
                OccurrenceCalculator.nextAfter(reminder.startDate, reminder.recurrence, latest.date)
                    ?.let { wakes += reminder.triggerOf(it, zone) }
            } catch (e: Exception) {
                unresolved += reminder.id
                onError(reminder.id, e)
            }
        }
        return ShadeSnapshot(pinned, wakes.filter { it > now }.minOrNull(), unresolved)
    }

    /**
     * Повторения после [next], которым уже пора висеть. В отличие от ReminderEngine.dueCount учитывает leadMinutes:
     * заблаговременное закрепление нового повторения поверх просроченного тоже должно быть видно и слышно.
     */
    private fun piledUp(
        reminder: Reminder, next: LocalDateTime, heldTo: LocalDateTime?, now: Instant, zone: TimeZone,
    ): List<LocalDate> {
        if (reminder.recurrence == null) return emptyList()
        val byClock = (now + reminder.leadMinutes.minutes).toLocalDateTime(zone).date
        val horizon = if (heldTo == null) byClock else maxOf(byClock, heldTo.date)
        if (horizon <= next.date) return emptyList()
        return OccurrenceCalculator.between(reminder.startDate, reminder.recurrence, next.date, horizon)
            .filter {
                it > next.date && (heldTo != null && it <= heldTo.date || reminder.triggerOf(it, zone) <= now)
            }
    }

    private fun Reminder.triggerOf(date: LocalDate, zone: TimeZone): Instant =
        LocalDateTime(date, time).toInstant(zone) - leadMinutes.minutes
}
