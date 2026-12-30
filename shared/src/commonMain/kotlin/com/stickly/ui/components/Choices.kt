package com.stickly.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.stickly.core.model.ReminderColor
import com.stickly.res.Res
import com.stickly.res.action_decrease
import com.stickly.res.action_increase
import com.stickly.res.reminder_colors
import com.stickly.res.weekdays_full
import com.stickly.res.weekdays_short
import com.stickly.ui.theme.SticklyShapes
import com.stickly.ui.theme.SticklySizes
import com.stickly.ui.theme.SticklyTheme
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.isoDayNumber
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/** Взаимоисключающий выбор из 2–4 коротких вариантов. Не помещается в строку (крупный шрифт) — по два в ряд. */
@Composable
fun SegmentedChoice(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    val widest = options.maxOfOrNull { measurer.measure(it, style, softWrap = false).size.width } ?: 0
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val cell = with(LocalDensity.current) { widest.toDp() } + 10.dp
        val perRow = if (cell * options.size + 6.dp <= maxWidth) options.size else 2
        Column(
            Modifier.fillMaxWidth().clip(SticklyShapes.fab).background(SticklyTheme.colors.inset).padding(3.dp).selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            options.indices.chunked(perRow.coerceAtLeast(1)).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { Segment(options[it], it == selectedIndex, { onSelect(it) }, Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun Segment(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier.heightIn(min = SticklySizes.touch).clip(SticklyShapes.fab)
            .background(if (selected) scheme.primaryContainer else Color.Transparent)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (selected) scheme.onPrimaryContainer else scheme.onSurface, textAlign = TextAlign.Center)
    }
}

/** Чип выбора. Высота 48dp; выбранный залит акцентным контейнером и помечен галочкой. */
@Composable
fun SticklyChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val scheme = MaterialTheme.colorScheme
    val fg = if (selected) scheme.onPrimaryContainer else scheme.onSurface
    Row(
        modifier.heightIn(min = SticklySizes.touch).clip(SticklyShapes.button)
            .background(if (selected) scheme.primaryContainer else SticklyTheme.colors.inset)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val leading = if (selected) Icons.Rounded.Check else icon
        if (leading != null) Icon(leading, null, Modifier.size(18.dp), tint = fg)
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg)
    }
}

/** Чипы с переносом строк, выбран один. [selectedIndex] = -1 — ничего. */
@Composable
fun ChipGroup(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(
        modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { options.forEachIndexed { i, text -> SticklyChip(text, i == selectedIndex, { onSelect(i) }) } }
}

/** Дни недели Пн–Вс, выбор нескольких. */
@Composable
fun WeekdayPicker(selected: Set<DayOfWeek>, onToggle: (DayOfWeek) -> Unit, modifier: Modifier = Modifier) {
    val short = stringArrayResource(Res.array.weekdays_short)
    val full = stringArrayResource(Res.array.weekdays_full)
    if (short.size < 7 || full.size < 7) return
    val scheme = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        DayOfWeek.entries.forEach { day ->
            val on = day in selected
            val i = day.isoDayNumber - 1
            Box(
                Modifier.weight(1f).heightIn(min = SticklySizes.touch).clip(SticklyShapes.inner)
                    .background(if (on) scheme.primary else SticklyTheme.colors.inset)
                    .toggleable(on, role = Role.Checkbox) { onToggle(day) }
                    .semantics { contentDescription = full[i] },
                contentAlignment = Alignment.Center,
            ) {
                Text(short[i], style = MaterialTheme.typography.labelLarge, color = if (on) scheme.onPrimary else scheme.onSurface, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** Выбор цвета метки: 8 в ряд, если каждому достаётся не меньше 40×48dp, иначе 4×2. */
@Composable
fun ColorPicker(selected: ReminderColor, onSelect: (ReminderColor) -> Unit, modifier: Modifier = Modifier) {
    val names = stringArrayResource(Res.array.reminder_colors)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val perRow = if (maxWidth >= 40.dp * 8 - 1.dp) 8 else 4
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ReminderColor.entries.chunked(perRow).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { color -> Swatch(color, color == selected, names.getOrNull(color.ordinal) ?: "", Modifier.weight(1f)) { onSelect(color) } }
                }
            }
        }
    }
}

@Composable
private fun Swatch(color: ReminderColor, selected: Boolean, name: String, modifier: Modifier, onClick: () -> Unit) {
    val label = SticklyTheme.colors.label(color)
    Box(
        modifier.height(SticklySizes.touch).clip(SticklyShapes.inner)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Box(Modifier.size(40.dp).border(2.5.dp, MaterialTheme.colorScheme.onSurface, SticklyShapes.pill))
        Box(
            Modifier.size(30.dp).clip(SticklyShapes.pill).background(label.container).border(2.dp, label.accent, SticklyShapes.pill),
            contentAlignment = Alignment.Center,
        ) { if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = label.onContainer) }
    }
}

/** Число с кнопками − и +: «каждые N», «N раз». [text] — готовая подпись, например «2 недели». */
@Composable
fun Stepper(value: Int, text: String, onValueChange: (Int) -> Unit, modifier: Modifier = Modifier, range: IntRange = 1..99) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.clip(SticklyShapes.button).background(SticklyTheme.colors.inset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton({ onValueChange(value - 1) }, Modifier.size(SticklySizes.touch), enabled = value > range.first) {
            Icon(Icons.Rounded.Remove, stringResource(Res.string.action_decrease))
        }
        Text(
            text,
            Modifier.weight(1f, fill = false).defaultMinSize(minWidth = 72.dp).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.labelLarge, color = scheme.onSurface, textAlign = TextAlign.Center,
        )
        IconButton({ onValueChange(value + 1) }, Modifier.size(SticklySizes.touch), enabled = value < range.last) {
            Icon(Icons.Rounded.Add, stringResource(Res.string.action_increase))
        }
    }
}

/** Число, которое можно и набрать, и подвинуть кнопками. Пустое поле оставляет прежнее значение. */
@Composable
fun NumberStepper(value: Int, onValueChange: (Int) -> Unit, contentDescription: String, modifier: Modifier = Modifier, range: IntRange = 1..999) {
    val scheme = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    var text by remember { mutableStateOf(value.toString()) }
    LaunchedEffect(value) { if (text.toIntOrNull() != value) text = value.toString() }
    Row(modifier.clip(SticklyShapes.button).background(SticklyTheme.colors.inset), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ onValueChange(value - 1) }, Modifier.size(SticklySizes.touch), enabled = value > range.first) {
            Icon(Icons.Rounded.Remove, stringResource(Res.string.action_decrease))
        }
        BasicTextField(
            text,
            { next ->
                val number = next.toIntOrNull()
                if (next.isEmpty()) text = next
                else if (next.all { it in '0'..'9' } && number != null && number in range) { text = next; onValueChange(number) }
            },
            Modifier.width(72.dp).heightIn(min = SticklySizes.touch).onFocusChanged { if (!it.isFocused) text = value.toString() }
                .semantics { this.contentDescription = contentDescription },
            textStyle = MaterialTheme.typography.titleLarge.copy(color = scheme.primary, textAlign = TextAlign.Center),
            cursorBrush = SolidColor(scheme.primary),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions { focus.clearFocus() },
            decorationBox = { field -> Box(Modifier.heightIn(min = SticklySizes.touch), contentAlignment = Alignment.Center) { field() } },
        )
        IconButton({ onValueChange(value + 1) }, Modifier.size(SticklySizes.touch), enabled = value < range.last) {
            Icon(Icons.Rounded.Add, stringResource(Res.string.action_increase))
        }
    }
}
