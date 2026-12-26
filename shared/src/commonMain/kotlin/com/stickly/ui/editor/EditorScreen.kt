package com.stickly.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.stickly.core.engine.ReminderEngine
import com.stickly.core.engine.ReminderService
import com.stickly.core.model.Completion
import com.stickly.core.model.DeletedReminder
import com.stickly.core.model.Reminder
import com.stickly.res.Res
import com.stickly.res.action_done
import com.stickly.res.action_snooze
import com.stickly.res.editor_cancel
import com.stickly.res.editor_delete
import com.stickly.res.editor_failed
import com.stickly.res.editor_leave_discard
import com.stickly.res.editor_leave_stay
import com.stickly.res.editor_leave_title
import com.stickly.res.editor_leave_title_unnamed
import com.stickly.res.editor_leave_unnamed
import com.stickly.res.editor_save
import com.stickly.res.editor_saved_date
import com.stickly.res.editor_saved_date_year
import com.stickly.res.editor_saved_finished
import com.stickly.res.editor_saved_pinned
import com.stickly.res.editor_saved_today
import com.stickly.res.editor_saved_tomorrow
import com.stickly.res.editor_title_edit
import com.stickly.res.editor_title_new
import com.stickly.res.fmt_months_genitive
import com.stickly.ui.calendar.rememberNow
import com.stickly.ui.components.AdaptiveButtonRow
import com.stickly.ui.components.ChipGroup
import com.stickly.ui.components.HeaderAction
import com.stickly.ui.components.LargeTitleScaffold
import com.stickly.ui.components.SticklyButton
import com.stickly.ui.components.SticklyButtonStyle
import com.stickly.ui.format.timeText
import com.stickly.ui.theme.SticklySpacing
import com.stickly.ui.theme.SticklyTheme
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.getStringArray
import org.jetbrains.compose.resources.stringResource

private val DraftSaver = listSaver<EditorState?, String>(
    save = { it?.encode().orEmpty() },
    restore = { EditorState.decode(it) },
)

/**
 * Создание ([reminderId] == null) и правка напоминания.
 * После сохранения, «Выполнено» и удаления экран сам вызывает [onClose].
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun EditorScreen(
    service: ReminderService,
    reminderId: Long?,
    initialDate: LocalDate?,
    onClose: () -> Unit,
    onMessage: (String) -> Unit,
    onSnooze: (Long) -> Unit,
    onCompleted: (Completion) -> Unit,
    onDeleted: (DeletedReminder) -> Unit,
) {
    val now by rememberNow(service)
    val zone = service.timeZone()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val isNew = reminderId == null

    // Черновик и то, с чего начали: оба переживают поворот и гибель процесса.
    var baseline by rememberSaveable(reminderId, stateSaver = DraftSaver) {
        mutableStateOf(if (isNew) EditorState.new(service.now(), zone, initialDate) else null)
    }
    var draft by rememberSaveable(reminderId, stateSaver = DraftSaver) { mutableStateOf(baseline) }
    LaunchedEffect(reminderId) {
        if (reminderId != null && draft == null) {
            val stored = service.get(reminderId)
            if (stored == null) onClose() else {
                baseline = EditorState.from(stored)
                draft = baseline
            }
        }
    }
    // Пока редактор открыт, «Выполнено» могли нажать в шторке, поэтому следим за текущим состоянием.
    val reminders by service.reminders.collectAsState(null)
    val history by service.history.collectAsState(null)
    val stored = reminders?.find { it.id == reminderId }

    var expanded by rememberSaveable(reminderId) { mutableStateOf<EditorSection?>(null) }
    var leaving by rememberSaveable(reminderId) { mutableStateOf(false) }
    // Одно действие за раз: второй тап по «Сохранить» не создаст второе напоминание.
    var busy by remember { mutableStateOf(false) }

    fun act(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                onMessage(getString(Res.string.editor_failed))
                busy = false
            }
        }
    }

    fun save() {
        val form = draft?.takeIf { it.canSave } ?: return
        act {
            val original = reminderId?.let { service.get(it) }
            val id = service.save(form.toReminder(original, service.now()))
            onMessage(savedMessage(service, service.get(id)))
            onClose()
        }
    }

    val dirty = draft?.let { d -> baseline?.let(d::differsFrom) } ?: false
    fun requestClose() {
        if (busy) return
        focus.clearFocus()
        if (dirty) leaving = true else onClose()
    }
    BackHandler { requestClose() }

    val pinned = stored != null && ReminderEngine.isPinned(stored, now, zone)
    LargeTitleScaffold(
        title = stringResource(if (isNew) Res.string.editor_title_new else Res.string.editor_title_edit),
        collapsible = false,
        onBack = ::requestClose,
        actions = {
            if (reminderId != null) HeaderAction(Icons.Rounded.Delete, stringResource(Res.string.editor_delete), {
                act {
                    service.delete(reminderId)?.let(onDeleted)
                    onClose()
                }
            })
        },
        bottomBar = {
            BottomBar(
                canSave = draft?.canSave == true && !busy,
                onCancel = ::requestClose,
                onSave = ::save,
                // С несохранёнными правками сначала нужно решить их судьбу.
                onDone = if (stored == null || !pinned || dirty) null else ({
                    act {
                        service.complete(stored.id, occurrence = stored.next)?.let(onCompleted)
                        onClose()
                    }
                }),
                onSnooze = if (stored == null || !pinned || dirty) null else ({ onSnooze(stored.id) }),
            )
        },
    ) { inner ->
        val form = draft ?: return@LargeTitleScaffold
        val nameFocus = remember { FocusRequester() }
        var focused by rememberSaveable { mutableStateOf(!isNew) }
        LaunchedEffect(Unit) {
            if (!focused) { focused = true; nameFocus.requestFocus() }
        }
        val update: (EditorState) -> Unit = { draft = it }
        val toggle: (EditorSection) -> Unit = {
            focus.clearFocus()
            expanded = if (expanded == it) null else it
        }
        Box(Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = SticklySpacing.screen).padding(bottom = SticklySpacing.l),
                verticalArrangement = Arrangement.spacedBy(SticklySpacing.m),
            ) {
                NameIsland(form, update, nameFocus)
                if (isNew) QuickTimes(form, now.toLocalDateTime(zone)) { update(form.withQuick(it, service.now(), zone)) }
                WhenIsland(form, baseline ?: form, stored, isNew, now, zone, expanded, toggle, update)
                RepeatIsland(form, now.toLocalDateTime(zone).date, expanded, toggle, update)
                NotesIsland(form, update)
                val records = history?.filter { it.reminderId == reminderId }.orEmpty()
                if (records.isNotEmpty()) HistoryIsland(records, form.allDay, now.toLocalDateTime(zone).date, expanded, toggle)
            }
        }
    }

    if (leaving) LeaveDialog(
        canSave = draft?.canSave == true,
        onSave = { leaving = false; save() },
        onDiscard = { leaving = false; onClose() },
        onStay = { leaving = false },
    )
}

@Composable
private fun QuickTimes(form: EditorState, now: LocalDateTime, onPick: (QuickTime) -> Unit) {
    val options = EditorState.quickOptions(now)
    ChipGroup(options.map { quickText(it) }, options.indexOf(form.quick), { onPick(options[it]) })
}

@Composable
private fun BottomBar(canSave: Boolean, onCancel: () -> Unit, onSave: () -> Unit, onDone: (() -> Unit)?, onSnooze: (() -> Unit)?) {
    Box(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).navigationBarsPadding().imePadding()
            .padding(SticklySpacing.m),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.widthIn(max = 600.dp), verticalArrangement = Arrangement.spacedBy(SticklySpacing.s)) {
            if (onDone != null && onSnooze != null) AdaptiveButtonRow {
                SticklyButton(stringResource(Res.string.action_done), onDone, style = SticklyButtonStyle.SECONDARY, icon = Icons.Rounded.Check)
                SticklyButton(stringResource(Res.string.action_snooze), onSnooze, style = SticklyButtonStyle.SECONDARY, icon = Icons.Rounded.Snooze)
            }
            AdaptiveButtonRow {
                SticklyButton(stringResource(Res.string.editor_cancel), onCancel, style = SticklyButtonStyle.SECONDARY)
                SticklyButton(stringResource(Res.string.editor_save), onSave, enabled = canSave)
            }
        }
    }
}

@Composable
private fun LeaveDialog(canSave: Boolean, onSave: () -> Unit, onDiscard: () -> Unit, onStay: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        containerColor = SticklyTheme.colors.island,
        title = {
            Text(
                stringResource(if (canSave) Res.string.editor_leave_title else Res.string.editor_leave_title_unnamed),
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = if (canSave) null else ({
            Text(stringResource(Res.string.editor_leave_unnamed), style = MaterialTheme.typography.bodyLarge)
        }),
        confirmButton = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SticklySpacing.s)) {
                if (canSave) SticklyButton(stringResource(Res.string.editor_save), onSave, Modifier.fillMaxWidth())
                SticklyButton(stringResource(Res.string.editor_leave_discard), onDiscard, Modifier.fillMaxWidth(), style = SticklyButtonStyle.DESTRUCTIVE)
                SticklyButton(
                    stringResource(Res.string.editor_leave_stay), onStay, Modifier.fillMaxWidth(),
                    style = if (canSave) SticklyButtonStyle.TEXT else SticklyButtonStyle.PRIMARY,
                )
            }
        },
    )
}

/** Текст снекбара: когда напоминание повиснет. */
private suspend fun savedMessage(service: ReminderService, saved: Reminder?): String {
    val zone = service.timeZone()
    val now = service.now()
    val trigger = saved?.let { ReminderEngine.triggerAt(it, zone) } ?: return getString(Res.string.editor_saved_finished)
    if (trigger <= now) return getString(Res.string.editor_saved_pinned)
    val at = trigger.toLocalDateTime(zone)
    val today = now.toLocalDateTime(zone).date
    val time = timeText(at.time)
    return when (at.date.toEpochDays() - today.toEpochDays()) {
        0L -> getString(Res.string.editor_saved_today, time)
        1L -> getString(Res.string.editor_saved_tomorrow, time)
        else -> {
            val month = getStringArray(Res.array.fmt_months_genitive).getOrElse(at.month.number - 1) { "" }
            if (at.year == today.year) getString(Res.string.editor_saved_date, at.day, month, time)
            else getString(Res.string.editor_saved_date_year, at.day, month, at.year, time)
        }
    }
}
