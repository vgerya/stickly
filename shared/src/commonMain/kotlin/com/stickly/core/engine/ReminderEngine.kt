package com.stickly.core.engine

import com.stickly.core.model.Completion
import com.stickly.core.model.Recurrence
import com.stickly.core.model.RecurrenceEnd
import com.stickly.core.model.Reminder
import com.stickly.core.recurrence.OccurrenceCalculator
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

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

/**
 * Чистая логика жизненного цикла. Никаких часов внутри: now/zone всегда передаются.
 *
 * Местное время, попавшее в DST-разрыв, сдвигается вперёд на длину разрыва; в перекрытии берётся первый из двух моментов.
 */
object ReminderEngine {
    /**
     * Нормализует новое ([previous] == null) или отредактированное напоминание: вычисляет next и snooze.
     * Поля next/snoozedUntil самого [reminder] игнорируются — редактор мог открыться до «Выполнено» в шторке.
     *
     * Новое:
     * - разовое — всегда startDate (дата в прошлом закрепляется сразу);
     * - повторяющееся — первое повторение начиная с сегодняшнего дня (сегодняшнее закрепляется, даже если время
     *   уже прошло; более ранние пропущенными не считаются). Если правило целиком в прошлом — последнее повторение.
     *
     * Редактирование:
     * - дата, время и правило не изменились — next и snooze сохраняются (архив остаётся архивом);
     * - расписание изменилось, а напоминание уже висит — оно продолжает висеть, если новое расписание не переносит
     *   его в будущее; число накопившихся при этом не растёт;
     * - расписание изменилось до срока — ближайшее повторение после now; повторений не осталось — архив;
     * - повтор убрали, не меняя дату, — напоминание остаётся на текущем повторении (startDate переезжает на него);
     * - snooze переживает правку, если next остался прежним.
     */
    fun schedule(reminder: Reminder, previous: Reminder?, now: Instant, zone: TimeZone): Reminder {
        val time = LocalTime(reminder.time.hour, reminder.time.minute, reminder.time.second)
        val clean = reminder.copy(
            time = time,
            leadMinutes = reminder.leadMinutes.coerceAtLeast(0),
            createdAt = previous?.createdAt ?: reminder.createdAt,
            next = null,
            snoozedUntil = null,
        )
        if (previous == null) return clean.copy(next = firstForNew(clean, now, zone).atTime(time))
        if (clean.hasSameScheduleAs(previous)) {
            return clean.copy(next = previous.next, snoozedUntil = previous.snoozedUntil)
        }
        val moved = if (clean.recurrence == null) rescheduleSingle(clean, previous, now, zone)
        else clean.copy(next = rescheduleRepeating(clean, previous, now, zone)?.atTime(time))
        return moved.copy(snoozedUntil = previous.snoozedUntil.takeIf { moved.next != null && moved.next == previous.next })
    }

    private fun Reminder.hasSameScheduleAs(other: Reminder) =
        startDate == other.startDate && time == other.time && recurrence == other.recurrence

    private fun firstForNew(r: Reminder, now: Instant, zone: TimeZone): LocalDate {
        if (r.recurrence == null) return r.startDate
        val today = now.toLocalDateTime(zone).date
        return OccurrenceCalculator.firstOnOrAfter(r.startDate, r.recurrence, today)
            ?: OccurrenceCalculator.lastOnOrBefore(r.startDate, r.recurrence, today)
            ?: r.startDate // правило без единого повторения: не теряем напоминание молча
    }

    private fun rescheduleSingle(r: Reminder, previous: Reminder, now: Instant, zone: TimeZone): Reminder {
        val own = r.startDate.atTime(r.time)
        val repeatRemoved = previous.recurrence != null && previous.startDate == r.startDate
        if (!repeatRemoved) return r.copy(next = own)
        val current = previous.next?.date
            ?: return r.copy(next = own.takeIf { it.toInstant(zone) > now })
        return r.copy(startDate = current, next = current.atTime(r.time))
    }

    private fun rescheduleRepeating(r: Reminder, previous: Reminder, now: Instant, zone: TimeZone): LocalDate? {
        val today = now.toLocalDateTime(zone).date
        val current = previous.next?.date
        val due = dueCount(previous, now, zone)
        val sameStart = r.startDate == previous.startDate && r.time == previous.time
        val onlyEndChanged = sameStart && r.recurrence.withoutEnd() == previous.recurrence.withoutEnd()
        val floor = when {
            r.startDate == today && !sameStart -> today // пользователь явно выбрал сегодня
            current != null && (due > 0 || onlyEndChanged || current <= today) -> current
            else -> return firstAfter(r, now, zone, today.minus(1, DateTimeUnit.DAY))
        }
        val first = OccurrenceCalculator.firstOnOrAfter(r.startDate, r.recurrence, floor)
            ?: return current.takeIf { due > 0 }
        val moved = r.copy(next = first.atTime(r.time))
        if (dueCount(moved, now, zone) <= maxOf(due, 1)) return first
        // Новое правило задним числом добавило бы «пропущенные» — оставляем только последнее наступившее.
        return OccurrenceCalculator.between(r.startDate, r.recurrence, first, today)
            .last { it.atTime(r.time).toInstant(zone) <= now }
    }

    private fun Recurrence?.withoutEnd(): Recurrence? =
        if (this is Recurrence.Rule) copy(end = RecurrenceEnd.Never) else this

    /** Первое повторение с датой не раньше [from], событие которого строго позже [now]. */
    private fun firstAfter(r: Reminder, now: Instant, zone: TimeZone, from: LocalDate): LocalDate? {
        var date = OccurrenceCalculator.firstOnOrAfter(r.startDate, r.recurrence, from)
        while (date != null && date.atTime(r.time).toInstant(zone) <= now) {
            date = OccurrenceCalculator.nextAfter(r.startDate, r.recurrence, date)
        }
        return date
    }

    /** Момент закрепления: snoozedUntil, иначе next - leadMinutes; null, если выполнено. */
    fun triggerAt(reminder: Reminder, zone: TimeZone): Instant? {
        val next = reminder.next ?: return null
        return reminder.snoozedUntil ?: (next.toInstant(zone) - reminder.leadMinutes.coerceAtLeast(0).minutes)
    }

    /** Должно ли сейчас висеть в шторке. */
    fun isPinned(reminder: Reminder, now: Instant, zone: TimeZone): Boolean =
        triggerAt(reminder, zone)?.let { it <= now } ?: false

    /**
     * Выполнить. Закрывает текущее повторение и все накопившиеся до now;
     * next = первое повторение, событие которого позже max(now, next). Снимает snooze.
     */
    fun complete(reminder: Reminder, now: Instant, zone: TimeZone, skipped: Boolean = false): Transition {
        val current = reminder.next ?: return Transition(reminder, null)
        // День запаса: событие «вчера» может оказаться позже now, если местные сутки пропущены целиком.
        val from = maxOf(
            current.date.plus(1, DateTimeUnit.DAY),
            now.toLocalDateTime(zone).date.minus(1, DateTimeUnit.DAY),
        )
        // Разовое закончилось, даже если startDate позже (текущее повторение вернули из истории).
        val next = if (reminder.recurrence == null) null else firstAfter(reminder, now, zone, from)
        return Transition(
            reminder.copy(next = next?.atTime(reminder.time), snoozedUntil = null),
            Completion(
                reminderId = reminder.id,
                occurrence = current,
                completedAt = now,
                skipped = skipped,
                snoozedUntil = reminder.snoozedUntil,
            ),
        )
    }

    /** Отложить текущее повторение. Выполненное не меняется. */
    fun snooze(reminder: Reminder, until: Instant): Reminder =
        if (reminder.next == null) reminder else reminder.copy(snoozedUntil = until)

    /**
     * Отмена «Выполнено»: вернуть повторение [completion] как текущее вместе с его snooze.
     * Если текущим уже стало более раннее повторение, оно и остаётся; разовое, которое после выполнения
     * перепланировали, не откатывается на старую дату.
     */
    fun restore(reminder: Reminder, completion: Completion): Reminder {
        val next = reminder.next
        val keep = next != null && (reminder.recurrence == null || next <= completion.occurrence)
        return if (keep) reminder
        else reminder.copy(next = completion.occurrence, snoozedUntil = completion.snoozedUntil)
    }

    /**
     * Сколько повторений накопилось невыполненными к now, включая текущее (0 — ещё не наступило).
     * Закреплённое заранее (leadMinutes) считается за одно.
     */
    fun dueCount(reminder: Reminder, now: Instant, zone: TimeZone): Int {
        val next = reminder.next ?: return 0
        if (next.toInstant(zone) > now) {
            return if (isPinned(reminder, now, zone) || isPinned(reminder.copy(snoozedUntil = null), now, zone)) 1 else 0
        }
        return 1 + accumulated(reminder, next, now, zone).size
    }

    /** Наступившие к now повторения после текущего. */
    private fun accumulated(r: Reminder, next: LocalDateTime, now: Instant, zone: TimeZone): List<LocalDate> {
        if (r.recurrence == null) return emptyList()
        return OccurrenceCalculator
            .between(r.startDate, r.recurrence, next.date.plus(1, DateTimeUnit.DAY), now.toLocalDateTime(zone).date)
            .filter { it.atTime(r.time).toInstant(zone) <= now }
    }

    /**
     * Прошлое — из истории, текущее — overdue/snoozed, будущее — проекция правила. Сортировка по at.
     *
     * Все накопившиеся повторения показываются как OVERDUE каждое в свой день; у отложенного они свёрнуты
     * в одну точку SNOOZED. Пара (reminder.id, occurrence) в результате уникальна. Диапазон включительный, по [CalendarOccurrence.at].
     */
    fun calendar(
        reminders: List<Reminder>, history: List<Completion>,
        from: LocalDate, to: LocalDate, now: Instant, zone: TimeZone,
    ): List<CalendarOccurrence> {
        val historyById = history.groupBy { it.reminderId }
        return reminders.flatMap { r -> occurrencesOf(r, historyById[r.id].orEmpty(), from, to, now, zone) }
            .sortedWith(compareBy({ it.at }, { it.reminder.id }, { it.occurrence }))
    }

    private fun occurrencesOf(
        r: Reminder, history: List<Completion>, from: LocalDate, to: LocalDate, now: Instant, zone: TimeZone,
    ): List<CalendarOccurrence> {
        val next = r.next
        val done = history.filter { it.occurrence != next }
            .sortedByDescending { it.completedAt }
            .distinctBy { it.occurrence }
            .map {
                val status = if (it.skipped) OccurrenceStatus.SKIPPED else OccurrenceStatus.DONE
                CalendarOccurrence(r, it.occurrence, it.occurrence, status)
            }
        val open = if (next == null) emptyList() else {
            fun status(at: LocalDateTime) =
                if (at.toInstant(zone) <= now) OccurrenceStatus.OVERDUE else OccurrenceStatus.UPCOMING

            val snooze = r.snoozedUntil?.takeIf { it > now }
            val current = if (snooze != null) {
                CalendarOccurrence(r, next, snooze.toLocalDateTime(zone), OccurrenceStatus.SNOOZED)
            } else CalendarOccurrence(r, next, next, status(next))
            val closed = done.mapTo(HashSet()) { it.occurrence }
            val later = if (r.recurrence == null) emptyList() else OccurrenceCalculator
                .between(r.startDate, r.recurrence, maxOf(from, next.date.plus(1, DateTimeUnit.DAY)), to)
                .map { it.atTime(r.time) }
                .filter { it !in closed }
                .map { CalendarOccurrence(r, it, it, status(it)) }
                .filter { snooze == null || it.status == OccurrenceStatus.UPCOMING }
            later + current
        }
        return (done + open).filter { it.at.date in from..to }
    }
}
