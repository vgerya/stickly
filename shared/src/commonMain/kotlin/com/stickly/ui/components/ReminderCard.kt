package com.stickly.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stickly.core.model.ReminderColor
import com.stickly.res.Res
import com.stickly.res.action_done
import com.stickly.res.action_restore
import com.stickly.res.action_snooze
import com.stickly.res.state_done
import com.stickly.res.state_overdue
import com.stickly.res.state_pinned
import com.stickly.res.state_snoozed
import com.stickly.res.state_upcoming
import com.stickly.ui.photo.PhotoStrip
import com.stickly.ui.theme.SticklyShapes
import com.stickly.ui.theme.SticklyTheme
import org.jetbrains.compose.resources.stringResource

/** PINNED и OVERDUE — «висит»: карточка горит цветом метки. Остальные — спокойный остров. */
enum class ReminderCardState { PINNED, OVERDUE, UPCOMING, SNOOZED, DONE }

/**
 * Карточка напоминания на шкале времени: слева час и точка, справа сама карточка.
 *
 * @param mark что показать на шкале; [line] — проходит ли через строку линия.
 * @param timeText готовая строка: «Сегодня, 09:00», «Отложено до 19:00»; её читает TalkBack.
 * @param shownTime что написать на карточке вместо [timeText]: время уже есть на шкале. null — ничего.
 * @param repeatText «Каждый день» или null, если разовое.
 * @param notes ссылки http(s) в заметке нажимаются, остальное нажатие открывает карточку.
 * @param placeText название места; null — нет.
 * @param folderText название группы; null — не показывать.
 * @param missedText «Пропущено: 3»; показывается только в OVERDUE.
 * @param onDone, onSnooze кнопки у висящих; у UPCOMING/SNOOZED доступны TalkBack как действия.
 * @param onRestore кнопка «Вернуть» у DONE.
 */
@Composable
fun ReminderCard(
    title: String,
    timeText: String,
    state: ReminderCardState,
    color: ReminderColor,
    onClick: () -> Unit,
    mark: RailMark,
    modifier: Modifier = Modifier,
    shownTime: String? = null,
    line: Boolean = true,
    notes: String? = null,
    repeatText: String? = null,
    placeText: String? = null,
    folderText: String? = null,
    missedText: String? = null,
    photos: List<String> = emptyList(),
    onLongClick: (() -> Unit)? = null,
    onDone: (() -> Unit)? = null,
    onSnooze: (() -> Unit)? = null,
    onRestore: (() -> Unit)? = null,
) {
    val doneLabel = stringResource(Res.string.action_done)
    val snoozeLabel = stringResource(Res.string.action_snooze)
    val stateText = stringResource(
        when (state) {
            ReminderCardState.PINNED -> Res.string.state_pinned
            ReminderCardState.OVERDUE -> Res.string.state_overdue
            ReminderCardState.UPCOMING -> Res.string.state_upcoming
            ReminderCardState.SNOOZED -> Res.string.state_snoozed
            ReminderCardState.DONE -> Res.string.state_done
        },
    )
    val pinned = state == ReminderCardState.PINNED || state == ReminderCardState.OVERDUE
    val interaction = Modifier
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
        .semantics {
            stateDescription = "$stateText, $timeText"
            if (state != ReminderCardState.DONE) customActions = listOfNotNull(
                onDone?.let { CustomAccessibilityAction(doneLabel) { it(); true } },
                onSnooze?.let { CustomAccessibilityAction(snoozeLabel) { it(); true } },
            )
        }
    TimelineRow(mark, color, modifier, line) { if (pinned) {
        PinnedCard(title, shownTime, color, interaction, Modifier, notes, repeatText, placeText, folderText,
            missedText.takeIf { state == ReminderCardState.OVERDUE }, onDone, onSnooze, doneLabel, snoozeLabel, photos)
    } else {
        QuietCard(title, shownTime, state, interaction, Modifier, notes, repeatText, placeText, folderText, onRestore, photos)
    } }
}

@Composable
private fun PinnedCard(
    title: String, timeText: String?, color: ReminderColor, interaction: Modifier, modifier: Modifier,
    notes: String?, repeatText: String?, placeText: String?, folderText: String?, missedText: String?,
    onDone: (() -> Unit)?, onSnooze: (() -> Unit)?, doneLabel: String, snoozeLabel: String, photos: List<String>,
) {
    val label = SticklyTheme.colors.label(color)
    val type = MaterialTheme.typography
    Column(
        modifier.fillMaxWidth().clip(SticklyShapes.island).background(label.container)
            .then(interaction).padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
            Text(title, style = type.titleLarge, color = label.onContainer, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (timeText != null || missedText != null) FlowRow(
                Modifier.padding(top = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (timeText != null) Text(timeText, style = type.labelLarge.copy(fontWeight = FontWeight.Bold), color = label.onContainer)
                if (missedText != null) MissedBadge(missedText)
            }
            if (!notes.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                NoteText(notes, label.onContainer, label.onContainer, maxLines = 2)
            }
            if (repeatText != null || placeText != null || folderText != null) {
                Spacer(Modifier.height(8.dp))
                MetaLine(repeatText, placeText, folderText, label.onContainer)
            }
            PhotoStrip(photos, Modifier.padding(top = 10.dp))
            if (onDone != null || onSnooze != null) {
                Spacer(Modifier.height(14.dp))
                AdaptiveButtonRow {
                    if (onDone != null) PillButton(doneLabel, onDone, label.onContainer, label.container, icon = Icons.Rounded.Check)
                    if (onSnooze != null) PillButton(
                        snoozeLabel, onSnooze, label.onContainer.copy(alpha = 0.10f), label.onContainer, icon = Icons.Rounded.Snooze,
                    )
                }
            }
    }
}

@Composable
private fun QuietCard(
    title: String, timeText: String?, state: ReminderCardState, interaction: Modifier,
    modifier: Modifier, notes: String?, repeatText: String?, placeText: String?, folderText: String?, onRestore: (() -> Unit)?, photos: List<String>,
) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val done = state == ReminderCardState.DONE
    Row(
        modifier.fillMaxWidth().clip(SticklyShapes.island).background(SticklyTheme.colors.island)
            .then(interaction).heightIn(min = 52.dp).padding(start = 16.dp, end = if (done && onRestore != null) 4.dp else 16.dp, top = 13.dp, bottom = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title, style = type.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (done) scheme.onSurfaceVariant else scheme.onSurface,
                textDecoration = if (done) TextDecoration.LineThrough else null,
            )
            if (timeText != null) Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state == ReminderCardState.SNOOZED) Icon(Icons.Rounded.Snooze, null, Modifier.padding(end = 6.dp).size(16.dp), tint = scheme.onSurfaceVariant)
                Text(timeText, style = type.bodyMedium, color = scheme.onSurfaceVariant)
            }
            if (!notes.isNullOrBlank() && !done) {
                NoteText(notes, scheme.onSurfaceVariant, scheme.primary, maxLines = 1)
            }
            val repeat = repeatText.takeIf { !done }
            if (repeat != null || placeText != null || folderText != null) MetaLine(repeat, placeText, folderText, scheme.onSurfaceVariant, Modifier.padding(top = 4.dp))
            if (!done) PhotoStrip(photos, Modifier.padding(top = 8.dp))
        }
        if (done && onRestore != null) {
            SticklyButton(stringResource(Res.string.action_restore), onRestore, style = SticklyButtonStyle.TEXT)
        }
    }
}

@Composable
private fun MetaLine(repeat: String?, place: String?, folder: String?, color: Color, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (repeat != null) MetaItem(Icons.Rounded.Repeat, repeat, color)
        if (place != null) MetaItem(Icons.Rounded.Place, place, color)
        if (folder != null) MetaItem(Icons.Rounded.Folder, folder, color)
    }
}

@Composable
private fun MetaItem(icon: ImageVector, text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(16.dp), tint = color)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MissedBadge(text: String) {
    Text(
        text,
        Modifier.clip(SticklyShapes.pill).background(SticklyTheme.colors.badge).padding(horizontal = 10.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelMedium, color = SticklyTheme.colors.onBadge,
    )
}
