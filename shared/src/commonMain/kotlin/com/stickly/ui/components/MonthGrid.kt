package com.stickly.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stickly.core.model.ReminderColor
import com.stickly.res.Res
import com.stickly.res.action_next_month
import com.stickly.res.action_prev_month
import com.stickly.res.action_today
import com.stickly.res.weekdays_short
import com.stickly.ui.theme.SticklyShapes
import com.stickly.ui.theme.SticklySizes
import com.stickly.ui.theme.SticklyTheme
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/** Метка в ячейке дня. [title] виден только в [MonthGridStyle.TITLES]. */
data class DayMark(val color: ReminderColor, val title: String = "", val done: Boolean = false)

enum class MonthGridStyle {
    /** Только числа: выбор даты в редакторе. Ячейка от 48dp. */
    PICKER,
    /** Тонкие полоски: сетка над списком дня. Ячейка от 60dp. */
    BARS,
    /** Полоски с названиями: сетка на весь экран. Ячейка от 92dp. */
    TITLES,
}

/**
 * Сетка месяца, неделя с понедельника.
 *
 * @param month любой день нужного месяца.
 * @param selected выбранные дни: один — просмотр, несколько — повтор «Выбранные даты».
 * @param marks метки дня в порядке показа; видно три, остальное — «+N».
 * @param dayDescription полный текст для TalkBack: «26 декабря, суббота, сегодня, 2 напоминания».
 * @param fixedWeeks всегда 6 недель — чтобы высота не прыгала в пейджере.
 */
@Composable
fun MonthGrid(
    month: LocalDate,
    today: LocalDate,
    selected: Set<LocalDate>,
    onDayClick: (LocalDate) -> Unit,
    dayDescription: (LocalDate) -> String,
    modifier: Modifier = Modifier,
    marks: (LocalDate) -> List<DayMark> = { emptyList() },
    style: MonthGridStyle = MonthGridStyle.BARS,
    fixedWeeks: Boolean = false,
    isEnabled: (LocalDate) -> Boolean = { true },
) {
    val first = remember(month.year, month.month) { LocalDate(month.year, month.month, 1) }
    val start = remember(first) { first.minus(first.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY) }
    val weeks = remember(first, fixedWeeks) {
        val days = first.dayOfWeek.isoDayNumber - 1 + first.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY).day
        if (fixedWeeks) 6 else (days + 6) / 7
    }
    val names = stringArrayResource(Res.array.weekdays_short)
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp).clearAndSetSemantics {}) {
            names.forEach {
                Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 1, softWrap = false)
            }
        }
        repeat(weeks) { week ->
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { d ->
                    val date = start.plus(week * 7 + d, DateTimeUnit.DAY)
                    DayCell(
                        date, inMonth = date.month == first.month && date.year == first.year, isToday = date == today,
                        isSelected = date in selected, enabled = isEnabled(date), marks = marks(date), style = style,
                        description = dayDescription(date), onClick = { onDayClick(date) }, modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate, inMonth: Boolean, isToday: Boolean, isSelected: Boolean, enabled: Boolean,
    marks: List<DayMark>, style: MonthGridStyle, description: String, onClick: () -> Unit, modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val density = LocalDensity.current
    val number = with(density) { maxOf(30.dp, type.labelLarge.lineHeight.toDp() + 6.dp) }
    val strip = with(density) { type.labelSmall.lineHeight.toDp() + 2.dp }
    val height = when (style) {
        MonthGridStyle.PICKER -> maxOf(SticklySizes.touch, number + 10.dp)
        MonthGridStyle.BARS -> number + 30.dp
        MonthGridStyle.TITLES -> number + strip * 4 + 12.dp
    }
    Column(
        modifier.height(height).padding(1.dp).clip(SticklyShapes.inner)
            .background(if (isSelected) scheme.primaryContainer else Color.Transparent)
            .then(if (isSelected) Modifier.border(1.5.dp, scheme.primary, SticklyShapes.inner) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = description; this.selected = isSelected }
            .padding(top = if (style == MonthGridStyle.PICKER) (height - 2.dp - number) / 2 else 2.dp)
            // В выборе даты соседний месяц доступен: он спокойнее, но не «погашен», как недоступные дни.
            .alpha(when { !enabled -> 0.38f; inMonth || style == MonthGridStyle.PICKER -> 1f; else -> 0.6f }),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(number).clip(SticklyShapes.pill).background(if (isToday) scheme.primary else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                date.day.toString(), style = type.labelLarge, maxLines = 1, softWrap = false,
                color = when { isToday -> scheme.onPrimary; isSelected -> scheme.onPrimaryContainer; !inMonth -> scheme.onSurfaceVariant; else -> scheme.onSurface },
            )
        }
        Spacer(Modifier.height(2.dp))
        val shown = marks.take(MAX_MARKS)
        val rest = marks.size - shown.size
        Column(Modifier.fillMaxWidth().padding(horizontal = if (style == MonthGridStyle.BARS) 9.dp else 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            shown.forEach { mark ->
                val label = SticklyTheme.colors.label(mark.color)
                if (style == MonthGridStyle.BARS) {
                    Box(Modifier.fillMaxWidth().height(4.dp).alpha(if (mark.done) 0.35f else 1f).clip(SticklyShapes.pill).background(label.accent))
                } else {
                    Text(
                        mark.title,
                        Modifier.fillMaxWidth().height(strip).clip(RoundedCornerShape(4.dp))
                            .background(if (mark.done) Color.Transparent else label.container).padding(horizontal = 3.dp, vertical = 1.dp),
                        style = type.labelSmall, color = if (mark.done) scheme.onSurfaceVariant else label.onContainer,
                        textDecoration = if (mark.done) TextDecoration.LineThrough else null,
                        maxLines = 1, softWrap = false, overflow = TextOverflow.Clip,
                    )
                }
            }
        }
        if (rest > 0) {
            if (style == MonthGridStyle.TITLES) {
                Text("+$rest", style = type.labelSmall, color = scheme.onSurfaceVariant)
            } else {
                Box(Modifier.padding(top = 2.dp).size(4.dp).clip(SticklyShapes.pill).background(scheme.onSurfaceVariant))
            }
        }
    }
}

private const val MAX_MARKS = 3

/** «Декабрь 2026» + стрелки. [onToday] показывает кнопку «Сегодня»; null — скрыта. */
@Composable
fun MonthHeader(
    title: String,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    onTitleClick: (() -> Unit)? = null,
    onToday: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.weight(1f).heightIn(min = SticklySizes.touch).clip(SticklyShapes.inner)
                .then(if (onTitleClick != null) Modifier.clickable(role = Role.Button, onClick = onTitleClick) else Modifier)
                .padding(horizontal = 12.dp).semantics { heading() },
            contentAlignment = Alignment.CenterStart,
        ) {
            val base = MaterialTheme.typography.titleLarge
            BasicText(
                title, style = base.copy(color = scheme.onSurface), maxLines = 1, overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = base.fontSize, stepSize = 1.sp),
            )
        }
        if (onToday != null) SticklyButton(stringResource(Res.string.action_today), onToday, style = SticklyButtonStyle.TEXT)
        IconButton(onPrevious, Modifier.size(SticklySizes.touch)) {
            Icon(Icons.Rounded.ChevronLeft, stringResource(Res.string.action_prev_month), tint = scheme.onSurface)
        }
        IconButton(onNext, Modifier.size(SticklySizes.touch)) {
            Icon(Icons.Rounded.ChevronRight, stringResource(Res.string.action_next_month), tint = scheme.onSurface)
        }
    }
}
