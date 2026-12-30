package com.stickly.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.rounded.Mic
import org.jetbrains.compose.resources.stringResource
import com.stickly.res.Res
import com.stickly.res.phrase_speak
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.stickly.ui.theme.SticklyShapes
import com.stickly.ui.theme.SticklySizes
import com.stickly.ui.theme.SticklyTheme

enum class SticklyButtonStyle { PRIMARY, SECONDARY, TEXT, DESTRUCTIVE }

@Composable
fun SticklyButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: SticklyButtonStyle = SticklyButtonStyle.PRIMARY,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val (container, content) = when (style) {
        SticklyButtonStyle.PRIMARY -> scheme.primaryContainer to scheme.onPrimaryContainer
        SticklyButtonStyle.SECONDARY -> SticklyTheme.colors.inset to scheme.onSurface
        SticklyButtonStyle.TEXT -> Color.Transparent to scheme.primary
        SticklyButtonStyle.DESTRUCTIVE -> Color.Transparent to scheme.error
    }
    PillButton(text, onClick, container, content, modifier, icon, enabled)
}

@Composable
internal fun PillButton(
    text: String,
    onClick: () -> Unit,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val bg = if (enabled || container == Color.Transparent) container else SticklyTheme.colors.inset
    val fg = if (enabled) content else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    Row(
        modifier
            .heightIn(min = SticklySizes.button)
            .clip(SticklyShapes.button)
            .background(bg)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp), tint = fg)
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

/** Кнопки в ряд на всю ширину; если подписи не помещаются в одну строку — столбиком (крупный шрифт). */
@Composable
fun AdaptiveButtonRow(modifier: Modifier = Modifier, gap: Dp = 8.dp, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        if (measurables.isEmpty()) return@Layout layout(constraints.minWidth, 0) {}
        val space = gap.roundToPx()
        val wanted = measurables.map { it.maxIntrinsicWidth(Constraints.Infinity) }
        val total = wanted.sum() + space * (measurables.size - 1)
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else total
        if (total <= width) {
            val extra = (width - total) / measurables.size
            val height = measurables.zip(wanted).maxOf { (m, w) -> m.maxIntrinsicHeight(w + extra) }
            val items = measurables.zip(wanted).map { (m, w) -> m.measure(Constraints.fixed(w + extra, height)) }
            layout(width, height) {
                var x = 0
                items.forEach { it.placeRelative(x, 0); x += it.width + space }
            }
        } else {
            val items = measurables.map { it.measure(Constraints(minWidth = width, maxWidth = width)) }
            layout(width, items.sumOf { it.height } + space * (items.size - 1)) {
                var y = 0
                items.forEach { it.placeRelative(0, y); y += it.height + space }
            }
        }
    }
}

/** Главная кнопка «создать». */
@Composable
fun SticklyFab(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Rounded.Add,
    /** Вторая кнопка — «сказать»; null — нет. */
    onSpeak: (() -> Unit)? = null,
) {
    if (onSpeak != null) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FloatingActionButton(
                onSpeak, Modifier.size(52.dp), SticklyShapes.fab, SticklyTheme.colors.inset, MaterialTheme.colorScheme.onSurface,
                FloatingActionButtonDefaults.elevation(3.dp, 3.dp, 3.dp, 4.dp),
            ) { Icon(Icons.Rounded.Mic, stringResource(Res.string.phrase_speak), Modifier.size(24.dp)) }
            SticklyFab(contentDescription, onClick, modifier, icon)
        }
        return
    }
    FloatingActionButton(
        onClick = onClick,
        modifier = modifier.size(64.dp),
        shape = SticklyShapes.fab,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        elevation = FloatingActionButtonDefaults.elevation(3.dp, 3.dp, 3.dp, 4.dp),
    ) { Icon(icon, contentDescription, Modifier.size(30.dp)) }
}
