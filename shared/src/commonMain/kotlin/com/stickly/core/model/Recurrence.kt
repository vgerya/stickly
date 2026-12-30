package com.stickly.core.model

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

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

/** Часть года, включительно: «с сентября по апрель» — это 9..4, через Новый год. Месяцы 1..12. */
data class Season(val from: Int, val to: Int) {
    init { require(from in 1..12 && to in 1..12) }
    operator fun contains(month: Int): Boolean = if (from <= to) month in from..to else month >= from || month <= to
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
        /** Повторения вне этих месяцев пропускаются каждый год, шаг interval при этом не сбивается; null — весь год. */
        val season: Season? = null,
    ) : Recurrence

    /** Произвольный набор дат (startDate всегда входит). */
    data class Dates(val dates: Set<LocalDate>) : Recurrence
}
