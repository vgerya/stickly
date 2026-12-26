package com.stickly.core.engine

import com.stickly.core.model.Completion
import com.stickly.core.model.Reminder
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone

/** Результат действия: новое состояние + запись в историю (если нужна). */
data class Transition(val reminder: Reminder, val completion: Completion?)

enum class OccurrenceStatus { DONE, SKIPPED, OVERDUE, SNOOZED, UPCOMING }

/** Точка на календаре. [at] — где показать (для SNOOZED — момент, на который отложено). */
data class CalendarOccurrence(
    val reminder: Reminder,
    val occurrence: LocalDateTime,
    val at: LocalDateTime,
    val status: OccurrenceStatus,
)

/** Чистая логика жизненного цикла. Никаких часов внутри: now/zone всегда передаются. */
object ReminderEngine {
    /** Нормализует новое/отредактированное напоминание: вычисляет next, сбрасывает snooze. */
    fun schedule(reminder: Reminder): Reminder = TODO("engineer-core")

    /** Момент закрепления: snoozedUntil, иначе next - leadMinutes; null, если выполнено. */
    fun triggerAt(reminder: Reminder, zone: TimeZone): Instant? = TODO("engineer-core")

    /** Должно ли сейчас висеть в шторке. */
    fun isPinned(reminder: Reminder, now: Instant, zone: TimeZone): Boolean = TODO("engineer-core")

    /**
     * Выполнить. Закрывает текущее повторение и все накопившиеся до now;
     * next = первое повторение, событие которого позже max(now, next). Снимает snooze.
     */
    fun complete(reminder: Reminder, now: Instant, zone: TimeZone, skipped: Boolean = false): Transition = TODO("engineer-core")

    fun snooze(reminder: Reminder, until: Instant): Reminder = TODO("engineer-core")

    /** Отмена «Выполнено»: вернуть повторение [completion] как текущее. */
    fun restore(reminder: Reminder, completion: Completion): Reminder = TODO("engineer-core")

    /** Сколько повторений накопилось невыполненными к now, включая текущее (0 — ещё не наступило). */
    fun dueCount(reminder: Reminder, now: Instant, zone: TimeZone): Int = TODO("engineer-core")

    /** Прошлое — из истории, текущее — overdue/snoozed, будущее — проекция правила. Сортировка по at. */
    fun calendar(
        reminders: List<Reminder>, history: List<Completion>,
        from: LocalDate, to: LocalDate, now: Instant, zone: TimeZone,
    ): List<CalendarOccurrence> = TODO("engineer-core")
}
