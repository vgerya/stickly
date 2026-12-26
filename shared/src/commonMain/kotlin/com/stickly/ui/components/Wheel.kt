package com.stickly.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stickly.res.Res
import com.stickly.res.wheel_hours
import com.stickly.res.wheel_minutes
import com.stickly.ui.theme.SticklyShapes
import com.stickly.ui.theme.SticklyTheme
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalTime
import org.jetbrains.compose.resources.stringResource

/**
 * Время 24ч двумя колёсами. [onTimeChange] вызывается на каждом делении, поэтому «Сохранить»
 * во время прокрутки берёт то, что видно в центре. Секунды отбрасываются.
 */
@Composable
fun TimeWheelPicker(time: LocalTime, onTimeChange: (LocalTime) -> Unit, modifier: Modifier = Modifier) {
    val current by rememberUpdatedState(time)
    val style = MaterialTheme.typography.displayLarge
    val itemHeight = with(LocalDensity.current) { maxOf(56.dp, style.lineHeight.toDp()) }
    val wheelWidth = with(LocalDensity.current) { maxOf(96.dp, 72.sp.toDp()) }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.widthIn(max = 320.dp).fillMaxWidth().height(itemHeight).clip(SticklyShapes.fab).background(SticklyTheme.colors.inset))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            WheelPicker(
                count = 24, selected = time.hour, onSelect = { onTimeChange(LocalTime(it, current.minute)) },
                label = { it.toString().padStart(2, '0') }, contentDescription = stringResource(Res.string.wheel_hours),
                modifier = Modifier.width(wheelWidth), itemHeight = itemHeight, textStyle = style,
            )
            Text(":", Modifier.clearAndSetSemantics {}, style = style, color = MaterialTheme.colorScheme.onSurface)
            WheelPicker(
                count = 60, selected = time.minute, onSelect = { onTimeChange(LocalTime(current.hour, it)) },
                label = { it.toString().padStart(2, '0') }, contentDescription = stringResource(Res.string.wheel_minutes),
                modifier = Modifier.width(wheelWidth), itemHeight = itemHeight, textStyle = style,
            )
        }
    }
}

/** Бесконечное колесо значений 0 until [count]. Для TalkBack — регулируемый ползунок. */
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
) {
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
                    .clickable(remember { MutableInteractionSource() }, indication = null) { scope.launch { state.animateScrollToItem(index) } },
                contentAlignment = Alignment.Center,
            ) { Text(label(index % count), style = textStyle, color = scheme.onSurface, maxLines = 1, softWrap = false) }
        }
    }
}

private const val LOOPS = 400

private fun LazyListState.centerIndex(itemPx: Float): Int =
    firstVisibleItemIndex + if (firstVisibleItemScrollOffset > itemPx / 2) 1 else 0
