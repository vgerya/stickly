package com.stickly.core

import com.stickly.core.model.Frequency.*
import com.stickly.core.model.MonthlyMode.NthWeekday
import com.stickly.core.model.Recurrence
import com.stickly.core.model.Recurrence.Rule
import com.stickly.core.model.RecurrenceEnd.Count
import com.stickly.core.model.RecurrenceEnd.Until
import com.stickly.core.recurrence.OccurrenceCalculator
import com.stickly.core.recurrence.OccurrenceCalculator.between
import com.stickly.core.recurrence.OccurrenceCalculator.lastOnOrBefore
import com.stickly.core.recurrence.OccurrenceCalculator.nextAfter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.DayOfWeek.*
import kotlinx.datetime.LocalDate

class OccurrenceCalculatorTest {
    private fun d(s: String) = LocalDate.parse(s)
    private fun check(start: String, r: Recurrence?, vararg expected: String) =
        assertEquals(expected.toList(), OccurrenceCalculator.occurrences(d(start), r).take(expected.size).map { it.toString() }.toList())
    private fun checkAll(start: String, r: Recurrence?, vararg expected: String) =
        assertEquals(expected.toList(), OccurrenceCalculator.occurrences(d(start), r).map { it.toString() }.toList())

    @Test fun single() {
        checkAll("2026-01-05", null, "2026-01-05")
        assertEquals(d("2026-01-05"), nextAfter(d("2026-01-05"), null, d("2026-01-04")))
        assertNull(nextAfter(d("2026-01-05"), null, d("2026-01-05")))
    }

    @Test fun day31DoesNotDrift() = check(
        "2026-01-31", Rule(MONTHLY), "2026-01-31", "2026-02-28", "2026-03-31", "2026-04-30", "2026-05-31",
    )

    @Test fun day31InLeapFebruary() = assertEquals(d("2028-02-29"), nextAfter(d("2026-01-31"), Rule(MONTHLY), d("2028-01-31")))

    @Test fun feb29Yearly() = check(
        "2024-02-29", Rule(YEARLY), "2024-02-29", "2025-02-28", "2026-02-28", "2027-02-28", "2028-02-29",
    )

    @Test fun centuryIsNotLeap() = assertEquals(d("2100-02-28"), nextAfter(d("2024-02-29"), Rule(YEARLY), d("2099-12-31")))

    @Test fun weeklyIntervalCountsFromMondayOfStartWeek() = check(
        // среда; понедельник стартовой недели уже прошёл, следующая неделя пропускается
        "2026-01-07", Rule(WEEKLY, 2, setOf(MONDAY, FRIDAY)), "2026-01-09", "2026-01-19", "2026-01-23", "2026-02-02",
    )

    @Test fun weeklyDefaultsToStartDay() = check("2026-01-07", Rule(WEEKLY), "2026-01-07", "2026-01-14")

    @Test fun weeklySundayBelongsToSameWeek() = check(
        "2026-01-05", Rule(WEEKLY, 2, setOf(SUNDAY)), "2026-01-11", "2026-01-25",
    )

    @Test fun nthWeekday() {
        check("2026-01-01", Rule(MONTHLY, monthlyMode = NthWeekday(2, TUESDAY)), "2026-01-13", "2026-02-10", "2026-03-10")
        check("2026-01-20", Rule(MONTHLY, monthlyMode = NthWeekday(2, TUESDAY)), "2026-02-10", "2026-03-10")
        check("2026-01-01", Rule(MONTHLY, monthlyMode = NthWeekday(-1, FRIDAY)), "2026-01-30", "2026-02-27", "2026-03-27")
        check("2026-02-01", Rule(MONTHLY, monthlyMode = NthWeekday(-1, SUNDAY)), "2026-02-22", "2026-03-29")
    }

    @Test fun countCountsRealOccurrences() {
        checkAll("2026-01-07", Rule(WEEKLY, 1, setOf(MONDAY, FRIDAY), end = Count(3)), "2026-01-09", "2026-01-12", "2026-01-16")
        checkAll("2026-01-20", Rule(MONTHLY, monthlyMode = NthWeekday(2, TUESDAY), end = Count(2)), "2026-02-10", "2026-03-10")
        checkAll("2026-01-31", Rule(MONTHLY, end = Count(2)), "2026-01-31", "2026-02-28")
        checkAll("2026-01-31", Rule(DAILY, end = Count(0)), "2026-01-31")
    }

    @Test fun untilIsInclusive() {
        checkAll("2026-01-01", Rule(DAILY, 2, end = Until(d("2026-01-05"))), "2026-01-01", "2026-01-03", "2026-01-05")
        checkAll("2026-01-01", Rule(DAILY, end = Until(d("2025-12-31"))))
    }

    @Test fun badIntervalIsOne() {
        check("2026-01-01", Rule(DAILY, 0), "2026-01-01", "2026-01-02")
        check("2026-01-01", Rule(DAILY, -5), "2026-01-01", "2026-01-02")
    }

    @Test fun datesAlwaysContainStartAndNothingEarlier() = checkAll(
        "2026-01-05", Recurrence.Dates(setOf(d("2026-03-01"), d("2026-01-10"), d("2025-01-01"))),
        "2026-01-05", "2026-01-10", "2026-03-01",
    )

    @Test fun farAndHugeValuesAreSafe() {
        assertEquals(d("9000-01-02"), nextAfter(d("1900-01-01"), Rule(DAILY), d("9000-01-01")))
        com.stickly.core.model.Frequency.entries.forEach { f ->
            checkAll("2026-01-01", Rule(f, Int.MAX_VALUE), "2026-01-01")
            assertEquals(d("2026-01-01"), lastOnOrBefore(d("2026-01-01"), Rule(f, Int.MAX_VALUE, end = Count(Int.MAX_VALUE)), d("9999-12-31")))
        }
    }

    @Test fun emptyRange() = assertEquals(emptyList(), between(d("2026-01-01"), Rule(DAILY), d("2026-02-02"), d("2026-02-01")))

    @Test fun allWeekDays() = check("2026-01-07", Rule(WEEKLY, 1, DayOfWeek.entries.toSet()), "2026-01-07", "2026-01-08")
}
