package com.stickly.ui.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.stickly.res.Res
import com.stickly.res.calendar_day_count
import com.stickly.res.calendar_day_none
import com.stickly.res.calendar_day_today
import com.stickly.res.calendar_next_year
import com.stickly.res.calendar_prev_year
import com.stickly.res.fmt_months_genitive
import com.stickly.res.fmt_months_title
import com.stickly.res.weekdays_full
import com.stickly.ui.components.ChipGroup
import com.stickly.ui.components.DayMark
import com.stickly.ui.components.MonthGrid
import com.stickly.ui.components.MonthGridStyle
import com.stickly.ui.components.MonthHeader
import com.stickly.ui.format.monthTitle
import com.stickly.ui.theme.SticklySizes
import com.stickly.ui.theme.SticklySpacing
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

private const val FIRST_YEAR = 1900
private const val LAST_YEAR = 2199
private const val PAGES = (LAST_YEAR - FIRST_YEAR + 1) * 12

private fun pageOf(date: LocalDate): Int = ((date.year - FIRST_YEAR) * 12 + date.month.number - 1).coerceIn(0, PAGES - 1)

/** Первый день месяца на странице [page]. */
private fun monthOf(page: Int) = LocalDate(FIRST_YEAR + page / 12, page % 12 + 1, 1)

/** Какой месяц показан. Переживает поворот. */
@Stable
class MonthPagerState internal constructor(internal val pager: PagerState) {
    /** Первое число показанного месяца. */
    val month: LocalDate get() = monthOf(pager.currentPage)

    /** То же, но не меняется, пока страница не остановилась. */
    val settledMonth: LocalDate get() = monthOf(pager.settledPage)

    /** Месяц, к которому идёт прокрутка: быстрые нажатия на стрелку не теряются. */
    internal val targetPage: Int get() = pager.targetPage

    fun shows(date: LocalDate): Boolean = pageOf(date) == targetPage

    suspend fun show(date: LocalDate) = showPage(pageOf(date))

    internal suspend fun showPage(page: Int) {
        val target = page.coerceIn(0, PAGES - 1)
        if (abs(target - pager.currentPage) > 1) pager.scrollToPage(target) else pager.animateScrollToPage(target)
    }
}

@Composable
fun rememberMonthPagerState(initial: LocalDate): MonthPagerState {
    val pager = rememberPagerState(pageOf(initial)) { PAGES }
    return remember(pager) { MonthPagerState(pager) }
}

/** Все дни, которые видны на странице месяца: шесть недель с понедельника. */
fun visibleDays(month: LocalDate): ClosedRange<LocalDate> {
    val first = LocalDate(month.year, month.month, 1)
    val start = first.minus(first.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)
    return start..start.plus(41, DateTimeUnit.DAY)
}

/**
 * Месяц с заголовком, стрелками и листанием.
 *
 * @param marks метки по дням для месяца, показанного на странице; null — описание дня без числа напоминаний.
 * @param onToday кнопка «Сегодня»; null — скрыта.
 */
@Composable
fun MonthCalendar(
    state: MonthPagerState,
    today: LocalDate,
    selected: Set<LocalDate>,
    onDayClick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    style: MonthGridStyle = MonthGridStyle.BARS,
    marks: (@Composable (month: LocalDate) -> Map<LocalDate, List<DayMark>>)? = null,
    isEnabled: (LocalDate) -> Boolean = { true },
    onTitleClick: (() -> Unit)? = null,
    onToday: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    Column(modifier) {
        MonthHeader(
            monthTitle(state.month.year, state.month.month),
            onPrevious = { scope.launch { state.showPage(state.targetPage - 1) } },
            onNext = { scope.launch { state.showPage(state.targetPage + 1) } },
            onTitleClick = onTitleClick,
            onToday = onToday,
        )
        HorizontalPager(state.pager, verticalAlignment = Alignment.Top, key = { it }) { page ->
            val month = monthOf(page)
            val byDay = marks?.invoke(month)
            MonthGrid(
                month = month, today = today, selected = selected, onDayClick = onDayClick,
                dayDescription = dayDescriptions(today, byDay?.mapValues { it.value.size }),
                marks = { byDay?.get(it).orEmpty() },
                style = style, fixedWeeks = true, isEnabled = isEnabled,
            )
        }
    }
}

/** «26 декабря, суббота, сегодня, 2 напоминания». [counts] = null — без числа напоминаний. */
@Composable
private fun dayDescriptions(today: LocalDate, counts: Map<LocalDate, Int>?): (LocalDate) -> String {
    val months = stringArrayResource(Res.array.fmt_months_genitive)
    val weekdays = stringArrayResource(Res.array.weekdays_full)
    val todayText = stringResource(Res.string.calendar_day_today)
    val none = stringResource(Res.string.calendar_day_none)
    val texts = counts?.values.orEmpty().distinct().associateWith { pluralStringResource(Res.plurals.calendar_day_count, it, it) }
    return { date ->
        listOfNotNull(
            "${date.day} ${months.getOrElse(date.month.number - 1) { "" }}",
            weekdays.getOrElse(date.dayOfWeek.isoDayNumber - 1) { "" },
            todayText.takeIf { date == today },
            if (counts == null) null else texts[counts[date]] ?: none,
        ).joinToString(", ")
    }
}

/** Быстрый переход: год между стрелками и двенадцать месяцев. */
@Composable
fun MonthChooser(current: LocalDate, onChoose: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    var year by rememberSaveable { mutableIntStateOf(current.year) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(SticklySpacing.m)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            YearButton({ year-- }, year > FIRST_YEAR) { Icon(Icons.Rounded.ChevronLeft, stringResource(Res.string.calendar_prev_year)) }
            Text(
                year.toString(), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center,
            )
            YearButton({ year++ }, year < LAST_YEAR) { Icon(Icons.Rounded.ChevronRight, stringResource(Res.string.calendar_next_year)) }
        }
        ChipGroup(
            stringArrayResource(Res.array.fmt_months_title),
            selectedIndex = if (year == current.year) current.month.number - 1 else -1,
            onSelect = { onChoose(LocalDate(year, it + 1, 1)) },
        )
    }
}

@Composable
private fun YearButton(onClick: () -> Unit, enabled: Boolean, icon: @Composable () -> Unit) {
    IconButton(onClick, Modifier.size(SticklySizes.touch), enabled = enabled, content = icon)
}
