package com.stickly.core.model

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number

enum class Frequency { DAILY, WEEKLY, MONTHLY, YEARLY }

sealed interface MonthlyMode {
    /** «Каждое 31-е»: в коротких месяцах — последний день месяца. */
    data object DayOfMonth : MonthlyMode
    /** «Второй вторник»; [ordinal] 1..4, -1 — последний. */
    data class NthWeekday(val ordinal: Int, val dayOfWeek: DayOfWeek) : MonthlyMode
}

sealed interface RecurrenceEnd {
    data object Never : RecurrenceEnd
    /** Включительно. */
    data class Until(val date: LocalDate) : RecurrenceEnd
    /** Всего [times] повторений, считая первое. */
    data class Count(val times: Int) : RecurrenceEnd
}

/**
 * Часть года, включительно, каждый год: «с 15 октября по 10 апреля» — через Новый год. Месяцы 1..12.
 * Без чисел — целые месяцы.
 */
data class Season(val from: Int, val to: Int, val fromDay: Int = 1, val toDay: Int = daysIn(to)) {
    init { require(from in 1..12 && to in 1..12 && fromDay in 1..daysIn(from) && toDay in 1..daysIn(to)) }

    val wholeMonths: Boolean get() = fromDay == 1 && toDay == daysIn(to)

    operator fun contains(date: LocalDate): Boolean {
        val day = date.month.number * 100 + date.day
        val first = from * 100 + fromDay
        val last = to * 100 + toDay
        return if (first <= last) day in first..last else day >= first || day <= last
    }

    /** Есть ли в месяце хоть один день периода. */
    fun touches(month: Int): Boolean = (1..daysIn(month)).any { LocalDate(LEAP_YEAR, month, it) in this }

    companion object {
        private const val LEAP_YEAR = 2024

        /** В феврале 29: по 29 февраля — значит по его последний день в любом году. */
        fun daysIn(month: Int): Int = when (month) { 2 -> 29; 4, 6, 9, 11 -> 30; else -> 31 }
    }
}

sealed interface Recurrence {
    data class Rule(
        val frequency: Frequency,
        val interval: Int = 1,
        /** Только WEEKLY; пусто — день недели startDate. Неделя начинается с понедельника. */
        val weekDays: Set<DayOfWeek> = emptySet(),
        /** Только MONTHLY. */
        val monthlyMode: MonthlyMode = MonthlyMode.DayOfMonth,
        val end: RecurrenceEnd = RecurrenceEnd.Never,
        /** Повторения вне этого периода пропускаются каждый год, шаг interval при этом не сбивается; null — весь год. */
        val season: Season? = null,
    ) : Recurrence

    /** Произвольный набор дат (startDate всегда входит). */
    data class Dates(val dates: Set<LocalDate>) : Recurrence
}
