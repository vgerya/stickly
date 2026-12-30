package com.stickly.ui.groups

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.stickly.res.Res
import com.stickly.res.group_add_existing
import com.stickly.res.group_clear_text
import com.stickly.res.group_delete
import com.stickly.res.group_edit
import com.stickly.res.group_empty_text
import com.stickly.res.group_empty_title
import com.stickly.res.group_widget
import com.stickly.res.groups_active
import com.stickly.res.groups_none
import com.stickly.res.list_clear_title
import com.stickly.res.list_create
import com.stickly.res.list_new
import com.stickly.res.list_pinned_count
import com.stickly.ui.components.EmptyIllustration
import com.stickly.ui.components.EmptyState
import com.stickly.ui.components.HeaderAction
import com.stickly.ui.components.Island
import com.stickly.ui.components.IslandDivider
import com.stickly.ui.components.LargeTitleScaffold
import com.stickly.ui.components.SettingRow
import com.stickly.ui.components.SticklyFab
import com.stickly.ui.list.ListActions
import com.stickly.ui.list.ReminderListState
import com.stickly.ui.list.sections
import com.stickly.ui.screenSidePadding
import com.stickly.ui.theme.SticklySpacing
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Экран одной группы: те же секции и карточки, что в «Списке». [folderId] = null — «Без группы». */
@Composable
fun GroupScreen(
    state: ReminderListState?, folderId: Long?, actions: ListActions,
    onBack: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit, onAddExisting: () -> Unit,
    /** null — лаунчер не умеет закреплять виджеты. */
    onAddWidget: (() -> Unit)? = null,
) {
    val folder = state?.folder(folderId)
    // Группу удалили (здесь или раньше) — показывать нечего.
    val gone = state != null && folderId != null && folder == null
    // Только что созданной группы в списке может ещё не быть: закрываемся сразу, лишь если уже её видели.
    var seen by remember(folderId) { mutableStateOf(false) }
    if (folder != null && !seen) SideEffect { seen = true }
    LaunchedEffect(gone) {
        if (gone) {
            if (!seen) delay(2_000)
            onBack()
        }
    }
    val own = remember(state, folderId) { state?.inFolder(folderId) }
    var showDone by rememberSaveable { mutableStateOf(false) }

    LargeTitleScaffold(
        title = if (folderId == null) stringResource(Res.string.groups_none) else folder?.name.orEmpty(),
        subtitle = own?.let {
            val pinned = it.pinned.size
            val active = pinned + it.sections.sumOf { s -> s.items.size }
            listOfNotNull(
                if (pinned > 0) pluralStringResource(Res.plurals.list_pinned_count, pinned, pinned) else null,
                pluralStringResource(Res.plurals.groups_active, active, active),
            ).joinToString(" · ")
        }.orEmpty(),
        onBack = onBack,
        actions = {
            if (folder != null) {
                HeaderAction(Icons.Rounded.Edit, stringResource(Res.string.group_edit), onEdit)
                HeaderAction(Icons.Rounded.Delete, stringResource(Res.string.group_delete), onDelete)
            }
        },
        floatingActionButton = { SticklyFab(stringResource(Res.string.list_new), actions::create, onSpeak = actions.onSpeak) },
    ) { inner ->
        if (own == null || gone) return@LargeTitleScaffold
        val side = screenSidePadding()
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = side, end = side, bottom = SticklySpacing.listBottom),
            verticalArrangement = Arrangement.spacedBy(SticklySpacing.s),
        ) {
            item(key = "top", contentType = "top") { Box(Modifier.fillMaxWidth()) }
            sections(own, showDone, { showDone = !showDone }, actions, showFolder = false) {
                val clear = own.done.isNotEmpty()
                EmptyState(
                    stringResource(if (clear) Res.string.list_clear_title else Res.string.group_empty_title),
                    stringResource(if (clear) Res.string.group_clear_text else Res.string.group_empty_text),
                    Modifier.animateItem(),
                    illustration = if (clear) EmptyIllustration.ALL_CLEAR else EmptyIllustration.NO_REMINDERS,
                    actionText = stringResource(Res.string.list_create), onAction = actions::create,
                )
            }
            if (folder != null) item(key = "add", contentType = "add") {
                Island(Modifier.padding(top = SticklySpacing.m).animateItem()) {
                    SettingRow(stringResource(Res.string.group_add_existing), icon = Icons.AutoMirrored.Rounded.PlaylistAdd, onClick = onAddExisting)
                    if (onAddWidget != null) {
                        IslandDivider()
                        SettingRow(stringResource(Res.string.group_widget), icon = Icons.Rounded.Widgets, onClick = onAddWidget)
                    }
                }
            }
        }
    }
}
