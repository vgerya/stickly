package com.stickly.ui.snooze

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.stickly.core.engine.SnoozePreset
import com.stickly.res.Res
import com.stickly.res.action_back
import com.stickly.res.action_snooze
import com.stickly.res.fmt_date_time
import com.stickly.res.snooze_custom
import com.stickly.res.snooze_date
import com.stickly.res.snooze_evening
import com.stickly.res.snooze_hour_1
import com.stickly.res.snooze_hour_3
import com.stickly.res.snooze_min_10
import com.stickly.res.snooze_min_30
import com.stickly.res.snooze_monday
import com.stickly.res.snooze_past
import com.stickly.res.snooze_repeat_note
import com.stickly.res.snooze_time
import com.stickly.res.snooze_title
import com.stickly.res.snooze_tomorrow
import com.stickly.ui.components.AdaptiveButtonRow
import com.stickly.ui.components.MonthGrid
import com.stickly.ui.components.MonthHeader
import com.stickly.ui.components.SettingRow
import com.stickly.ui.components.SticklyBottomSheet
import com.stickly.ui.components.SticklyButton
import com.stickly.ui.components.SticklyButtonStyle
import com.stickly.ui.components.TimeWheelPicker
import com.stickly.ui.format.monthTitle
import com.stickly.ui.format.rememberDayTitles
import com.stickly.ui.format.shortDate
import com.stickly.ui.format.timeText
import com.stickly.ui.format.weekdayShort
import com.stickly.ui.rememberSheetCloser
import com.stickly.ui.theme.SticklySpacing
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/** Лист «Отложить»: быстрые варианты и «Другое время» в том же листе. */
@Composable
fun SnoozeSheet(
    title: String,
    repeating: Boolean,
    now: () -> Instant,
    zone: TimeZone,
    onDismiss: () -> Unit,
    onSnooze: (Instant) -> Unit,
) {
    // Время в строках не застывает, пока лист открыт.
    val shownNow by produceState(now(), zone) {
        while (true) {
            value = now()
            delay(60_000 - value.toEpochMilliseconds().mod(60_000L))
        }
    }
    var custom by rememberSaveable { mutableStateOf(false) }
    val closer = rememberSheetCloser(onDismiss)
    SticklyBottomSheet(
        stringResource(Res.string.snooze_title), onDismiss,
        subtitle = if (repeating) title + "\n" + stringResource(Res.string.snooze_repeat_note) else title,
        sheetState = closer.state,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = SticklySpacing.m)) {
            if (custom) {
                CustomTime(shownNow, zone, now, { custom = false }) { until -> closer.close { onSnooze(until) } }
            } else {
                Presets(shownNow, zone, { custom = true }) { preset ->
                    // Отсчитываем от нажатия, а не от открытия листа.
                    preset.resolve(now(), zone)?.let { until -> closer.close { onSnooze(until) } }
                }
            }
        }
    }
}

@Composable
private fun Presets(now: Instant, zone: TimeZone, onCustom: () -> Unit, onPick: (SnoozePreset) -> Unit) {
    val options = remember(now, zone) { snoozeOptions(now, zone) }
    options.forEach { (preset, at) ->
        val time = timeText(at.time)
        SettingRow(
            stringResource(
                when (preset) {
                    SnoozePreset.MIN_10 -> Res.string.snooze_min_10
                    SnoozePreset.MIN_30 -> Res.string.snooze_min_30
                    SnoozePreset.HOUR_1 -> Res.string.snooze_hour_1
                    SnoozePreset.HOUR_3 -> Res.string.snooze_hour_3
                    SnoozePreset.THIS_EVENING -> Res.string.snooze_evening
                    SnoozePreset.TOMORROW_MORNING -> Res.string.snooze_tomorrow
                    SnoozePreset.NEXT_MONDAY -> Res.string.snooze_monday
                },
            ),
            icon = when (preset) {
                SnoozePreset.MIN_10, SnoozePreset.MIN_30 -> Icons.Rounded.Timer
                SnoozePreset.HOUR_1, SnoozePreset.HOUR_3 -> Icons.Rounded.Schedule
                SnoozePreset.THIS_EVENING -> Icons.Rounded.WbTwilight
                SnoozePreset.TOMORROW_MORNING -> Icons.Rounded.WbSunny
                SnoozePreset.NEXT_MONDAY -> Icons.Rounded.DateRange
            },
            value = if (preset == SnoozePreset.NEXT_MONDAY) stringResource(Res.string.fmt_date_time, weekdayShort(at.date), time) else time,
            onClick = { onPick(preset) },
        )
    }
    SettingRow(stringResource(Res.string.snooze_custom), icon = Icons.Rounded.EditCalendar, onClick = onCustom)
}

/** Доступные варианты с итоговым временем. В воскресенье «В понедельник» совпадает с «Завтра утром» — не повторяем. */
internal fun snoozeOptions(now: Instant, zone: TimeZone): List<Pair<SnoozePreset, LocalDateTime>> {
    val tomorrow = SnoozePreset.TOMORROW_MORNING.resolve(now, zone)
    return SnoozePreset.entries.mapNotNull { preset ->
        val until = preset.resolve(now, zone) ?: return@mapNotNull null
        if (preset == SnoozePreset.NEXT_MONDAY && until == tomorrow) null else preset to until.toLocalDateTime(zone)
    }
}

/** Через час, вверх до 5 минут. */
internal fun defaultCustomTime(now: Instant, zone: TimeZone): LocalDateTime {
    val step = 5.minutes.inWholeMilliseconds
    val target = (now + 1.hours).toEpochMilliseconds()
    return Instant.fromEpochMilliseconds((target + step - 1) / step * step).toLocalDateTime(zone)
}

private enum class Expanded { DATE, TIME }

@Composable
private fun CustomTime(shownNow: Instant, zone: TimeZone, now: () -> Instant, onBack: () -> Unit, onPick: (Instant) -> Unit) {
    val initial = remember { defaultCustomTime(shownNow, zone) }
    var epochDay by rememberSaveable { mutableLongStateOf(initial.date.toEpochDays()) }
    var minuteOfDay by rememberSaveable { mutableIntStateOf(initial.hour * 60 + initial.minute) }
    var expanded by rememberSaveable { mutableStateOf<Expanded?>(Expanded.TIME) }
    val date = LocalDate.fromEpochDays(epochDay)
    val time = LocalTime(minuteOfDay / 60, minuteOfDay % 60)
    val today = shownNow.toLocalDateTime(zone).date
    val until = date.atTime(time).toInstant(zone)
    val valid = until > shownNow

    SettingRow(
        stringResource(Res.string.snooze_date), icon = Icons.Rounded.CalendarToday, value = shortDate(date, today),
        onClick = { expanded = if (expanded == Expanded.DATE) null else Expanded.DATE }, expanded = expanded == Expanded.DATE,
        expandedContent = { DatePicker(date, today) { epochDay = it.toEpochDays() } },
    )
    SettingRow(
        stringResource(Res.string.snooze_time), icon = Icons.Rounded.Schedule, value = timeText(time),
        onClick = { expanded = if (expanded == Expanded.TIME) null else Expanded.TIME }, expanded = expanded == Expanded.TIME,
        expandedContent = { TimeWheelPicker(time, { minuteOfDay = it.hour * 60 + it.minute }) },
    )
    if (!valid) Text(
        stringResource(Res.string.snooze_past),
        Modifier.padding(horizontal = SticklySpacing.island, vertical = SticklySpacing.s),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
    )
    AdaptiveButtonRow(Modifier.padding(start = SticklySpacing.island, end = SticklySpacing.island, top = SticklySpacing.m)) {
        SticklyButton(stringResource(Res.string.action_back), onBack, style = SticklyButtonStyle.SECONDARY)
        SticklyButton(stringResource(Res.string.action_snooze), { if (until > now()) onPick(until) }, enabled = valid)
    }
}

@Composable
private fun DatePicker(date: LocalDate, today: LocalDate, onPick: (LocalDate) -> Unit) {
    var shown by rememberSaveable { mutableLongStateOf(LocalDate(date.year, date.month, 1).toEpochDays()) }
    val month = LocalDate.fromEpochDays(shown)
    val titles = rememberDayTitles()
    fun shift(months: Int) { shown = month.plus(months, DateTimeUnit.MONTH).toEpochDays() }
    MonthHeader(monthTitle(month.year, month.month), { shift(-1) }, { shift(1) })
    MonthGrid(
        month, today, setOf(date),
        onDayClick = { onPick(it); shown = LocalDate(it.year, it.month, 1).toEpochDays() },
        dayDescription = titles, isEnabled = { it >= today },
    )
}
