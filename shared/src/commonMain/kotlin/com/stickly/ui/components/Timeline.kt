package com.stickly.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.stickly.core.model.ReminderColor
import com.stickly.res.Res
import com.stickly.res.editor_time
import com.stickly.res.timeline_now
import com.stickly.ui.format.timeText
import com.stickly.ui.theme.SticklyShapes
import com.stickly.ui.theme.SticklySpacing
import com.stickly.ui.theme.SticklyTheme
import kotlin.math.roundToInt
import kotlinx.datetime.LocalTime
import org.jetbrains.compose.resources.stringResource

/** Что показать на шкале слева от карточки. */
@Immutable
data class RailMark(
    /** «09:00» или «весь день». */
    val clock: String,
    /** Мелко под временем, если день не ясен из секции. */
    val date: String? = null,
    /** Уже наступило: точка залита цветом метки, линия горит. */
    val past: Boolean = false,
    /** Время — цифрами; «весь день» — мелким текстом. */
    val isTime: Boolean = true,
)

private val Dot = 26.dp

/** Ровно пять знаков моноширинного шрифта: крупный шрифт система растит нелинейно, поэтому считаем от его же размера. */
@Composable
private fun clockWidth(): Dp = with(LocalDensity.current) { SticklyTheme.clock.rail.fontSize.toDp() * (5 * 0.6f) } + 1.dp

/** Вертикальная линия во всю строку и до следующей: [SticklySpacing.s] между строками списка. */
@Composable
private fun Modifier.railLine(color: Color): Modifier {
    val x = clockWidth() + SticklySpacing.xs + Dot / 2
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return drawBehind {
        val at = if (rtl) size.width - x.toPx() else x.toPx()
        drawLine(color, Offset(at, 0f), Offset(at, size.height + SticklySpacing.s.toPx()), 2.dp.toPx())
    }
}

/** Строка шкалы: время, точка на линии, карточка. [content] сам озвучивает своё время, поэтому шкала для TalkBack молчит. */
@Composable
fun TimelineRow(mark: RailMark, color: ReminderColor, modifier: Modifier = Modifier, line: Boolean = true, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val label = SticklyTheme.colors.label(color)
    val background = scheme.background
    Row(modifier.fillMaxWidth().then(if (line) Modifier.railLine(if (mark.past) scheme.primary else scheme.outlineVariant) else Modifier)) {
        Column(Modifier.width(clockWidth()).padding(top = 14.dp).clearAndSetSemantics {}, horizontalAlignment = Alignment.End) {
            Text(
                mark.clock, style = if (mark.isTime) SticklyTheme.clock.rail else MaterialTheme.typography.labelSmall, textAlign = TextAlign.End,
                color = if (mark.past) label.accent else scheme.onSurfaceVariant, softWrap = !mark.isTime, maxLines = if (mark.isTime) 1 else 2,
            )
            if (mark.date != null) Text(mark.date, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.End)
        }
        Box(
            Modifier.padding(start = SticklySpacing.xs).width(Dot).height(Dot + 24.dp).drawBehind {
                val center = Offset(size.width / 2, 25.dp.toPx())
                drawCircle(background, 11.dp.toPx(), center)
                if (mark.past) drawCircle(label.accent, 7.dp.toPx(), center)
                else drawCircle(label.accent, 5.dp.toPx(), center, style = Stroke(2.dp.toPx()))
            },
        )
        Box(Modifier.weight(1f)) { content() }
    }
}

/** Граница «сейчас»: выше — то, что висит, ниже — то, что впереди. */
@Composable
fun NowRow(time: LocalTime, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val text = timeText(time)
    val spoken = stringResource(Res.string.timeline_now, text)
    Row(
        modifier.fillMaxWidth().railLine(scheme.outlineVariant).padding(vertical = 6.dp).clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.clip(SticklyShapes.inner).background(scheme.onBackground).padding(horizontal = 7.dp, vertical = 3.dp)) {
            Text(text, style = SticklyTheme.clock.rail, color = scheme.background, maxLines = 1, softWrap = false)
        }
        Box(Modifier.weight(1f).height(2.dp).background(scheme.onBackground))
    }
}

/** Заголовок дня на шкале. */
@Composable
fun TimelineHeader(text: String, modifier: Modifier = Modifier, count: Int? = null) {
    Row(modifier.fillMaxWidth().railLine(MaterialTheme.colorScheme.outlineVariant)) {
        Box(Modifier.width(clockWidth() + SticklySpacing.xs + Dot - 12.dp))
        SectionHeader(text, count = count)
    }
}

private const val STEP_MINUTES = 15
private const val STEPS = 24 * 60 / STEP_MINUTES

/** Сутки одной линией: грубо выбрать час пальцем. Точную минуту, поставленную колёсами, не трогает, пока её не сдвинут. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DaySlider(time: LocalTime, onTime: (LocalTime) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val name = stringResource(Res.string.editor_time)
    val spoken = timeText(time)
    val step = (time.hour * 60 + time.minute) / STEP_MINUTES
    val off = SticklyTheme.colors.inset
    Column(modifier.fillMaxWidth()) {
        Slider(
            value = (time.hour * 60 + time.minute) / STEP_MINUTES.toFloat(),
            onValueChange = { value ->
                val next = value.roundToInt().coerceIn(0, STEPS - 1)
                if (next != step) onTime(LocalTime(next * STEP_MINUTES / 60, next * STEP_MINUTES % 60))
            },
            valueRange = 0f..STEPS.toFloat(),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = name; stateDescription = spoken },
            thumb = { Box(Modifier.size(26.dp).clip(SticklyShapes.pill).background(scheme.primary)) },
            track = { state ->
                val part = state.value / STEPS
                Box(
                    Modifier.fillMaxWidth().height(4.dp).clip(SticklyShapes.pill).drawBehind {
                        drawRect(off)
                        val filled = size.width * part
                        drawRect(scheme.primary, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - filled else 0f, 0f), size.copy(width = filled))
                    },
                )
            },
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 5.dp).clearAndSetSemantics {}, horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("00", "06", "12", "18", "24").forEach { Text(it, style = SticklyTheme.clock.tick, color = scheme.onSurfaceVariant) }
        }
    }
}
