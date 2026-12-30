package com.stickly.core

import com.stickly.core.model.Frequency
import com.stickly.core.model.MonthlyMode
import com.stickly.core.model.Recurrence
import com.stickly.core.model.RecurrenceEnd
import com.stickly.core.model.Season
import com.stickly.core.recurrence.OccurrenceCalculator
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number
import kotlinx.datetime.plus

/** Сверка с независимым наивным перебором: каждый день от начала проверяется по определению правила. */
class OccurrencePropertyTest {
    @Test fun matchesDayByDayScan() {
        val random = Random(20260105)
        repeat(4000) { n ->
            val start = LocalDate(random.nextInt(2019, 2029), 1, 1).plus(random.nextInt(366), DateTimeUnit.DAY)
                .let { if (n % 10 == 0) LocalDate(it.year, 1, 31) else if (n % 10 == 1) LocalDate(2024, 2, 29) else it }
            val horizon = start.plus(random.nextInt(100, 2500), DateTimeUnit.DAY)
            val rule = randomRule(random, start)
            val expected = naive(start, rule, horizon)
            val label = "#$n $start $rule"

            assertEquals(expected, OccurrenceCalculator.between(start, rule, start, horizon), label)
            repeat(5) {
                val a = start.plus(random.nextInt(-40, 2500), DateTimeUnit.DAY)
                val b = a.plus(random.nextInt(0, 400), DateTimeUnit.DAY)
                if (b <= horizon) assertEquals(expected.filter { it in a..b }, OccurrenceCalculator.between(start, rule, a, b), "$label $a..$b")
                val next = OccurrenceCalculator.nextAfter(start, rule, a)
                assertEquals(expected.firstOrNull { it > a }, next?.takeIf { it <= horizon }, "$label after $a")
                if (a <= horizon) {
                    assertEquals(expected.lastOrNull { it <= a }, OccurrenceCalculator.lastOnOrBefore(start, rule, a), "$label before $a")
                }
            }
        }
    }

    private fun randomRule(random: Random, start: LocalDate) = Recurrence.Rule(
        frequency = Frequency.entries.random(random),
        interval = if (random.nextInt(20) == 0) 0 else random.nextInt(1, 6),
        weekDays = DayOfWeek.entries.filter { random.nextInt(3) == 0 }.toSet(),
        monthlyMode = if (random.nextBoolean()) MonthlyMode.DayOfMonth
        else MonthlyMode.NthWeekday(listOf(1, 2, 3, 4, -1).random(random), DayOfWeek.entries.random(random)),
        end = when (random.nextInt(3)) {
            0 -> RecurrenceEnd.Never
            1 -> RecurrenceEnd.Until(start.plus(random.nextInt(0, 1500), DateTimeUnit.DAY))
            else -> RecurrenceEnd.Count(random.nextInt(1, 60))
        },
        season = if (random.nextInt(3) > 0) null else season(random),
    )

    private fun naive(start: LocalDate, rule: Recurrence.Rule, horizon: LocalDate): List<LocalDate> {
        val result = mutableListOf<LocalDate>()
        val end = rule.end
        val step = maxOf(rule.interval, 1)
        var days = 0
        var date = start
        while (date <= horizon) {
            if (end is RecurrenceEnd.Until && date > end.date) break
            if (end is RecurrenceEnd.Count && result.size == end.times) break
            if (rule.season?.let { inSeason(it, date) } != false && matches(start, rule, step, date, days)) result += date
            date = date.plus(1, DateTimeUnit.DAY)
            days++
        }
        return result
    }

    private fun season(random: Random): Season {
        val (from, to) = random.nextInt(1, 13) to random.nextInt(1, 13)
        return if (random.nextBoolean()) Season(from, to)
        else Season(from, to, random.nextInt(1, Season.daysIn(from) + 1), random.nextInt(1, Season.daysIn(to) + 1))
    }

    /** По определению: идём по дням високосного года от первой границы по кругу, пока не встретим последнюю. */
    private fun inSeason(season: Season, date: LocalDate): Boolean {
        var day = LocalDate(2024, season.from, season.fromDay)
        while (day.month != date.month || day.day != date.day) {
            if (day.month.number == season.to && day.day == season.toDay) return false
            day = day.plus(1, DateTimeUnit.DAY).let { if (it.year == 2025) LocalDate(2024, 1, 1) else it }
        }
        return true
    }

    private fun matches(start: LocalDate, rule: Recurrence.Rule, step: Int, date: LocalDate, days: Int): Boolean {
        fun lastOfMonth() = date.plus(1, DateTimeUnit.DAY).day == 1
        return when (rule.frequency) {
            Frequency.DAILY -> days % step == 0
            Frequency.WEEKLY -> (days + start.dayOfWeek.isoDayNumber - 1) / 7 % step == 0 &&
                date.dayOfWeek in rule.weekDays.ifEmpty { setOf(start.dayOfWeek) }
            Frequency.MONTHLY -> ((date.year - start.year) * 12 + date.month.number - start.month.number) % step == 0 &&
                when (val m = rule.monthlyMode) {
                    MonthlyMode.DayOfMonth -> date.day == start.day || date.day < start.day && lastOfMonth()
                    is MonthlyMode.NthWeekday -> date.dayOfWeek == m.dayOfWeek &&
                        if (m.ordinal == -1) date.plus(7, DateTimeUnit.DAY).month != date.month
                        else date.day in (m.ordinal * 7 - 6)..(m.ordinal * 7)
                }
            Frequency.YEARLY -> (date.year - start.year) % step == 0 && date.month == start.month &&
                (date.day == start.day || date.day < start.day && lastOfMonth())
        }
    }
}
