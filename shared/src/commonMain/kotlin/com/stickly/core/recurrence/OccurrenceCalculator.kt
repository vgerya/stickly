package com.stickly.core.recurrence

import com.stickly.core.model.Frequency
import com.stickly.core.model.MonthlyMode
import com.stickly.core.model.Recurrence
import com.stickly.core.model.RecurrenceEnd
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number

/**
 * Чистая арифметика повторений по датам. Без времени, поясов и побочных эффектов.
 *
 * Правило раскладывается на периоды (день/неделя/месяц/год с шагом interval, период 0 содержит startDate),
 * поэтому к любой дате можно прыгнуть за O(1), а конец «N раз» превратить в дату последнего повторения.
 *
 * Некорректные значения смягчаются: interval < 1 и Count < 1 трактуются как 1, ordinal вне 1..4 — как «последний».
 * Даты раньше startDate повторениями не считаются (в том числе в [Recurrence.Dates]).
 */
object OccurrenceCalculator {
    /** Все даты повторений по возрастанию, ленивая (возможно бесконечная) последовательность. */
    fun occurrences(start: LocalDate, recurrence: Recurrence?): Sequence<LocalDate> = from(start, recurrence, start)

    /** Первое повторение строго после [after] или null. Должно быть быстрым для далёких дат. */
    fun nextAfter(start: LocalDate, recurrence: Recurrence?, after: LocalDate): LocalDate? =
        if (after >= MAX_DATE) null else from(start, recurrence, after.plusDays(1)).firstOrNull()

    /** Первое повторение в день [date] или позже; null — повторений больше нет. */
    fun firstOnOrAfter(start: LocalDate, recurrence: Recurrence?, date: LocalDate): LocalDate? =
        from(start, recurrence, date).firstOrNull()

    /** Последнее повторение в день [date] или раньше; null — до [date] ничего не было. */
    fun lastOnOrBefore(start: LocalDate, recurrence: Recurrence?, date: LocalDate): LocalDate? {
        if (date < start) return null
        return when (recurrence) {
            null -> start
            is Recurrence.Dates -> sortedDates(start, recurrence).last { it <= date }
            is Recurrence.Rule -> {
                val periods = Periods(start, recurrence)
                val last = minOf(date, periods.lastDate())
                if (last < start) return null
                (periods.indexOf(last) downTo 0L)
                    .firstNotNullOfOrNull { k -> periods.dates(k)?.lastOrNull { it <= last } }
            }
        }
    }

    /** Повторения в диапазоне включительно. */
    fun between(start: LocalDate, recurrence: Recurrence?, from: LocalDate, to: LocalDate): List<LocalDate> =
        if (from > to) emptyList() else from(start, recurrence, from).takeWhile { it <= to }.toList()

    private fun from(start: LocalDate, recurrence: Recurrence?, date: LocalDate): Sequence<LocalDate> = when (recurrence) {
        null -> sequenceOf(start).filter { it >= date }
        is Recurrence.Dates -> sortedDates(start, recurrence).asSequence().filter { it >= date }
        is Recurrence.Rule -> {
            val target = maxOf(date, start)
            val periods = Periods(start, recurrence)
            val last = periods.lastDate()
            if (target > last) emptySequence()
            else generateSequence(periods.indexOf(target)) { it + 1 }
                .map { periods.dates(it) }
                .takeWhile { it != null }
                .flatMap { it.orEmpty() }
                .dropWhile { it < target }
                .takeWhile { it <= last }
        }
    }

    private fun sortedDates(start: LocalDate, recurrence: Recurrence.Dates): List<LocalDate> =
        (recurrence.dates + start).filter { it >= start }.sorted()
}

/** Дальше этой даты повторения не считаем: защита от переполнения при гигантских interval. */
private val MAX_DATE = LocalDate(9999, 12, 31)

private fun LocalDate.plusDays(days: Long): LocalDate = LocalDate.fromEpochDays(toEpochDays() + days)

private fun LocalDate.minusDay(): LocalDate = plusDays(-1)

/** Сто лет ежедневных повторений. */
private const val MAX_SEARCH = 36_600

/** Повторения в сезоне считаются перебором; больше редактор задать не даёт. */
private const val MAX_SEASONAL = 10_000L

/** Номер месяца от нулевого года. */
private val LocalDate.monthIndex: Long get() = year * 12L + (month.number - 1)

private class Periods(private val start: LocalDate, private val rule: Recurrence.Rule) {
    private val interval = rule.interval.coerceAtLeast(1).toLong()
    private val monday = start.toEpochDays() - (start.dayOfWeek.isoDayNumber - 1)
    private val weekDays = rule.weekDays.ifEmpty { setOf(start.dayOfWeek) }.map { it.isoDayNumber - 1 }.sorted()

    private val season = rule.season

    /** «Раз в полгода» или «25-го с 1 по 20 сентября» может не попасть в сезон никогда; за сто лет повторится любой узор дат. */
    private val possible: Boolean = season == null || (start.year + 100).let { limit ->
        generateSequence(0L) { it + 1 }.map(::dates).takeWhile { it != null && (it.isEmpty() || it.first().year <= limit) }
            .take(MAX_SEARCH).any { !it.isNullOrEmpty() }
    }

    /** Номер периода, в который попадает [date] (или последнего начавшегося до неё). [date] >= start. */
    fun indexOf(date: LocalDate): Long = when (rule.frequency) {
        Frequency.DAILY -> (date.toEpochDays() - start.toEpochDays()) / interval
        Frequency.WEEKLY -> (date.toEpochDays() - monday) / (7 * interval)
        Frequency.MONTHLY -> (date.monthIndex - start.monthIndex) / interval
        Frequency.YEARLY -> (date.year - start.year) / interval
    }

    /** Повторения периода по возрастанию (в нулевом — только не раньше start); null — за пределами календаря. */
    fun dates(index: Long): List<LocalDate>? {
        if (index > MAX_DATE.toEpochDays() * 2) return null // заведомо за календарём; дальше Long мог бы переполниться
        val step = index * interval
        val all = when (rule.frequency) {
            Frequency.DAILY -> listOfNotNull(dateOrNull(start.toEpochDays() + step))
            Frequency.WEEKLY -> weekDays.mapNotNull { dateOrNull(monday + 7 * step + it) }
            Frequency.MONTHLY -> listOfNotNull(inMonth(start.monthIndex + step))
            Frequency.YEARLY -> listOfNotNull(
                (start.year + step).takeIf { it <= MAX_DATE.year }
                    ?.let { clamped(it.toInt(), start.month.number, start.day) },
            )
        }
        return if (all.isEmpty()) null else all.filter { it >= start && (season == null || it in season) }
    }

    /** Дата, после которой повторений нет. Для Count — ровно дата N-го реального повторения. */
    fun lastDate(): LocalDate = if (!possible) start.minusDay() else when (val end = rule.end) {
        RecurrenceEnd.Never -> MAX_DATE
        is RecurrenceEnd.Until -> minOf(end.date, MAX_DATE)
        is RecurrenceEnd.Count -> {
            val ordinal = end.times.coerceAtLeast(1) - 1L
            val first = dates(0).orEmpty()
            if (season != null) generateSequence(0L) { it + 1 }.map(::dates).takeWhile { it != null }
                .flatMap { it.orEmpty() }.elementAtOrNull(ordinal.coerceAtMost(MAX_SEASONAL).toInt()) ?: MAX_DATE
            else if (ordinal < first.size) first[ordinal.toInt()]
            else {
                val perPeriod = if (rule.frequency == Frequency.WEEKLY) weekDays.size else 1
                val rest = ordinal - first.size
                dates(1 + rest / perPeriod)?.getOrNull((rest % perPeriod).toInt()) ?: MAX_DATE
            }
        }
    }

    private fun dateOrNull(epochDays: Long): LocalDate? =
        if (epochDays > MAX_DATE.toEpochDays()) null else LocalDate.fromEpochDays(epochDays)

    private fun inMonth(monthIndex: Long): LocalDate? {
        if (monthIndex > MAX_DATE.monthIndex) return null
        val year = monthIndex.floorDiv(12L).toInt()
        val month = monthIndex.mod(12L).toInt() + 1
        return when (val mode = rule.monthlyMode) {
            MonthlyMode.DayOfMonth -> clamped(year, month, start.day)
            is MonthlyMode.NthWeekday -> nthWeekday(year, month, mode.ordinal, mode.dayOfWeek)
        }
    }

    private fun nthWeekday(year: Int, month: Int, ordinal: Int, dayOfWeek: DayOfWeek): LocalDate {
        val firstDow = LocalDate(year, month, 1).dayOfWeek
        val first = 1 + (dayOfWeek.isoDayNumber - firstDow.isoDayNumber).mod(7)
        val day = if (ordinal in 1..4) first + 7 * (ordinal - 1) else first + (daysIn(year, month) - first) / 7 * 7
        return LocalDate(year, month, day)
    }

    private fun clamped(year: Int, month: Int, day: Int) = LocalDate(year, month, minOf(day, daysIn(year, month)))

    private fun daysIn(year: Int, month: Int): Int = when (month) {
        2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }
}
