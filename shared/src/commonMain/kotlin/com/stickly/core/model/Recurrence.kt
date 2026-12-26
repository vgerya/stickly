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

sealed interface Recurrence {
    data class Rule(
        val frequency: Frequency,
        val interval: Int = 1,
        /** Только WEEKLY; пусто — день недели startDate. Неделя начинается с понедельника. */
        val weekDays: Set<DayOfWeek> = emptySet(),
        /** Только MONTHLY. */
        val monthlyMode: MonthlyMode = MonthlyMode.DayOfMonth,
        val end: RecurrenceEnd = RecurrenceEnd.Never,
    ) : Recurrence

    /** Произвольный набор дат (startDate всегда входит). */
    data class Dates(val dates: Set<LocalDate>) : Recurrence
}
