package com.stickly.core.recurrence

import com.stickly.core.model.Recurrence
import kotlinx.datetime.LocalDate

/** Чистая арифметика повторений по датам. Без времени, поясов и побочных эффектов. */
object OccurrenceCalculator {
    /** Все даты повторений по возрастанию, ленивая (возможно бесконечная) последовательность. */
    fun occurrences(start: LocalDate, recurrence: Recurrence?): Sequence<LocalDate> = TODO("engineer-core")

    /** Первое повторение строго после [after] или null. Должно быть быстрым для далёких дат. */
    fun nextAfter(start: LocalDate, recurrence: Recurrence?, after: LocalDate): LocalDate? = TODO("engineer-core")

    /** Повторения в диапазоне включительно. */
    fun between(start: LocalDate, recurrence: Recurrence?, from: LocalDate, to: LocalDate): List<LocalDate> = TODO("engineer-core")
}
