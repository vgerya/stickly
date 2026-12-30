package com.stickly.ui.groups

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import com.stickly.core.engine.SaveFolderResult
import com.stickly.core.model.Folder
import com.stickly.core.model.ReminderColor
import com.stickly.core.model.ReminderSound
import com.stickly.res.Res
import com.stickly.res.editor_cancel
import com.stickly.res.editor_save
import com.stickly.res.group_add
import com.stickly.res.group_add_count
import com.stickly.res.group_add_existing
import com.stickly.res.group_add_nothing
import com.stickly.res.group_edit
import com.stickly.res.group_move_title
import com.stickly.res.group_name_hint
import com.stickly.res.group_name_taken
import com.stickly.res.group_now_in
import com.stickly.res.groups_create
import com.stickly.res.groups_new
import com.stickly.res.groups_none
import com.stickly.res.sound_title
import com.stickly.ui.components.AdaptiveButtonRow
import com.stickly.ui.components.ChipGroup
import com.stickly.ui.components.ColorPicker
import com.stickly.ui.components.Island
import com.stickly.ui.components.SettingRow
import com.stickly.ui.components.SticklyBottomSheet
import com.stickly.ui.components.SticklyButton
import com.stickly.ui.components.SticklyButtonStyle
import com.stickly.ui.list.ReminderItem
import com.stickly.ui.list.ReminderListState
import com.stickly.ui.rememberSheetCloser
import com.stickly.ui.sound.InheritedSound
import com.stickly.ui.sound.SoundServices
import com.stickly.ui.sound.SoundSheet
import com.stickly.ui.sound.soundName
import com.stickly.ui.theme.SticklyShapes
import com.stickly.ui.theme.SticklySizes
import com.stickly.ui.theme.SticklySpacing
import com.stickly.ui.theme.SticklyTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Первый цвет, которого у групп ещё нет: соседние группы сразу различаются. */
internal fun freeColor(folders: List<Folder>): ReminderColor =
    ReminderColor.entries.firstOrNull { color -> folders.none { it.color == color } } ?: ReminderColor.entries[folders.size % ReminderColor.entries.size]

/** Создание ([folder] == null) и правка группы. */
@Composable
fun GroupEditSheet(
    folder: Folder?, folders: List<Folder>, onDismiss: () -> Unit,
    onSave: suspend (Folder) -> SaveFolderResult?, onSaved: (Long) -> Unit, sounds: SoundServices? = null,
) {
    val closer = rememberSheetCloser(onDismiss)
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val keyboard = LocalFocusManager.current
    var name by rememberSaveable { mutableStateOf(folder?.name.orEmpty()) }
    var color by rememberSaveable { mutableStateOf(folder?.color ?: freeColor(folders)) }
    var sound by rememberSaveable { mutableStateOf(folder?.sound?.encode()) }
    var pickingSound by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val taken = folders.any { it.id != folder?.id && Folder.sameName(it.name, name) }
    val valid = Folder.cleanName(name).isNotEmpty() && !taken

    fun save() {
        if (busy || !valid) return
        busy = true
        scope.launch {
            val result = onSave((folder ?: Folder(name = name)).copy(name = name, color = color, sound = ReminderSound.decode(sound)))
            busy = false
            if (result is SaveFolderResult.Saved) closer.close { onSaved(result.id) }
        }
    }
    // Один лист сменяет другой: стопка из двух путает, какой из них закрывает жест «назад».
    if (pickingSound && sounds != null) {
        SoundSheet(
            ReminderSound.decode(sound), sounds, InheritedSound(sounds.default.collectAsState().value),
            onSelect = { sound = it?.encode() }, onDismiss = { pickingSound = false },
        )
        return
    }
    SticklyBottomSheet(stringResource(if (folder == null) Res.string.groups_new else Res.string.group_edit), onDismiss, sheetState = closer.state) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = SticklySpacing.xl, end = SticklySpacing.xl, bottom = SticklySpacing.l),
            verticalArrangement = Arrangement.spacedBy(SticklySpacing.m),
        ) {
            GroupNameField(name, { name = it }, taken, ::save, Modifier.focusRequester(focus))
            ColorPicker(color, { color = it })
            if (sounds != null) {
                val default by sounds.default.collectAsState()
                Island(color = SticklyTheme.colors.inset) {
                    SettingRow(
                        stringResource(Res.string.sound_title), icon = Icons.Rounded.MusicNote,
                        value = soundName(ReminderSound.decode(sound) ?: default), onClick = { keyboard.clearFocus(); pickingSound = true },
                    )
                }
            }
            AdaptiveButtonRow {
                SticklyButton(stringResource(Res.string.editor_cancel), { closer.close {} }, style = SticklyButtonStyle.SECONDARY)
                SticklyButton(stringResource(if (folder == null) Res.string.groups_create else Res.string.editor_save), ::save, enabled = valid && !busy)
            }
        }
        if (folder == null && name.isEmpty()) LaunchedEffect(Unit) { focus.requestFocus() }
    }
}

@Composable
private fun GroupNameField(name: String, onChange: (String) -> Unit, taken: Boolean, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val hint = stringResource(Res.string.group_name_hint)
    Column(verticalArrangement = Arrangement.spacedBy(SticklySpacing.xs)) {
        val style = MaterialTheme.typography.titleLarge
        BasicTextField(
            name, { onChange(it.replace('\n', ' ').take(Folder.MAX_NAME_LENGTH)) },
            modifier.fillMaxWidth().semantics { contentDescription = hint },
            textStyle = style.copy(color = scheme.onSurface), singleLine = true, cursorBrush = SolidColor(scheme.primary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions { onDone() },
            decorationBox = { field ->
                Box(
                    Modifier.fillMaxWidth().clip(SticklyShapes.fab).background(SticklyTheme.colors.inset).heightIn(min = SticklySizes.row)
                        .padding(horizontal = SticklySpacing.l, vertical = SticklySpacing.s),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (name.isEmpty()) Text(hint, style = style, color = scheme.onSurfaceVariant)
                    field()
                }
            },
        )
        if (taken) Text(
            stringResource(Res.string.group_name_taken),
            Modifier.padding(horizontal = SticklySpacing.l).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium, color = scheme.error,
        )
    }
}

/**
 * Выбор группы на месте: «Без группы», группы, «Новая группа» с полем тут же. Общий для редактора и «В группу…».
 *
 * Название уже занято — выбирается существующая: пользователь хотел именно её.
 */
@Composable
fun GroupPicker(
    folders: List<Folder>, selectedId: Long?, onSelect: (Folder?) -> Unit,
    onCreate: suspend (Folder) -> SaveFolderResult?, modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val reveal = remember { BringIntoViewRequester() }
    var creating by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun create() {
        if (busy || Folder.cleanName(name).isEmpty()) return
        busy = true
        scope.launch {
            val folder = Folder(name = Folder.cleanName(name), color = freeColor(folders))
            val chosen = when (val result = onCreate(folder)) {
                is SaveFolderResult.Saved -> folder.copy(id = result.id)
                is SaveFolderResult.DuplicateName -> result.existing
                SaveFolderResult.InvalidName, null -> null
            }
            busy = false
            if (chosen != null) {
                creating = false
                name = ""
                onSelect(chosen)
            }
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(SticklySpacing.m)) {
        ChipGroup(
            listOf(stringResource(Res.string.groups_none)) + folders.map { it.name } + stringResource(Res.string.groups_new),
            // Группу могли удалить, пока экран открыт: тогда напоминание уже «Без группы».
            selectedIndex = if (creating) folders.size + 1 else folders.indexOfFirst { it.id == selectedId } + 1,
            onSelect = { index ->
                creating = index == folders.size + 1
                if (!creating) onSelect(folders.getOrNull(index - 1))
            },
        )
        if (creating) Column(Modifier.bringIntoViewRequester(reveal), verticalArrangement = Arrangement.spacedBy(SticklySpacing.m)) {
            GroupNameField(name, { name = it }, taken = false, onDone = ::create, modifier = Modifier.focusRequester(focus))
            SticklyButton(stringResource(Res.string.groups_create), ::create, Modifier.fillMaxWidth(), enabled = Folder.cleanName(name).isNotEmpty() && !busy)
            LaunchedEffect(Unit) {
                focus.requestFocus()
                delay(300) // клавиатура уже поднялась: показываем и поле, и кнопку под ним
                reveal.bringIntoView()
            }
        }
    }
}

/** «В группу…» из листа действий: тап по группе сразу перекладывает. */
@Composable
fun MoveSheet(
    item: ReminderItem, folders: List<Folder>, onDismiss: () -> Unit,
    onCreate: suspend (Folder) -> SaveFolderResult?, onMove: (Folder?) -> Unit,
) {
    val closer = rememberSheetCloser(onDismiss)
    SticklyBottomSheet(stringResource(Res.string.group_move_title), onDismiss, subtitle = item.title, sheetState = closer.state) {
        GroupPicker(
            folders, item.folderId, { folder -> closer.close { if (folder?.id != item.folderId) onMove(folder) } }, onCreate,
            Modifier.verticalScroll(rememberScrollState()).padding(start = SticklySpacing.xl, end = SticklySpacing.xl, bottom = SticklySpacing.xl),
        )
    }
}

private val IdsSaver = listSaver<Set<Long>, Long>({ it.toList() }, { it.toSet() })

/** «Добавить существующие»: всё, чего в группе ещё нет, с галочками. */
@Composable
fun AddExistingSheet(folder: Folder, state: ReminderListState, onDismiss: () -> Unit, onAdd: (Set<Long>) -> Unit) {
    val closer = rememberSheetCloser(onDismiss)
    val options = remember(state, folder.id) { state.all.filter { it.folderId != folder.id } }
    var chosen by rememberSaveable(stateSaver = IdsSaver) { mutableStateOf(emptySet()) }
    // Пока лист открыт, напоминание могли удалить.
    val valid = options.mapNotNullTo(LinkedHashSet()) { o -> o.id.takeIf { it in chosen } }
    SticklyBottomSheet(stringResource(Res.string.group_add_existing), onDismiss, subtitle = folder.name, sheetState = closer.state) {
        if (options.isEmpty()) {
            Text(
                stringResource(Res.string.group_add_nothing), Modifier.padding(horizontal = SticklySpacing.xl, vertical = SticklySpacing.l),
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SticklyBottomSheet
        }
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(options, key = { it.id }) { item ->
                OptionRow(item, item.id in chosen) { chosen = if (it) chosen + item.id else chosen - item.id }
            }
        }
        SticklyButton(
            if (valid.isEmpty()) stringResource(Res.string.group_add) else stringResource(Res.string.group_add_count, valid.size),
            { closer.close { onAdd(valid) } },
            Modifier.fillMaxWidth().padding(horizontal = SticklySpacing.xl, vertical = SticklySpacing.m), enabled = valid.isNotEmpty(),
        )
    }
}

@Composable
private fun OptionRow(item: ReminderItem, checked: Boolean, onChange: (Boolean) -> Unit) {
    val type = MaterialTheme.typography
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange).heightIn(min = SticklySizes.row)
            .padding(horizontal = SticklySpacing.xl, vertical = SticklySpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onCheckedChange = null)
        Spacer(Modifier.width(SticklySpacing.l))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = type.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.folderName != null) Text(
                stringResource(Res.string.group_now_in, item.folderName), style = type.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
