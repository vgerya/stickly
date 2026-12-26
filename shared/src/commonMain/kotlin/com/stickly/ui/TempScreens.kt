package com.stickly.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import com.stickly.core.engine.ReminderService
import com.stickly.core.model.Completion
import com.stickly.core.model.DeletedReminder
import kotlinx.datetime.LocalDate

// Временно, до слияния ветки uiedit.
@Composable internal fun EditorScreen(
    service: ReminderService, reminderId: Long?, initialDate: LocalDate?, onClose: () -> Unit, onMessage: (String) -> Unit,
    onSnooze: (Long) -> Unit, onCompleted: (Completion) -> Unit, onDeleted: (DeletedReminder) -> Unit,
) { androidx.compose.material3.Text("editor $reminderId") }
@Composable internal fun CalendarScreen(
    service: ReminderService, contentPadding: PaddingValues, onOpen: (Long) -> Unit, onSnooze: (Long) -> Unit,
    onCompleted: (Completion) -> Unit, onActions: (Long) -> Unit, onNew: (LocalDate) -> Unit,
) { androidx.compose.material3.Text("calendar") }
