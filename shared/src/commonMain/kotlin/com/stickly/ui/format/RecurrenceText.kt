package com.stickly.ui.format

import androidx.compose.runtime.Composable
import com.stickly.core.model.Frequency
import com.stickly.core.model.MonthlyMode
import com.stickly.core.model.Recurrence
import com.stickly.core.model.RecurrenceEnd
import com.stickly.core.model.Season
import com.stickly.res.Res
import com.stickly.res.fmt_months_genitive
import com.stickly.res.fmt_months_plain
import com.stickly.res.fmt_weekdays_short
import com.stickly.res.recur_daily
import com.stickly.res.recur_dates
import com.stickly.res.recur_day_month
import com.stickly.res.recur_day_of_month
import com.stickly.res.recur_every_days
import com.stickly.res.recur_every_months
import com.stickly.res.recur_every_weeks
import com.stickly.res.recur_every_years
import com.stickly.res.recur_joined
import com.stickly.res.recur_monthly
import com.stickly.res.recur_nth_weekday
import com.stickly.res.recur_on_weekdays
import com.stickly.res.recur_season
import com.stickly.res.recur_season_days
import com.stickly.res.recur_season_one
import com.stickly.res.recur_times
import com.stickly.res.recur_until
import com.stickly.res.recur_until_year
import com.stickly.res.recur_weekly
import com.stickly.res.recur_workdays
import com.stickly.res.recur_yearly
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

private val WORKDAYS = DayOfWeek.entries.filter { it.isoDayNumber <= 5 }.toSet()

/** Повтор словами: «Каждые 2 недели: пн, чт, до 1 мая». [start] — дата начала напоминания. */
@Composable
fun recurrenceText(recurrence: Recurrence, start: LocalDate): String = when (recurrence) {
    is Recurrence.Dates -> stringResource(Res.string.recur_dates, (recurrence.dates + start).size)
    is Recurrence.Rule -> withEnd(withSeason(ruleText(recurrence, start), recurrence.season), recurrence.end, start)
}

@Composable
private fun ruleText(rule: Recurrence.Rule, start: LocalDate): String {
    val every = everyText(rule.frequency, rule.interval.coerceAtLeast(1))
    return when (rule.frequency) {
        Frequency.DAILY -> every
        Frequency.WEEKLY -> {
            val days = rule.weekDays.ifEmpty { setOf(start.dayOfWeek) }
            val names = stringArrayResource(Res.array.fmt_weekdays_short)
            when {
                rule.interval <= 1 && days == WORKDAYS -> stringResource(Res.string.recur_workdays)
                rule.interval <= 1 && days.size == 7 -> stringResource(Res.string.recur_daily)
                else -> {
                    val list = days.sorted().joinToString(", ") { names.getOrElse(it.isoDayNumber - 1) { "" } }
                    stringResource(Res.string.recur_on_weekdays, every, list)
                }
            }
        }
        Frequency.MONTHLY -> stringResource(Res.string.recur_joined, every, monthlyText(rule.monthlyMode, start))
        Frequency.YEARLY -> stringResource(
            Res.string.recur_joined, every, stringResource(Res.string.recur_day_month, start.day, monthGenitive(start)),
        )
    }
}

/** «Каждый день», «Каждые 2 недели». */
@Composable
internal fun everyText(frequency: Frequency, interval: Int): String =
    if (interval == 1) stringResource(
        when (frequency) {
            Frequency.DAILY -> Res.string.recur_daily
            Frequency.WEEKLY -> Res.string.recur_weekly
            Frequency.MONTHLY -> Res.string.recur_monthly
            Frequency.YEARLY -> Res.string.recur_yearly
        },
    ) else pluralStringResource(
        when (frequency) {
            Frequency.DAILY -> Res.plurals.recur_every_days
            Frequency.WEEKLY -> Res.plurals.recur_every_weeks
            Frequency.MONTHLY -> Res.plurals.recur_every_months
            Frequency.YEARLY -> Res.plurals.recur_every_years
        },
        interval, interval,
    )

@Composable
private fun monthlyText(mode: MonthlyMode, start: LocalDate): String = when (mode) {
    MonthlyMode.DayOfMonth -> stringResource(Res.string.recur_day_of_month, start.day)
    is MonthlyMode.NthWeekday -> nthWeekdayText(mode)
}

/** «второй вторник», «последняя пятница». */
@Composable
internal fun nthWeekdayText(mode: MonthlyMode.NthWeekday): String {
    val row = if (mode.ordinal in 1..4) mode.ordinal - 1 else 4
    return stringArrayResource(Res.array.recur_nth_weekday).getOrElse(row * 7 + mode.dayOfWeek.isoDayNumber - 1) { "" }
}

@Composable
private fun monthGenitive(date: LocalDate): String =
    stringArrayResource(Res.array.fmt_months_genitive).getOrElse(date.month.number - 1) { "" }

/** «…, с сентября по апрель». */
@Composable
private fun withSeason(text: String, season: Season?): String {
    if (season == null) return text
    if (!season.wholeMonths) {
        val names = stringArrayResource(Res.array.fmt_months_genitive)
        val days = stringResource(
            Res.string.recur_season_days, season.fromDay, names.getOrElse(season.from - 1) { "" }, season.toDay, names.getOrElse(season.to - 1) { "" },
        )
        return stringResource(Res.string.recur_joined, text, days)
    }
    val plain = stringArrayResource(Res.array.fmt_months_plain)
    val to = plain.getOrElse(season.to - 1) { "" }
    val from = stringArrayResource(Res.array.fmt_months_genitive).getOrElse(season.from - 1) { "" }
    return stringResource(
        Res.string.recur_joined, text,
        if (season.from == season.to) stringResource(Res.string.recur_season_one, to) else stringResource(Res.string.recur_season, from, to),
    )
}

@Composable
private fun withEnd(text: String, end: RecurrenceEnd, start: LocalDate): String = when (end) {
    RecurrenceEnd.Never -> text
    is RecurrenceEnd.Count -> {
        val times = end.times.coerceAtLeast(1)
        stringResource(Res.string.recur_joined, text, pluralStringResource(Res.plurals.recur_times, times, times))
    }
    is RecurrenceEnd.Until -> {
        val day = end.date
        stringResource(
            Res.string.recur_joined, text,
            if (day.year == start.year) stringResource(Res.string.recur_until, day.day, monthGenitive(day))
            else stringResource(Res.string.recur_until_year, day.day, monthGenitive(day), day.year),
        )
    }
}
