package com.stickly.ui.editor

import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.stickly.core.phrase.PhraseParser
import com.stickly.ui.NewDraft
import com.stickly.ui.photo.PhotoServices
import com.stickly.ui.photo.PhotosIsland
import com.stickly.ui.voice.VoiceServices
import com.stickly.ui.components.IslandDivider
import com.stickly.ui.format.shortDate
import com.stickly.res.place_not_allowed
import com.stickly.res.place_deadline
import com.stickly.res.place_access_title
import com.stickly.res.place_access_text
import com.stickly.res.place_access_continue
import com.stickly.res.place_access_later
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stickly.core.engine.ReminderEngine
import com.stickly.core.engine.ReminderService
import com.stickly.core.engine.SaveFolderResult
import com.stickly.core.model.Completion
import com.stickly.core.model.DeletedReminder
import com.stickly.core.model.Folder
import com.stickly.core.model.Place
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
import com.stickly.res.place_no_maps
import com.stickly.res.sound_title
import com.stickly.ui.calendar.rememberNow
import com.stickly.ui.components.AdaptiveButtonRow
import com.stickly.ui.components.HeaderAction
import com.stickly.ui.components.Island
import com.stickly.ui.components.LargeTitleScaffold
import com.stickly.ui.components.SettingRow
import com.stickly.ui.components.SticklyButton
import com.stickly.ui.components.SticklyButtonStyle
import com.stickly.ui.components.SticklyChip
import com.stickly.ui.format.timeText
import com.stickly.ui.place.PlacePicker
import com.stickly.ui.place.PlaceServices
import com.stickly.ui.sound.SoundServices
import com.stickly.ui.sound.InheritedSound
import com.stickly.ui.sound.SoundSheet
import com.stickly.ui.sound.soundName
import com.stickly.ui.theme.SticklySpacing
import com.stickly.ui.theme.SticklyTheme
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
    onCreateFolder: suspend (Folder) -> SaveFolderResult?,
    initialFolderId: Long? = null,
    onDirtyChange: (Boolean) -> Unit = {},
    /** null — карты и поиска нет, место только словами. */
    places: PlaceServices? = null,
    /** null — платформа звуков не выбирает. */
    sounds: SoundServices? = null,
    photos: PhotoServices? = null,
    voice: VoiceServices? = null,
    /** С чем открыли новое: присланное из другого приложения или просьба сразу слушать. */
    shared: NewDraft? = null,
) {
    val now by rememberNow(service)
    val zone = service.timeZone()
    val focus = LocalFocusManager.current
    val isNew = reminderId == null

    // Черновик и то, с чего начали: оба переживают поворот и гибель процесса.
    var baseline by rememberSaveable(reminderId, stateSaver = DraftSaver) {
        mutableStateOf(if (isNew) EditorState.new(service.now(), zone, initialDate) else null)
    }
    var draft by rememberSaveable(reminderId, stateSaver = DraftSaver) {
        mutableStateOf(
            if (shared == null) baseline
            else baseline?.withText(shared.text, service.now().toLocalDateTime(zone))?.withNotes(shared.notes)?.copy(photos = shared.photos),
        )
    }
    val scope = rememberCoroutineScope()
    fun speak() {
        focus.clearFocus()
        scope.launch {
            val said = voice?.listen() ?: return@launch
            // Уже набранное название не теряем, если сказали только дату: «завтра в девять».
            val base = draft ?: return@launch
            val phrase = PhraseParser.parse(said, service.now().toLocalDateTime(zone))
            draft = if (phrase != null && phrase.title.isEmpty()) base.withPhrase(phrase.copy(title = base.title)) else base.withText(said, service.now().toLocalDateTime(zone))
        }
    }
    var listened by rememberSaveable(reminderId) { mutableStateOf(shared?.listen != true) }
    LaunchedEffect(Unit) { if (!listened) { listened = true; speak() } }
    LaunchedEffect(reminderId) {
        if (reminderId != null && draft == null) {
            val stored = service.get(reminderId)
            if (stored == null) onClose() else {
                baseline = EditorState.from(stored)
                draft = baseline
            }
        }
    }
    // Новое из экрана группы или виджета: сразу в этой группе и её цвета. Группы уже нет — обычный редактор.
    val folders by service.folders.collectAsState(null)
    var folderApplied by rememberSaveable(reminderId) { mutableStateOf(!isNew || initialFolderId == null) }
    LaunchedEffect(folders) {
        val known = folders ?: return@LaunchedEffect
        if (folderApplied) return@LaunchedEffect
        folderApplied = true
        val folder = known.firstOrNull { it.id == initialFolderId } ?: return@LaunchedEffect
        baseline = baseline?.withFolder(folder)
        draft = draft?.withFolder(folder)
    }
    // Пока редактор открыт, «Выполнено» могли нажать в шторке, поэтому следим за текущим состоянием.
    val reminders by service.reminders.collectAsState(null)
    val history by service.history.collectAsState(null)
    val stored = reminders?.find { it.id == reminderId }

    var expanded by rememberSaveable(reminderId) { mutableStateOf<EditorSection?>(null) }
    var leaving by rememberSaveable(reminderId) { mutableStateOf(false) }
    val vm = viewModel(key = "editor-$reminderId") { EditorViewModel(service) }
    val busy by vm.busy.collectAsState()
    val outcome by vm.outcome.collectAsState()
    val savedId by vm.savedId.collectAsState()
    // Дублируется в черновик: переживает и гибель процесса между сохранением и закрытием экрана.
    var createdId by rememberSaveable(reminderId) { mutableStateOf<Long?>(null) }
    LaunchedEffect(savedId) { if (savedId != null) createdId = savedId }

    LaunchedEffect(outcome) {
        val result = outcome ?: return@LaunchedEffect
        when (result) {
            is EditorOutcome.Saved -> onMessage(savedMessage(service, result.reminder))
            is EditorOutcome.Completed -> result.completion?.let(onCompleted)
            is EditorOutcome.Restored -> onMessage(savedMessage(service, result.reminder))
            is EditorOutcome.Deleted -> result.deleted?.let(onDeleted)
            EditorOutcome.Failed -> onMessage(getString(Res.string.editor_failed))
        }
        vm.handled(result)
        if (result != EditorOutcome.Failed && result !is EditorOutcome.Restored) onClose()
    }

    fun save() {
        draft?.takeIf { it.canSave }?.let { vm.save(reminderId ?: createdId, it) }
    }

    val dirty = draft?.let { d -> baseline?.let(d::differsFrom) } ?: false
    SideEffect { onDirtyChange(dirty) }
    fun requestClose() {
        if (busy) return
        focus.clearFocus()
        if (dirty) leaving = true else onClose()
    }
    BackHandler { requestClose() }

    // Выбор места — поверх редактора, но внутри него: черновик никуда не девается.
    var pickingPlace by rememberSaveable(reminderId) { mutableStateOf(false) }
    val screens = rememberSaveableStateHolder()
    if (pickingPlace) {
        PlacePicker(
            places, draft?.place, remember(reminders) { Place.recent(reminders.orEmpty()) }, zone.id,
            onBack = { pickingPlace = false },
            onPick = { place -> draft = draft?.copy(place = Place.clean(place)); pickingPlace = false },
        )
        return
    }

    // Объяснение перед запросом геолокации «Всегда»: без него Android и магазин вправе отказать.
    var asking by remember { mutableStateOf(false) }
    var pickingSound by rememberSaveable(reminderId) { mutableStateOf(false) }
    val pinned = stored != null && ReminderEngine.isPinned(stored, now, zone)
    val noMaps = stringResource(Res.string.place_no_maps)
    screens.SaveableStateProvider("form") { LargeTitleScaffold(
        title = stringResource(if (isNew) Res.string.editor_title_new else Res.string.editor_title_edit),
        collapsible = false,
        onBack = ::requestClose,
        actions = {
            if (reminderId != null) HeaderAction(Icons.Rounded.Delete, stringResource(Res.string.editor_delete), {
                vm.delete(reminderId)
            })
        },
        bottomBar = {
            BottomBar(
                canSave = draft?.canSave == true && !busy,
                onCancel = ::requestClose,
                onSave = ::save,
                // С несохранёнными правками сначала нужно решить их судьбу.
                onDone = if (stored == null || !pinned || dirty) null else ({
                    vm.complete(stored.id, stored.next)
                }),
                onSnooze = if (stored == null || !pinned || dirty) null else ({ onSnooze(stored.id) }),
            )
        },
    ) { inner ->
        val form = draft ?: return@LargeTitleScaffold
        val nameFocus = remember { FocusRequester() }
        var focused by rememberSaveable { mutableStateOf(!isNew) }
        LaunchedEffect(Unit) {
            if (!focused && shared == null) { focused = true; nameFocus.requestFocus() }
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
                val today = now.toLocalDateTime(zone)
                val phrase = remember(form.title, today.date, isNew) { if (isNew) PhraseParser.parse(form.title, today)?.takeIf { it.title.isNotEmpty() } else null }
                NameIsland(form, update, nameFocus, phrase, today.date, onSpeak = if (isNew && voice?.available == true) ::speak else null)
                if (isNew) QuickTimes(form, now.toLocalDateTime(zone)) { update(form.withQuick(it, service.now(), zone)) }
                WhenIsland(form, baseline ?: form, stored, isNew, now, zone, expanded, toggle, update)
                RepeatIsland(form, now.toLocalDateTime(zone).date, expanded, toggle, update)
                Island {
                    NagRow(form, expanded, toggle, update)
                    if (sounds != null) {
                        val default by sounds.default.collectAsState()
                        IslandDivider()
                        SettingRow(
                            stringResource(Res.string.sound_title), icon = Icons.Rounded.MusicNote, value = soundName(form.sound ?: folders?.find { it.id == form.folderId }?.sound ?: default),
                            onClick = { focus.clearFocus(); pickingSound = true },
                        )
                    }
                }
                val watch = places?.takeIf { it.canWatch && form.place?.point != null }
                val allowed = remember(form.placeTrigger, asking, now) { watch?.watchAllowed() == true }
                PlaceIsland(
                    form.place,
                    onPick = { focus.clearFocus(); pickingPlace = true },
                    onRemove = { update(form.copy(place = null, placeTrigger = null)) },
                    onOpen = form.place?.takeIf { it.point != null && places != null }?.let { place ->
                        { if (places?.openInMaps(place) == false) onMessage(noMaps) }
                    },
                    trigger = form.placeTrigger,
                    onTrigger = if (watch == null) null else ({ value ->
                        val start = baseline
                        update(form.withPlaceTrigger(value, isNew && start != null && form.date == start.date && form.time == start.time, today.date))
                        if (value != null && !watch.watchAllowed()) asking = true
                    }),
                    triggerText = when {
                        form.placeTrigger == null -> null
                        !allowed -> stringResource(Res.string.place_not_allowed)
                        else -> stringResource(Res.string.place_deadline, shortDate(form.date, today.date) + ", " + timeText(form.time))
                    },
                    onAllow = if (form.placeTrigger != null && !allowed) ({ asking = true }) else null,
                )
                // Группа создаётся, пока экран живёт дальше, поэтому выбор применяем к текущему черновику, а не к прежнему.
                FolderIsland(form, folders.orEmpty(), expanded, toggle, { folder -> draft = draft?.withFolder(folder) }, onCreateFolder)
                NotesIsland(form, update)
                if (photos != null) PhotosIsland(photos, form.photos, { change -> draft = draft?.let { it.copy(photos = change(it.photos)) } }, onMessage)
                val records = history?.filter { it.reminderId == reminderId }.orEmpty()
                if (records.isNotEmpty()) HistoryIsland(records, form.allDay, now.toLocalDateTime(zone).date, expanded, toggle, vm::restore)
            }
        }
    } }

    if (pickingSound && sounds != null) SoundSheet(
        draft?.sound, sounds,
        inherited = folders?.find { it.id == draft?.folderId }?.let { f -> f.sound?.let { InheritedSound(it, f.name) } }
            ?: InheritedSound(sounds.default.collectAsState().value),
        onSelect = { draft = draft?.copy(sound = it) }, onDismiss = { pickingSound = false },
    )
    if (asking && places != null) PlaceAccessDialog(
        onContinue = { asking = false; scope.launch { if (!places.allowWatch()) places.openPermissions() } },
        onDismiss = { asking = false },
    )
    if (leaving) LeaveDialog(
        canSave = draft?.canSave == true,
        onSave = { leaving = false; save() },
        onDiscard = { leaving = false; onClose() },
        onStay = { leaving = false },
    )
}

/** Растягивает содержимое на [side] за боковые отступы родителя. */
private fun Modifier.bleed(side: Dp) = layout { measurable, constraints ->
    val extra = side.roundToPx()
    val width = constraints.maxWidth + extra * 2
    val item = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, item.height) { item.place(-extra, 0) }
}

@Composable
private fun QuickTimes(form: EditorState, now: LocalDateTime, onPick: (QuickTime) -> Unit) {
    val options = EditorState.quickOptions(now)
    // Одна прокручиваемая строка до самых краёв экрана: дата, время и повтор остаются на виду.
    Row(
        Modifier.bleed(SticklySpacing.screen).selectableGroup().horizontalScroll(rememberScrollState()).padding(horizontal = SticklySpacing.screen),
        horizontalArrangement = Arrangement.spacedBy(SticklySpacing.s),
    ) { options.forEach { SticklyChip(quickText(it), it == form.quick, { onPick(it) }) } }
}

@Composable
private fun BottomBar(canSave: Boolean, onCancel: () -> Unit, onSave: () -> Unit, onDone: (() -> Unit)?, onSnooze: (() -> Unit)?) {
    Box(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).navigationBarsPadding().imePadding()
            .padding(horizontal = SticklySpacing.m, vertical = SticklySpacing.s),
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

@Composable
private fun PlaceAccessDialog(onContinue: () -> Unit, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(Res.string.place_access_title)) },
    text = { Text(stringResource(Res.string.place_access_text)) },
    confirmButton = { SticklyButton(stringResource(Res.string.place_access_continue), onContinue) },
    dismissButton = { SticklyButton(stringResource(Res.string.place_access_later), onDismiss, style = SticklyButtonStyle.TEXT) },
)
