package com.stickly.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.stickly.core.model.ReminderColor
import com.stickly.res.Res
import com.stickly.res.state_collapsed
import com.stickly.res.state_expanded
import com.stickly.ui.theme.SticklyShapes
import com.stickly.ui.theme.SticklySizes
import com.stickly.ui.theme.SticklyTheme
import org.jetbrains.compose.resources.stringResource

/** Карточка-остров для группы строк. */
@Composable
fun Island(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(SticklyShapes.island).background(SticklyTheme.colors.island), content = content)
}

/** Разделитель между строками острова. [inset] — под заголовок строки со значком. */
@Composable
fun IslandDivider(inset: Boolean = true) {
    HorizontalDivider(Modifier.padding(start = if (inset) 60.dp else 20.dp, end = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

/** Заголовок секции списка со счётчиком справа от текста. */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, count: Int? = null) {
    Row(
        modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 20.dp, bottom = 8.dp).semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (count != null) Text(count.toString(), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
internal fun CountBadge(count: Int, description: String?) {
    Box(
        Modifier.defaultMinSize(22.dp, 22.dp).clip(SticklyShapes.pill).background(SticklyTheme.colors.badge)
            .padding(horizontal = 6.dp)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (count > 99) "99+" else count.toString(), style = MaterialTheme.typography.labelMedium, color = SticklyTheme.colors.onBadge)
    }
}

/**
 * Строка настройки.
 *
 * - [checked] + [onCheckedChange] — переключатель, нажимается вся строка.
 * - [onClick] без [checked] — открыть/раскрыть; [value] рисуется цветом акцента справа (или строкой ниже, если не помещается).
 * - [expandedContent] раскрывается под строкой при [expanded] = true.
 * - [stateText] — состояние для TalkBack, если строка раскрывает что-то вне себя.
 */
@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    value: String? = null,
    supportingText: String? = null,
    enabled: Boolean = true,
    checked: Boolean? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    expanded: Boolean = false,
    expandedContent: (@Composable ColumnScope.() -> Unit)? = null,
    stateText: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val spokenState = stateText
        ?: if (expandedContent != null) stringResource(if (expanded) Res.string.state_expanded else Res.string.state_collapsed) else null
    val alpha = if (enabled) 1f else 0.38f
    val action = when {
        checked != null && onCheckedChange != null ->
            Modifier.toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
        onClick != null -> Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        else -> Modifier
    }.then(if (spokenState != null) Modifier.semantics { stateDescription = spokenState } else Modifier)

    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().then(action).heightIn(min = SticklySizes.row).padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, Modifier.size(SticklySizes.icon), tint = scheme.onSurfaceVariant.copy(alpha = alpha))
                Spacer(Modifier.width(16.dp))
            }
            Column(Modifier.weight(1f)) {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(title, Modifier.padding(end = 12.dp), style = type.titleMedium, color = scheme.onSurface.copy(alpha = alpha))
                    if (value != null) Text(value, style = type.bodyLarge, color = scheme.primary.copy(alpha = alpha))
                }
                if (supportingText != null) {
                    Text(supportingText, Modifier.padding(top = 2.dp), style = type.bodyMedium, color = scheme.onSurfaceVariant.copy(alpha = alpha))
                }
            }
            if (checked != null) {
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked, onCheckedChange = null, enabled = enabled,
                    colors = SwitchDefaults.colors(
                        uncheckedTrackColor = SticklyTheme.colors.inset, uncheckedBorderColor = scheme.outline, uncheckedThumbColor = scheme.outline,
                    ),
                )
            }
        }
        if (expandedContent != null) AnimatedVisibility(
            expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp), content = expandedContent)
        }
    }
}

/** Предупреждение с действием: разрешения, батарея. */
@Composable
fun NoticeCard(title: String, text: String, actionText: String, onAction: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().clip(SticklyShapes.island).background(scheme.errorContainer).padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, Modifier.size(22.dp), tint = scheme.onErrorContainer)
                Spacer(Modifier.width(10.dp))
            }
            Text(title, style = MaterialTheme.typography.titleMedium, color = scheme.onErrorContainer)
        }
        Text(text, Modifier.padding(top = 4.dp, end = 8.dp), style = MaterialTheme.typography.bodyMedium, color = scheme.onErrorContainer)
        PillButton(actionText, onAction, Color.Transparent, scheme.onErrorContainer, Modifier.align(Alignment.End))
    }
}

enum class EmptyIllustration { ALL_CLEAR, NO_REMINDERS, NOTHING_FOUND }

/** Пустое состояние: пустой листок с булавкой, заголовок, одна фраза и не больше одного действия. */
@Composable
fun EmptyState(
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    illustration: EmptyIllustration = EmptyIllustration.NO_REMINDERS,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val label = SticklyTheme.colors.label(
        when (illustration) {
            EmptyIllustration.ALL_CLEAR -> ReminderColor.MINT
            EmptyIllustration.NO_REMINDERS -> ReminderColor.AMBER
            EmptyIllustration.NOTHING_FOUND -> ReminderColor.GRAPHITE
        },
    )
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.TopCenter) {
            Box(Modifier.padding(top = 10.dp).size(96.dp).rotate(-5f).drawBehind { drawNote(label.container, label.accent) })
            PinHead(size = 26.dp)
        }
        Text(title, Modifier.padding(top = 20.dp).semantics { heading() }, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
        Text(text, Modifier.padding(top = 6.dp).widthIn(max = 320.dp), style = MaterialTheme.typography.bodyLarge.copy(lineBreak = LineBreak.Heading), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (actionText != null && onAction != null) SticklyButton(actionText, onAction, Modifier.padding(top = 20.dp))
    }
}

/** Нижний лист с заголовком. Содержимое само прокручивается при необходимости. */
@Composable
fun SticklyBottomSheet(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss, modifier = modifier, sheetState = sheetState,
        shape = SticklyShapes.sheet, containerColor = SticklyTheme.colors.island,
    ) { SheetHeader(title, subtitle); content() }
}

@Composable
fun SheetHeader(title: String, subtitle: String? = null) {
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 12.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
