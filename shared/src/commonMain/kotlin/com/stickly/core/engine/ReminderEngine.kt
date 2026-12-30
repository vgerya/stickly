package com.stickly.core.engine

import com.stickly.core.model.Completion
import com.stickly.core.model.Recurrence
import com.stickly.core.model.Place
import com.stickly.core.model.RecurrenceEnd
import com.stickly.core.model.Reminder
import com.stickly.core.recurrence.OccurrenceCalculator
import kotlin.time.Duration.Companion.days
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

/** Результат «Выполнено»: новое состояние и по записи истории на каждое закрытое повторение (по возрастанию). */
data class Transition(val reminder: Reminder, val completions: List<Completion>)

/** Что показывать у висящего напоминания. Шторка, список и карточки берут это только из [ReminderEngine.pinned]. */
data class PinnedState(
    /** Последнее наступившее повторение — его дату и показываем. */
    val occurrence: LocalDateTime,
    /** Сколько более ранних повторений осталось невыполненными («пропущено: N»). */
    val missed: Int,
    /** Момент события [occurrence]. */
    val eventAt: Instant,
    /** Когда закрепилось в последний раз; свежие важнее старых. */
    val pinnedAt: Instant,
)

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
 * «Наступило» везде значит одно: пришёл момент закрепления, то есть событие минус leadMinutes.
 * Местное время, попавшее в DST-разрыв, сдвигается вперёд на длину разрыва; в перекрытии берётся первый из двух моментов.
 */
object ReminderEngine {
    /**
     * Нормализует новое ([previous] == null) или отредактированное напоминание: вычисляет next, snooze и heldThrough.
     * Поля next/snoozedUntil/heldThrough самого [reminder] игнорируются — редактор мог открыться до «Выполнено» в шторке.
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
     * - snooze переживает правку, если next остался прежним, но не глушит следующее повторение нового расписания.
     */
    fun schedule(reminder: Reminder, previous: Reminder?, now: Instant, zone: TimeZone): Reminder {
        val time = LocalTime(reminder.time.hour, reminder.time.minute, reminder.time.second)
        val clean = reminder.copy(
            time = time,
            leadMinutes = reminder.leadMinutes.coerceAtLeast(0),
            createdAt = previous?.createdAt ?: reminder.createdAt,
            place = Place.clean(reminder.place),
            placeTrigger = reminder.placeTrigger.takeIf { Place.clean(reminder.place)?.point != null },
            nagMinutes = reminder.nagMinutes.coerceAtLeast(0),
            next = null,
            snoozedUntil = null,
            heldThrough = null,
        )
        if (previous == null) return clean.copy(next = firstForNew(clean, now, zone).atTime(time))
        if (clean.hasSameScheduleAs(previous)) {
            return clean.copy(
                next = previous.next, snoozedUntil = previous.snoozedUntil, heldThrough = previous.heldThrough,
            ).limitSnooze(now, zone)
        }
        val moved = if (clean.recurrence == null) rescheduleSingle(clean, previous, now, zone)
        else clean.copy(next = rescheduleRepeating(clean, previous, now, zone)?.atTime(time))
        return if (moved.next == null || moved.next != previous.next) moved
        else moved.copy(snoozedUntil = previous.snoozedUntil, heldThrough = previous.heldThrough).limitSnooze(now, zone)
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
        // Новое правило задним числом добавило бы «пропущенные» — из уже прошедших оставляем только последнее.
        // Закреплённые заранее, но ещё не прошедшие не отбрасываем: первое из них и есть текущее.
        return OccurrenceCalculator.between(r.startDate, r.recurrence, first, today)
            .lastOrNull { it.atTime(r.time).toInstant(zone) <= now } ?: first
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

    private fun Reminder.triggerOf(occurrence: LocalDateTime, zone: TimeZone): Instant =
        occurrence.toInstant(zone) - leadMinutes.coerceAtLeast(0).minutes

    /** Момент закрепления: snoozedUntil, иначе next - leadMinutes; null, если выполнено. */
    fun triggerAt(reminder: Reminder, zone: TimeZone): Instant? =
        reminder.next?.let { reminder.snoozedUntil ?: reminder.triggerOf(it, zone) }

    /** Должно ли сейчас висеть в шторке. */
    fun isPinned(reminder: Reminder, now: Instant, zone: TimeZone): Boolean =
        reminder.next != null && (reminder.heldThrough != null || triggerAt(reminder, zone)!! <= now)

    /** Что показывать у висящего; null — сейчас не висит. */
    fun pinned(reminder: Reminder, now: Instant, zone: TimeZone): PinnedState? {
        val next = reminder.next?.takeIf { isPinned(reminder, now, zone) } ?: return null
        val due = due(reminder, now, zone)
        val latest = due.lastOrNull() ?: next
        val trigger = reminder.triggerOf(latest, zone)
        return PinnedState(
            occurrence = latest,
            missed = (due.size - 1).coerceAtLeast(0),
            eventAt = latest.toInstant(zone),
            pinnedAt = maxOf(trigger, reminder.snoozedUntil ?: trigger),
        )
    }

    /**
     * Запомнить, что напоминание закрепилось: после этого перевод часов назад или смена пояса его не снимут.
     * Не висящее возвращается без изменений; при том же now повторный вызов ничего не меняет.
     */
    fun hold(reminder: Reminder, now: Instant, zone: TimeZone): Reminder =
        pinned(reminder, now, zone)?.let { reminder.copy(heldThrough = it.occurrence) } ?: reminder

    /** Ждёт ли напоминание прихода или ухода: у повторяющегося — только в его день. */
    fun awaitsPlace(reminder: Reminder, now: Instant, zone: TimeZone): Boolean {
        val next = reminder.next ?: return false
        if (reminder.placeTrigger == null || reminder.place?.point == null || reminder.snoozedUntil != null) return false
        return !isPinned(reminder, now, zone) && (reminder.recurrence == null || next.date <= now.toLocalDateTime(zone).date)
    }

    /** Человек пришёл или ушёл: повесить, не дожидаясь срока. */
    fun reachPlace(reminder: Reminder, now: Instant, zone: TimeZone): Reminder =
        if (awaitsPlace(reminder, now, zone)) reminder.copy(heldThrough = reminder.next) else reminder

    /** Когда состояние напоминания изменится само: закрепится, наступит событие или следующее повторение. */
    fun nextChange(reminder: Reminder, now: Instant, zone: TimeZone): Instant? {
        val state = pinned(reminder, now, zone) ?: return triggerAt(reminder, zone)
        return listOfNotNull(state.eventAt, triggerAfter(reminder, state.occurrence.date, zone)).filter { it > now }.minOrNull()
    }

    /**
     * Ближайшее событие, которое ещё впереди и сейчас не висит: у ожидающего — срок отсрочки или само событие,
     * у висящего повторяющегося — следующее повторение после показанного. null — ждать нечего.
     */
    fun upcomingAt(reminder: Reminder, now: Instant, zone: TimeZone): Instant? {
        val next = reminder.next ?: return null
        val shown = pinned(reminder, now, zone) ?: return reminder.snoozedUntil ?: next.toInstant(zone)
        return OccurrenceCalculator.nextAfter(reminder.startDate, reminder.recurrence, shown.occurrence.date)
            ?.takeIf { reminder.recurrence != null }?.atTime(reminder.time)?.toInstant(zone)
    }

    private fun triggerAfter(r: Reminder, date: LocalDate, zone: TimeZone): Instant? =
        OccurrenceCalculator.nextAfter(r.startDate, r.recurrence, date)?.let { r.triggerOf(it.atTime(r.time), zone) }

    /**
     * Наступившие и не закрытые повторения, включая удержанные; пусто — next ещё не наступило.
     *
     * Удержание, оказавшееся намного впереди часов, — след временно убежавших вперёд часов. Висеть напоминание
     * продолжает, но «пропущенными» повторения из будущего не считаем и «Выполнено» их не закроет.
     */
    private fun due(r: Reminder, now: Instant, zone: TimeZone): List<LocalDateTime> {
        val next = r.next ?: return emptyList()
        val held = r.heldThrough?.takeIf { r.triggerOf(it, zone) <= now + HOLD_TRUST }?.date
        val byClock = (now + r.leadMinutes.coerceAtLeast(0).minutes).toLocalDateTime(zone).date
        val later = if (r.recurrence == null) emptyList() else OccurrenceCalculator
            .between(r.startDate, r.recurrence, next.date.plus(1, DateTimeUnit.DAY), maxOf(byClock, held ?: byClock))
            .map { it.atTime(r.time) }
            .filter { held != null && it.date <= held || r.triggerOf(it, zone) <= now }
        return if (later.isEmpty() && r.heldThrough == null && r.triggerOf(next, zone) > now) emptyList()
        else listOf(next) + later
    }

    /**
     * Выполнить. Закрывает текущее повторение и все накопившиеся (наступившие и удержанные); next — следующее за ними.
     * Ещё не наступившее закрывается одно. Снимает snooze.
     * История: последнее закрытое — выполнено ([skipped] — пропущено), более ранние — пропущены.
     */
    fun complete(reminder: Reminder, now: Instant, zone: TimeZone, skipped: Boolean = false): Transition {
        val current = reminder.next ?: return Transition(reminder, emptyList())
        val closed = due(reminder, now, zone).ifEmpty { listOf(current) }
        var next = if (reminder.recurrence == null) null // даже если startDate позже: повторение вернули из истории
        else OccurrenceCalculator.nextAfter(reminder.startDate, reminder.recurrence, closed.last().date)
        // Местные сутки могли быть пропущены целиком: повторение в них уже наступило.
        while (next != null && reminder.triggerOf(next.atTime(reminder.time), zone) <= now) {
            next = OccurrenceCalculator.nextAfter(reminder.startDate, reminder.recurrence, next)
        }
        // Самое раннее сохраняем всегда: к нему возвращает «Отменить».
        val recorded = if (closed.size <= MAX_GROUP) closed else listOf(current) + closed.takeLast(MAX_GROUP - 1)
        return Transition(
            reminder.copy(next = next?.atTime(reminder.time), snoozedUntil = null, heldThrough = null),
            recorded.map {
                Completion(
                    reminderId = reminder.id,
                    occurrence = it,
                    completedAt = now,
                    skipped = skipped || it != closed.last(),
                    snoozedUntil = reminder.snoozedUntil,
                    heldThrough = reminder.heldThrough,
                )
            },
        )
    }

    /**
     * Отложить наступившее (или ближайшее, если ещё ничего не наступило). Следующее повторение отсрочка не глушит:
     * snoozedUntil результата — фактический срок, не позже закрепления следующего повторения. Выполненное не меняется.
     */
    fun snooze(reminder: Reminder, until: Instant, now: Instant, zone: TimeZone): Reminder {
        if (reminder.next == null) return reminder
        return reminder.copy(snoozedUntil = until, heldThrough = null).limitSnooze(now, zone)
    }

    /** Отсрочка не позже закрепления следующего ещё не наступившего повторения. */
    private fun Reminder.limitSnooze(now: Instant, zone: TimeZone): Reminder {
        val until = snoozedUntil ?: return this
        val latest = due(this, now, zone).lastOrNull() ?: next ?: return this
        val limit = triggerAfter(this, latest.date, zone) ?: return this
        return if (limit < until) copy(snoozedUntil = limit) else this
    }

    /**
     * Отмена «Выполнено»: вернуть повторения [group] (записи одного groupId) вместе с прежними snooze и удержанием.
     * Если текущим уже стало более раннее повторение, оно и остаётся; разовое, которое после выполнения
     * перепланировали, не откатывается на старую дату.
     */
    fun restore(reminder: Reminder, group: List<Completion>): Reminder {
        val first = group.minByOrNull { it.occurrence } ?: return reminder
        val next = reminder.next
        val keep = next != null && (reminder.recurrence == null || next <= first.occurrence)
        return if (keep) reminder else reminder.copy(
            next = first.occurrence,
            snoozedUntil = first.snoozedUntil,
            heldThrough = listOfNotNull(first.heldThrough, reminder.heldThrough).maxOrNull(),
        )
    }

    /** Сколько повторений накопилось невыполненными к now, включая текущее (0 — ещё не наступило). Считает и у отложенного. */
    fun dueCount(reminder: Reminder, now: Instant, zone: TimeZone): Int {
        val due = due(reminder, now, zone).size
        return if (due == 0 && isPinned(reminder, now, zone)) 1 else due
    }

    /** Насколько вперёд часов удержанию ещё верим: перевод часов и смена поясов укладываются с запасом. */
    private val HOLD_TRUST = 2.days

    /** Предел записей истории на одно «Выполнено». */
    private const val MAX_GROUP = 100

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
            val due = due(r, now, zone).toSet()
            // Удержанное просрочено, даже если часы перевели назад; закреплённое заранее — ещё нет.
            fun status(at: LocalDateTime) =
                if (at.toInstant(zone) <= now || at in due && r.triggerOf(at, zone) > now) OccurrenceStatus.OVERDUE
                else OccurrenceStatus.UPCOMING

            val snooze = r.snoozedUntil?.takeIf { !isPinned(r, now, zone) }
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
