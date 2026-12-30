package com.stickly.ui.list

import androidx.compose.material.icons.rounded.CalendarMonth
import com.stickly.res.actions_export
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.stickly.res.Res
import com.stickly.res.action_done
import com.stickly.res.action_restore
import com.stickly.res.action_snooze
import com.stickly.res.actions_delete
import com.stickly.res.actions_edit
import com.stickly.res.actions_move
import com.stickly.res.actions_skip
import com.stickly.res.place_open
import com.stickly.ui.components.SettingRow
import com.stickly.ui.components.SticklyBottomSheet
import com.stickly.ui.rememberSheetCloser
import com.stickly.ui.theme.SticklySpacing
import org.jetbrains.compose.resources.stringResource

/** Лист действий по долгому нажатию. [onSnooze], [onMove] и [onEdit] сразу открывают следующий экран. */
@Composable
fun ActionsSheet(
    item: ReminderItem,
    onDismiss: () -> Unit,
    onDone: () -> Unit,
    onSnooze: () -> Unit,
    onSkip: () -> Unit,
    onRestore: () -> Unit,
    onMove: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    /** null — точки на карте нет. */
    onOpenPlace: (() -> Unit)? = null,
    /** null — календаря у платформы нет. */
    onExport: (() -> Unit)? = null,
) {
    val closer = rememberSheetCloser(onDismiss)
    SticklyBottomSheet(item.title, onDismiss, sheetState = closer.state) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = SticklySpacing.m)) {
            if (item.occurrence != null) {
                SettingRow(stringResource(Res.string.action_done), icon = Icons.Rounded.Check, onClick = { closer.close(onDone) })
                SettingRow(stringResource(Res.string.action_snooze), icon = Icons.Rounded.Snooze, onClick = onSnooze)
                if (item.recurrence != null) {
                    SettingRow(stringResource(Res.string.actions_skip), icon = Icons.Rounded.SkipNext, onClick = { closer.close(onSkip) })
                }
            } else if (item.restore != null) {
                SettingRow(stringResource(Res.string.action_restore), icon = Icons.AutoMirrored.Rounded.Undo, onClick = { closer.close(onRestore) })
            }
            if (onOpenPlace != null) SettingRow(
                stringResource(Res.string.place_open), icon = Icons.Rounded.Map, supportingText = item.place?.name, onClick = { closer.close(onOpenPlace) },
            )
            SettingRow(
                stringResource(Res.string.actions_move), icon = Icons.Rounded.Folder, onClick = onMove,
                value = item.folderName,
            )
            if (onExport != null) SettingRow(stringResource(Res.string.actions_export), icon = Icons.Rounded.CalendarMonth, onClick = { closer.close(onExport) })
            SettingRow(stringResource(Res.string.actions_edit), icon = Icons.Rounded.Edit, onClick = onEdit)
            SettingRow(stringResource(Res.string.actions_delete), icon = Icons.Rounded.Delete, onClick = { closer.close(onDelete) })
        }
    }
}
