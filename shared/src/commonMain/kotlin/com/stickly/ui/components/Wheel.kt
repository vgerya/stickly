package com.stickly.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stickly.core.model.Season
import com.stickly.res.Res
import com.stickly.res.fmt_months_genitive
import com.stickly.res.fmt_months_title
import com.stickly.res.recur_day_month
import com.stickly.res.season_day
import com.stickly.res.season_from
import com.stickly.res.season_month
import com.stickly.res.season_to
import com.stickly.res.time_range_hint
import com.stickly.res.wheel_hours
import com.stickly.res.wheel_minutes
import com.stickly.res.wheel_type
import com.stickly.ui.theme.SticklyShapes
import com.stickly.ui.theme.SticklyTheme
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalTime
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/**
 * Время 24ч двумя колёсами. [onTimeChange] вызывается на каждом делении, поэтому «Сохранить»
 * во время прокрутки берёт то, что видно в центре. Секунды отбрасываются.
 *
 * Тап по числу в центре — ввод цифрами; чипы под колесом — минуты в одно касание.
 */
@Composable
fun TimeWheelPicker(time: LocalTime, onTimeChange: (LocalTime) -> Unit, modifier: Modifier = Modifier) {
    val current by rememberUpdatedState(time)
    val style = MaterialTheme.typography.displayLarge
    val itemHeight = with(LocalDensity.current) { maxOf(56.dp, style.lineHeight.toDp()) }
    val wheelWidth = with(LocalDensity.current) { maxOf(96.dp, 72.sp.toDp()) }
    var typing by remember { mutableStateOf<TimePart?>(null) }
    val setHour = { hour: Int -> onTimeChange(LocalTime(hour, current.minute)) }
    val setMinute = { minute: Int -> onTimeChange(LocalTime(current.hour, minute)) }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.widthIn(max = 320.dp).fillMaxWidth().height(itemHeight).clip(SticklyShapes.fab).background(SticklyTheme.colors.inset))
            val start = typing
            if (start != null) TimeFields(time, start, setHour, setMinute, { typing = null }, Modifier.height(itemHeight * 3), wheelWidth, style)
            else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                WheelPicker(
                    count = 24, selected = time.hour, onSelect = setHour,
                    label = ::twoDigits, contentDescription = stringResource(Res.string.wheel_hours),
                    modifier = Modifier.width(wheelWidth), itemHeight = itemHeight, textStyle = style, onType = { typing = TimePart.HOUR },
                )
                Text(":", Modifier.clearAndSetSemantics {}, style = style, color = MaterialTheme.colorScheme.onSurface)
                WheelPicker(
                    count = 60, selected = time.minute, onSelect = setMinute,
                    label = ::twoDigits, contentDescription = stringResource(Res.string.wheel_minutes),
                    modifier = Modifier.width(wheelWidth), itemHeight = itemHeight, textStyle = style, onType = { typing = TimePart.MINUTE },
                )
            }
        }
        val minutes = listOf(0, 15, 30, 45)
        ChipGroup(minutes.map { ":" + twoDigits(it) }, minutes.indexOf(time.minute), { typing = null; setMinute(minutes[it]) })
    }
}

/**
 * Период года: сверху «С» и «По», под ними число и месяц той границы, что выбрана.
 * Пока числа не трогали, период состоит из целых месяцев.
 */
@Composable
fun SeasonPicker(season: Season, onChange: (Season) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    var editEnd by rememberSaveable { mutableStateOf(false) }
    val current by rememberUpdatedState(season)
    val names = stringArrayResource(Res.array.fmt_months_title)
    val genitive = stringArrayResource(Res.array.fmt_months_genitive)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        YearBars(season)
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(false, true).forEach { end ->
                val active = end == editEnd
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(SticklyShapes.fab)
                        .background(if (active) scheme.primaryContainer else SticklyTheme.colors.inset)
                        .selectable(active, role = Role.RadioButton) { editEnd = end }
                        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        stringResource(if (end) Res.string.season_to else Res.string.season_from), style = MaterialTheme.typography.labelMedium,
                        color = if (active) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                    )
                    val (day, month) = if (end) season.toDay to season.to else season.fromDay to season.from
                    Text(
                        stringResource(Res.string.recur_day_month, day, genitive.getOrElse(month - 1) { "" }), style = MaterialTheme.typography.titleMedium,
                        color = if (active) scheme.onPrimaryContainer else scheme.onSurface,
                    )
                }
            }
        }
        val style = MaterialTheme.typography.titleLarge
        val itemHeight = with(LocalDensity.current) { maxOf(48.dp, style.lineHeight.toDp()) }
        val month = if (editEnd) season.to else season.from
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().height(itemHeight).clip(SticklyShapes.fab).background(SticklyTheme.colors.inset))
            Row(Modifier.fillMaxWidth()) {
                // Другая граница или другая длина месяца — другое колесо: старое не должно докрутиться в чужое значение.
                key(editEnd, Season.daysIn(month)) {
                    WheelPicker(
                        count = Season.daysIn(month), selected = (if (editEnd) season.toDay else season.fromDay) - 1,
                        onSelect = { onChange(if (editEnd) current.copy(toDay = it + 1) else current.copy(fromDay = it + 1)) },
                        label = { (it + 1).toString() }, contentDescription = stringResource(Res.string.season_day),
                        modifier = Modifier.weight(1f), itemHeight = itemHeight, textStyle = style,
                    )
                }
                key(editEnd) {
                    WheelPicker(
                        count = 12, selected = month - 1,
                        onSelect = { onChange(if (editEnd) current.endingIn(it + 1) else current.startingIn(it + 1)) },
                        label = { names.getOrElse(it) { "" } }, contentDescription = stringResource(Res.string.season_month),
                        modifier = Modifier.weight(2f), itemHeight = itemHeight, textStyle = style,
                    )
                }
            }
        }
    }
}

/** Двенадцать месяцев: высокие — те, где напоминание бывает. Словами это же сказано ниже. */
@Composable
private fun YearBars(season: Season) {
    val on = MaterialTheme.colorScheme.primaryContainer
    val off = SticklyTheme.colors.inset
    Row(
        Modifier.fillMaxWidth().height(36.dp).clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom,
    ) {
        (1..12).forEach { month ->
            val active = season.touches(month)
            val height by animateDpAsState(if (active) 36.dp else 12.dp)
            Box(Modifier.weight(1f).height(height).clip(RoundedCornerShape(5.dp)).background(if (active) on else off))
        }
    }
}

private fun Season.startingIn(month: Int) = copy(from = month, fromDay = fromDay.coerceAtMost(Season.daysIn(month)))

/** Конец месяца остаётся концом месяца: с 30 апреля на май — 31-е. */
private fun Season.endingIn(month: Int) =
    copy(to = month, toDay = Season.daysIn(month).let { if (toDay == Season.daysIn(to)) it else toDay.coerceAtMost(it) })

private enum class TimePart { HOUR, MINUTE }

private fun twoDigits(value: Int) = value.toString().padStart(2, '0')

/** Ввод времени цифрами. Невозможное число набрать нельзя, поэтому видимое всегда совпадает с сохраняемым. */
@Composable
private fun TimeFields(
    time: LocalTime, start: TimePart, onHour: (Int) -> Unit, onMinute: (Int) -> Unit, onDone: () -> Unit,
    modifier: Modifier, fieldWidth: Dp, style: TextStyle,
) {
    val hourFocus = remember { FocusRequester() }
    val minuteFocus = remember { FocusRequester() }
    var focused by remember { mutableStateOf<TimePart?>(null) }
    var wasFocused by remember { mutableStateOf(false) }
    var rejected by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { (if (start == TimePart.HOUR) hourFocus else minuteFocus).requestFocus() }
    LaunchedEffect(focused) {
        if (focused != null) wasFocused = true
        else if (wasFocused) onDone()
    }
    fun focusChanged(part: TimePart, has: Boolean) {
        if (has) focused = part else if (focused == part) focused = null
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            DigitsField(
                time.hour, 0..23, stringResource(Res.string.wheel_hours), onHour, { rejected = it }, { minuteFocus.requestFocus() }, ImeAction.Next,
                Modifier.width(fieldWidth).focusRequester(hourFocus).onFocusChanged { focusChanged(TimePart.HOUR, it.isFocused) }, style,
            )
            Text(":", Modifier.clearAndSetSemantics {}, style = style, color = MaterialTheme.colorScheme.onSurface)
            DigitsField(
                time.minute, 0..59, stringResource(Res.string.wheel_minutes), onMinute, { rejected = it }, onDone, ImeAction.Done,
                Modifier.width(fieldWidth).focusRequester(minuteFocus).onFocusChanged { focusChanged(TimePart.MINUTE, it.isFocused) }, style,
            )
        }
        Text(
            stringResource(Res.string.time_range_hint),
            Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).semantics { if (rejected) liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            color = if (rejected) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** До двух цифр в пределах [range]. Число готово — [onComplete]: «7» в часах уже не может продолжиться. */
@Composable
private fun DigitsField(
    value: Int, range: IntRange, description: String, onValue: (Int) -> Unit, onRejected: (Boolean) -> Unit, onComplete: () -> Unit,
    imeAction: ImeAction, modifier: Modifier, style: TextStyle,
) {
    val scheme = MaterialTheme.colorScheme
    val latest by rememberUpdatedState(value)
    // null — поле не в фокусе и просто показывает значение.
    var draft by remember { mutableStateOf<TextFieldValue?>(null) }
    // Первая цифра после входа в поле заменяет старое число, где бы ни стоял курсор.
    var fresh by remember { mutableStateOf(true) }
    // Фокус переводим после кадра: внутри onValueChange поле успело бы вернуть старый текст.
    var complete by remember { mutableStateOf(false) }
    LaunchedEffect(complete) { if (complete) { complete = false; onComplete() } }
    BasicTextField(
        draft ?: TextFieldValue(twoDigits(value)),
        change@{ raw ->
            val before = draft ?: return@change
            if (raw.text == before.text) { draft = raw; return@change }
            val added = raw.text.length - before.text.length
            val next = if (fresh && added > 0) {
                val end = raw.selection.end
                val typed = raw.text.substring((end - added).coerceAtLeast(0), end)
                TextFieldValue(typed, TextRange(typed.length))
            } else raw
            val number = next.text.toIntOrNull()
            when {
                next.text.isEmpty() -> { draft = next; fresh = false; onRejected(false) }
                next.text.length > 2 || next.text.any { it !in '0'..'9' } || number == null || number !in range -> onRejected(true)
                else -> {
                    draft = next
                    fresh = false
                    onRejected(false)
                    onValue(number)
                    if (next.text.length == 2 || number * 10 > range.last) complete = true
                }
            }
        },
        modifier.onFocusChanged {
            if (it.isFocused != (draft != null)) {
                fresh = true
                draft = if (it.isFocused) twoDigits(latest).let { text -> TextFieldValue(text, TextRange(0, text.length)) } else null
            }
        }.semantics { contentDescription = description },
        textStyle = style.copy(color = scheme.primary, textAlign = TextAlign.Center),
        cursorBrush = SolidColor(scheme.primary),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = imeAction),
        keyboardActions = KeyboardActions { onComplete() },
    )
}

/** Бесконечное колесо значений 0 until [count]. Для TalkBack — регулируемый ползунок. [onType] — тап по выбранному числу. */
@Composable
fun WheelPicker(
    count: Int,
    selected: Int,
    onSelect: (Int) -> Unit,
    label: (Int) -> String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    itemHeight: Dp = 56.dp,
    textStyle: TextStyle = MaterialTheme.typography.displayLarge,
    onType: (() -> Unit)? = null,
) {
    val typeLabel = stringResource(Res.string.wheel_type)
    val total = count * LOOPS
    val base = count * (LOOPS / 2)
    val state = rememberLazyListState(base + selected)
    val itemPx = with(LocalDensity.current) { itemHeight.toPx() }
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val onSelectNow by rememberUpdatedState(onSelect)
    val selectedNow by rememberUpdatedState(selected)
    // Последнее значение, о котором колесо сообщило само: эхо от родителя не должно дёргать прокрутку.
    var reported by remember { mutableIntStateOf(selected) }

    LaunchedEffect(selected) {
        if (selected != reported) {
            reported = selected
            state.scrollToItem(base + selected)
        }
    }
    LaunchedEffect(state, count, itemPx) {
        snapshotFlow { state.centerIndex(itemPx) % count }.distinctUntilChanged().collect { value ->
            if (value != reported) {
                reported = value
                haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                if (value != selectedNow) onSelectNow(value)
            }
        }
    }

    val scheme = MaterialTheme.colorScheme
    LazyColumn(
        modifier.height(itemHeight * 3).clearAndSetSemantics {
            this.contentDescription = contentDescription
            stateDescription = label(selected)
            progressBarRangeInfo = ProgressBarRangeInfo(selected.toFloat(), 0f..(count - 1).toFloat(), (count - 2).coerceAtLeast(0))
            if (onType != null) onClick(typeLabel) { onType(); true }
            setProgress { target ->
                val next = target.roundToInt().coerceIn(0, count - 1)
                if (next == selectedNow) false else { onSelectNow(next); true }
            }
        },
        state = state,
        contentPadding = PaddingValues(vertical = itemHeight),
        flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Center),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items(total, contentType = { 0 }) { index ->
            Box(
                Modifier.fillMaxWidth().height(itemHeight)
                    .graphicsLayer {
                        val pos = (index - state.firstVisibleItemIndex) * itemPx - state.firstVisibleItemScrollOffset
                        val d = (abs(pos) / itemPx).coerceIn(0f, 1f)
                        alpha = 1f - 0.62f * d
                        scaleX = 1f - 0.30f * d
                        scaleY = scaleX
                    }
                    .clickable(remember { MutableInteractionSource() }, indication = null) {
                        if (onType != null && index == state.centerIndex(itemPx)) onType() else scope.launch { state.animateScrollToItem(index) }
                    },
                contentAlignment = Alignment.Center,
            ) { Text(label(index % count), style = textStyle, color = scheme.onSurface, maxLines = 1, softWrap = false) }
        }
    }
}

private const val LOOPS = 400

private fun LazyListState.centerIndex(itemPx: Float): Int =
    firstVisibleItemIndex + if (firstVisibleItemScrollOffset > itemPx / 2) 1 else 0
