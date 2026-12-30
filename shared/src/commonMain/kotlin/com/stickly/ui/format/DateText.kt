package com.stickly.ui.format

import com.stickly.core.model.Place
import com.stickly.core.model.PlaceTrigger
import com.stickly.res.place_text_arrive
import com.stickly.res.place_text_leave
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.stickly.res.Res
import com.stickly.res.editor_days
import com.stickly.res.fmt_date_all_day
import com.stickly.res.fmt_date_time
import com.stickly.res.fmt_day_month_year
import com.stickly.res.fmt_day_title
import com.stickly.res.fmt_month_title
import com.stickly.res.fmt_months_genitive
import com.stickly.res.fmt_months_short
import com.stickly.res.fmt_months_title
import com.stickly.res.fmt_snoozed_date
import com.stickly.res.fmt_snoozed_time
import com.stickly.res.fmt_snoozed_tomorrow
import com.stickly.res.fmt_today
import com.stickly.res.fmt_tomorrow
import com.stickly.res.fmt_weekday_day_month
import com.stickly.res.fmt_weekdays_short
import com.stickly.res.fmt_yesterday
import com.stickly.res.recur_day_month
import com.stickly.res.rel_ago
import com.stickly.res.rel_hours
import com.stickly.res.rel_hours_minutes
import com.stickly.res.rel_in
import com.stickly.res.rel_minutes
import com.stickly.res.rel_now
import com.stickly.res.weekdays_full
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number
import org.jetbrains.compose.resources.StringArrayResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/** «Сегодня, 14:30» · «вт, 29 дек, 14:30» · «29 дек 2027, 14:30» · «Завтра, весь день». */
@Composable
fun occurrenceText(at: LocalDateTime, today: LocalDate, allDay: Boolean): String {
    val date = when (at.date.toEpochDays() - today.toEpochDays()) {
        0L -> stringResource(Res.string.fmt_today)
        1L -> stringResource(Res.string.fmt_tomorrow)
        -1L -> stringResource(Res.string.fmt_yesterday)
        else -> shortDate(at.date, today)
    }
    return if (allDay) stringResource(Res.string.fmt_date_all_day, date)
    else stringResource(Res.string.fmt_date_time, date, timeText(at.time))
}

/** «Отложено до 19:00» · «Отложено до завтра, 09:00» · «Отложено до вт, 29 дек, 14:30». */
@Composable
fun snoozedText(until: LocalDateTime, today: LocalDate): String {
    val time = timeText(until.time)
    return when (until.date.toEpochDays() - today.toEpochDays()) {
        0L -> stringResource(Res.string.fmt_snoozed_time, time)
        1L -> stringResource(Res.string.fmt_snoozed_tomorrow, time)
        else -> stringResource(Res.string.fmt_snoozed_date, shortDate(until.date, today), time)
    }
}

/** «5 мин», «5 ч 35 мин», «2 дня»: сколько минут, [minutes] >= 0. */
@Composable
private fun durationText(minutes: Long): String {
    val hours = (minutes / 60).toInt()
    val rest = (minutes % 60).toInt()
    return when {
        minutes >= 24 * 60 -> (hours / 24).let { pluralStringResource(Res.plurals.editor_days, it, it) }
        hours == 0 -> stringResource(Res.string.rel_minutes, rest)
        rest == 0 -> stringResource(Res.string.rel_hours, hours)
        else -> stringResource(Res.string.rel_hours_minutes, hours, rest)
    }
}

/** «5 ч 35 мин назад», «Через 20 мин», «Только что» — по местным часам, как и сами напоминания. */
/** «Магазин» или «Когда приду: Магазин». */
@Composable
fun placeText(place: Place?, trigger: PlaceTrigger?): String? = when (trigger) {
    null -> place?.name
    PlaceTrigger.ARRIVE -> place?.let { stringResource(Res.string.place_text_arrive, it.name) }
    PlaceTrigger.LEAVE -> place?.let { stringResource(Res.string.place_text_leave, it.name) }
}

@Composable
fun relativeText(at: LocalDateTime, now: LocalDateTime): String {
    fun LocalDateTime.minutes() = date.toEpochDays() * 24 * 60 + hour * 60 + minute
    val passed = now.minutes() - at.minutes()
    return when {
        passed == 0L -> stringResource(Res.string.rel_now)
        passed > 0 -> stringResource(Res.string.rel_ago, durationText(passed))
        else -> stringResource(Res.string.rel_in, durationText(-passed))
    }
}

/** «29 декабря, вторник». */
@Composable
fun dayTitle(date: LocalDate): String = stringResource(
    Res.string.fmt_day_title,
    date.day.toString(),
    item(Res.array.fmt_months_genitive, date.month.number - 1),
    item(Res.array.weekdays_full, date.dayOfWeek.isoDayNumber - 1),
)

/** То же, что [dayTitle], но для вызова вне композиции: описание каждого дня сетки месяца. */
@Composable
fun rememberDayTitles(): (LocalDate) -> String {
    val months = stringArrayResource(Res.array.fmt_months_genitive)
    val days = stringArrayResource(Res.array.weekdays_full)
    val template = stringResource(Res.string.fmt_day_title)
    return remember(months, days, template) {
        { date: LocalDate ->
            template.replace("%1\$s", date.day.toString())
                .replace("%2\$s", months.getOrElse(date.month.number - 1) { "" })
                .replace("%3\$s", days.getOrElse(date.dayOfWeek.isoDayNumber - 1) { "" })
        }
    }
}

/** «пн». */
@Composable
fun weekdayShort(date: LocalDate): String = item(Res.array.fmt_weekdays_short, date.dayOfWeek.isoDayNumber - 1)

/** «вт, 29 дек», в другом году — «29 дек 2027». */
@Composable
fun shortDate(date: LocalDate, today: LocalDate): String {
    val day = date.day.toString()
    val month = item(Res.array.fmt_months_short, date.month.number - 1)
    return if (date.year == today.year) {
        stringResource(Res.string.fmt_weekday_day_month, weekdayShort(date), day, month)
    } else {
        stringResource(Res.string.fmt_day_month_year, day, month, date.year.toString())
    }
}

/** «09:05». */
fun timeText(time: LocalTime): String =
    time.hour.toString().padStart(2, '0') + ":" + time.minute.toString().padStart(2, '0')

/** «Декабрь 2026». */
@Composable
fun monthTitle(year: Int, month: Month): String =
    stringResource(Res.string.fmt_month_title, item(Res.array.fmt_months_title, month.number - 1), year.toString())

/** Пусто, пока ресурсы ещё загружаются (бывает не на Android). */
@Composable
private fun item(array: StringArrayResource, index: Int): String = stringArrayResource(array).getOrElse(index) { "" }

/** «29 дек»: под временем на шкале. */
@Composable
fun dayMonth(date: LocalDate): String =
    stringResource(Res.string.recur_day_month, date.day, item(Res.array.fmt_months_short, date.month.number - 1))
