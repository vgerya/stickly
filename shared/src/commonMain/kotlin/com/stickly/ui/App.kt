package com.stickly.ui

import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.stickly.ui.photo.LocalPhotos
import com.stickly.res.actions_export_none
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stickly.core.engine.ReminderService
import com.stickly.core.model.Completion
import com.stickly.core.model.Folder
import com.stickly.res.Res
import com.stickly.res.message_already_done
import com.stickly.res.message_deleted
import com.stickly.res.message_deleted_many
import com.stickly.res.message_done
import com.stickly.res.message_done_many
import com.stickly.res.message_failed
import com.stickly.res.message_folder_deleted
import com.stickly.res.message_folder_deleted_many
import com.stickly.res.message_gone
import com.stickly.res.message_moved
import com.stickly.res.message_moved_many
import com.stickly.res.message_moved_out
import com.stickly.res.message_skipped
import com.stickly.res.message_skipped_many
import com.stickly.res.message_skipped_short
import com.stickly.res.message_undo
import com.stickly.res.message_undo_many
import com.stickly.res.place_no_maps
import com.stickly.res.tab_calendar
import com.stickly.res.tab_groups
import com.stickly.res.tab_list
import com.stickly.res.tab_list_badge
import com.stickly.ui.calendar.CalendarScreen
import com.stickly.ui.components.SticklyNavItem
import com.stickly.ui.components.SticklyNavigationBar
import com.stickly.ui.components.SticklySnackbarHost
import com.stickly.ui.editor.EditorScreen
import com.stickly.ui.format.snoozedText
import com.stickly.ui.groups.AddExistingSheet
import com.stickly.ui.groups.GroupEditSheet
import com.stickly.ui.groups.GroupScreen
import com.stickly.ui.groups.GroupsScreen
import com.stickly.ui.groups.MoveSheet
import com.stickly.ui.list.ActionsSheet
import com.stickly.ui.list.ListActions
import com.stickly.ui.list.ListScreen
import com.stickly.ui.list.ReminderItem
import com.stickly.ui.list.ReminderListState
import com.stickly.ui.place.PlaceServices
import com.stickly.ui.calendar.CalendarServices
import com.stickly.ui.photo.PhotoServices
import com.stickly.ui.voice.VoiceServices
import com.stickly.ui.sound.SoundServices
import com.stickly.ui.settings.OnboardingScreen
import com.stickly.ui.settings.SettingsScreen
import com.stickly.ui.snooze.SnoozeSheet
import com.stickly.ui.theme.SticklyTheme
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Что UI просит у платформы. Реализация — в androidApp / iosApp. */
interface PlatformBridge {
    /** Проблемы, мешающие напоминаниям висеть (разрешения, батарея). Пусто — всё хорошо. */
    fun reliabilityIssues(): List<ReliabilityIssue>
    fun fix(issue: ReliabilityIssue)

    /** Версия для «О приложении»; null — не показывать. */
    val appVersion: String? get() = null

    /** Лаунчер умеет закреплять виджет по просьбе приложения. */
    val canAddWidget: Boolean get() = false
    fun addWidget(folderId: Long? = null) {}

    /** Система умеет задать язык отдельно для приложения. */
    val canChooseLanguage: Boolean get() = false
    fun chooseLanguage() {}

    /** Карта и поиск мест; null — место можно вписать только словами. */
    val places: PlaceServices? get() = null

    /** Выбор звука; null — звенит как решит система. */
    val sounds: SoundServices? get() = null

    val photos: PhotoServices? get() = null
    val voice: VoiceServices? get() = null
    val calendar: CalendarServices? get() = null
}
enum class ReliabilityIssue { NOTIFICATIONS_DISABLED, EXACT_ALARMS_DISABLED, BATTERY_RESTRICTED }

/** С чем открыть новое напоминание: «Поделиться» из другого приложения или голос. */
data class NewDraft(val text: String = "", val notes: String = "", val photos: List<String> = emptyList(), val listen: Boolean = false)

/** Куда открыть приложение извне (тап по уведомлению, ярлык). */
sealed interface DeepLink {
    data class Open(val reminderId: Long) : DeepLink
    data class Snooze(val reminderId: Long) : DeepLink
    /** [folderId] — сразу в этой группе; такой уже нет — без группы. */
    data class New(val folderId: Long? = null, val draft: NewDraft? = null) : DeepLink
}

@Composable
fun SticklyApp(
    service: ReminderService,
    bridge: PlatformBridge,
    deepLink: DeepLink? = null,
    onDeepLinkHandled: () -> Unit = {},
) = SticklyTheme {
    val vm = viewModel { AppViewModel(service) }
    val nav = rememberNavigator()
    val list by vm.list.collectAsStateWithLifecycle()
    var issues by remember(bridge) { mutableStateOf(bridge.reliabilityIssues()) }
    var onboardingPostponed by rememberSaveable { mutableStateOf(false) }

    LifecycleResumeEffect(bridge, vm) {
        issues = bridge.reliabilityIssues()
        vm.onResume()
        onPauseOrDispose { }
    }

    val handled by rememberUpdatedState(onDeepLinkHandled)
    val saved = rememberSaveableStateHolder()
    val close = { key: Int ->
        nav.close(key)
        saved.removeState(key)
        vm.clearStore(key)
    }
    LaunchedEffect(deepLink) {
        if (deepLink == null) return@LaunchedEffect
        openDeepLink(deepLink, service, nav, vm, close)
        handled()
    }

    CompositionLocalProvider(LocalPhotos provides bridge.photos) { Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        if (ReliabilityIssue.NOTIFICATIONS_DISABLED in issues && !onboardingPostponed) {
            OnboardingScreen({ bridge.fix(ReliabilityIssue.NOTIFICATIONS_DISABLED) }, { onboardingPostponed = true })
        } else {
            Screens(service, bridge, vm, nav, list, issues, saved, close)
        }
    } }
}

private suspend fun openDeepLink(link: DeepLink, service: ReminderService, nav: Navigator, vm: AppViewModel, close: (Int) -> Unit) {
    // Открытый редактор не закрываем: в нём может быть несохранённый черновик.
    fun showList() {
        (nav.top as? Overlay.Settings)?.let { nav.close(it.key) }
        nav.sheet = null
        nav.tab = Tab.LIST
    }
    when (link) {
        is DeepLink.New -> { nav.sheet = null; nav.openNewFromLink(link.folderId, link.draft)?.let(close) }
        is DeepLink.Open -> if (service.get(link.reminderId) != null) {
            nav.sheet = null
            nav.openEditor(link.reminderId)
        } else {
            showList()
            vm.post(AppMessage.Gone)
        }
        is DeepLink.Snooze -> {
            val reminder = service.get(link.reminderId)
            showList()
            when {
                reminder == null -> vm.post(AppMessage.Gone)
                reminder.next == null -> vm.post(AppMessage.AlreadyDone)
                else -> nav.sheet = Sheet(Sheet.Kind.SNOOZE, link.reminderId)
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Screens(
    service: ReminderService, bridge: PlatformBridge, vm: AppViewModel, nav: Navigator, list: ReminderListState?, issues: List<ReliabilityIssue>,
    saved: SaveableStateHolder, close: (Int) -> Unit,
) {
    val top = nav.top
    var barHeight by remember { mutableIntStateOf(0) }

    // Объявлены раньше экранов: их собственные обработчики «Назад» важнее.
    BackHandler(top == null && nav.tab != Tab.LIST) { nav.tab = Tab.LIST }
    BackHandler(top != null) { if (top != null) close(top.key) }

    Box(Modifier.fillMaxSize()) {
        if (top == null) {
            Tabs(service, bridge, vm, nav, list, issues, saved) { barHeight = it }
        } else saved.SaveableStateProvider(top.key) {
            val owner = remember(top.key) {
                object : ViewModelStoreOwner { override val viewModelStore: ViewModelStore = vm.storeFor(top.key) }
            }
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                when (top) {
                    is Overlay.Settings -> SettingsScreen(
                        issues, bridge.appVersion, bridge::fix, { close(top.key) }, onAddWidget = if (bridge.canAddWidget) ({ bridge.addWidget() }) else null,
                        onChooseLanguage = if (bridge.canChooseLanguage) bridge::chooseLanguage else null, sounds = bridge.sounds, calendar = bridge.calendar,
                    )
                    is Overlay.Group -> GroupScreen(
                        list, top.folderId, listActions(vm, nav, bridge, top.folderId),
                        onBack = { close(top.key) },
                        onEdit = { top.folderId?.let { nav.sheet = Sheet(Sheet.Kind.GROUP_EDIT, it) } },
                        onDelete = { top.folderId?.let(vm::deleteFolder) },
                        onAddExisting = { top.folderId?.let { nav.sheet = Sheet(Sheet.Kind.GROUP_ADD, it) } },
                        onAddWidget = if (bridge.canAddWidget) ({ bridge.addWidget(top.folderId) }) else null,
                    )
                    is Overlay.Editor -> EditorScreen(
                        service, top.reminderId, top.date,
                        onClose = { close(top.key) },
                        onMessage = { vm.post(AppMessage.Text(it)) },
                        onSnooze = { nav.sheet = Sheet(Sheet.Kind.SNOOZE, it, editorKey = top.key) },
                        onCompleted = vm::onCompleted,
                        onDeleted = vm::onDeleted,
                        onCreateFolder = vm::saveFolder,
                        initialFolderId = top.folderId,
                        onDirtyChange = { nav.reportDirty(top.key, it) },
                        places = bridge.places, sounds = bridge.sounds,
                        photos = bridge.photos, voice = bridge.voice, shared = nav.draftOf(top.key),
                    )
                }
            }
        }
        // Один снекбар на всё приложение: смена вкладки или экрана не отнимает «Отменить». Стоит над FAB и кнопками редактора.
        val bottom = if (top == null) WindowInsets(bottom = barHeight) else WindowInsets.navigationBars
        val gap = when (top) { null -> 80.dp; is Overlay.Editor -> 72.dp; is Overlay.Settings -> 0.dp; is Overlay.Group -> 80.dp }
        AppSnackbar(vm, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.ime.union(bottom).only(WindowInsetsSides.Bottom)).padding(bottom = gap))
    }
    Sheets(service, vm, nav, list, bridge.places, bridge.sounds, bridge.calendar, close)
}

/** Действия карточек одинаковы в «Списке» и в группе; [folderId] — куда попадёт созданное отсюда. */
@Composable
private fun listActions(vm: AppViewModel, nav: Navigator, bridge: PlatformBridge, folderId: Long? = null): ListActions =
    remember(vm, nav, bridge, folderId) {
        object : ListActions {
            override fun open(id: Long) = nav.openEditor(id)
            override val onSpeak: (() -> Unit)? = if (bridge.voice?.available == true) ({ nav.openEditor(null, folderId = folderId, draft = NewDraft(listen = true)) }) else null
            override fun create() = nav.openEditor(null, folderId = folderId)
            override fun complete(item: ReminderItem) = vm.complete(item.id, item.occurrence)
            override fun snooze(id: Long) { nav.sheet = Sheet(Sheet.Kind.SNOOZE, id) }
            override fun more(id: Long) { nav.sheet = Sheet(Sheet.Kind.ACTIONS, id) }
            override fun restore(completion: Completion) = vm.restore(completion)
            override fun settings() = nav.openSettings()
            override fun acknowledgeRecovery() = vm.acknowledgeRecovery()
            override fun fix(issue: ReliabilityIssue) = bridge.fix(issue)
        }
    }

@Composable
private fun Tabs(
    service: ReminderService, bridge: PlatformBridge, vm: AppViewModel, nav: Navigator,
    list: ReminderListState?, issues: List<ReliabilityIssue>, saved: SaveableStateHolder, onBarHeight: (Int) -> Unit,
) {
    val pinned = list?.pinned?.size ?: 0
    val recovery by vm.recovery.collectAsStateWithLifecycle()
    val actions = listActions(vm, nav, bridge)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            SticklyNavigationBar(
                listOf(
                    SticklyNavItem(stringResource(Res.string.tab_list), Icons.Rounded.PushPin, pinned, stringResource(Res.string.tab_list_badge, pinned)),
                    SticklyNavItem(stringResource(Res.string.tab_calendar), Icons.Rounded.CalendarMonth),
                    SticklyNavItem(stringResource(Res.string.tab_groups), Icons.Rounded.Folder),
                ),
                nav.tab.ordinal, { nav.tab = Tab.entries[it] },
                Modifier.onSizeChanged { onBarHeight(it.height) },
            )
        },
    ) { inner ->
        saved.SaveableStateProvider(nav.tab.name) {
            when (nav.tab) {
                Tab.LIST -> ListScreen(list, issues.minOrNull(), recovery, actions, Modifier.padding(inner).consumeWindowInsets(inner))
                Tab.GROUPS -> GroupsScreen(
                    list, nav::openGroup, { nav.sheet = Sheet(Sheet.Kind.GROUP_NEW, 0) }, Modifier.padding(inner).consumeWindowInsets(inner),
                )
                Tab.CALENDAR -> Box(Modifier.consumeWindowInsets(inner)) {
                    CalendarScreen(
                        service, PaddingValues(bottom = inner.calculateBottomPadding()),
                        onOpen = actions::open, onSnooze = actions::snooze, onComplete = { id, occurrence -> vm.complete(id, occurrence) },
                        onActions = actions::more, onNew = { nav.openEditor(null, it) }, onRestore = actions::restore,
                    )
                }
            }
        }
    }
}

@Composable
private fun Sheets(service: ReminderService, vm: AppViewModel, nav: Navigator, list: ReminderListState?, places: PlaceServices?, sounds: SoundServices?, calendar: CalendarServices?, closeScreen: (Int) -> Unit) {
    val sheet = nav.sheet ?: return
    if (sheet.kind == Sheet.Kind.GROUP_NEW || sheet.kind == Sheet.Kind.GROUP_EDIT || sheet.kind == Sheet.Kind.GROUP_ADD) {
        GroupSheets(sheet, vm, nav, list, sounds)
        return
    }
    val noMaps = stringResource(Res.string.place_no_maps)
    val noCalendar = stringResource(Res.string.actions_export_none)
    val scope = rememberCoroutineScope()
    // Снимок на момент открытия: пока лист уезжает, напоминание уже может стать другим или исчезнуть.
    var shown by remember(sheet) { mutableStateOf<ReminderItem?>(null) }
    val item = shown ?: list?.find(sheet.targetId)?.also { shown = it }
    if (item == null) {
        if (list != null) LaunchedEffect(sheet) { delay(2_000); nav.dismiss(sheet) }
        return
    }
    when (sheet.kind) {
        Sheet.Kind.SNOOZE -> SnoozeSheet(
            item.title, item.recurrence != null, service::now, service.timeZone(),
            onDismiss = { nav.dismiss(sheet) },
            onSnooze = {
                vm.snooze(item.id, item.occurrence, it)
                sheet.editorKey?.let(closeScreen)
            },
        )
        Sheet.Kind.ACTIONS -> ActionsSheet(
            item,
            onDismiss = { nav.dismiss(sheet) },
            onDone = { vm.complete(item.id, item.occurrence) },
            onSnooze = { nav.sheet = Sheet(Sheet.Kind.SNOOZE, item.id) },
            onSkip = { vm.complete(item.id, item.occurrence, skipped = true) },
            onRestore = { item.restore?.let(vm::restore) },
            onMove = { nav.sheet = Sheet(Sheet.Kind.MOVE, item.id) },
            onEdit = { nav.dismiss(sheet); nav.openEditor(item.id) },
            onDelete = { vm.delete(item.id) },
            onOpenPlace = item.place?.takeIf { it.point != null && places != null }?.let { place ->
                { if (places?.openInMaps(place) == false) vm.post(AppMessage.Text(noMaps)) }
            },
            onExport = calendar?.takeIf { item.occurrence != null }?.let { target ->
                { scope.launch { service.get(item.id)?.let { if (!target.export(it)) vm.post(AppMessage.Text(noCalendar)) } } }
            },
        )
        Sheet.Kind.MOVE -> MoveSheet(
            item, list?.folders.orEmpty(), { nav.dismiss(sheet) }, vm::saveFolder, { vm.moveToFolder(listOf(item.id), it) },
        )
        Sheet.Kind.GROUP_NEW, Sheet.Kind.GROUP_EDIT, Sheet.Kind.GROUP_ADD -> Unit // выше, в GroupSheets
    }
}

@Composable
private fun GroupSheets(sheet: Sheet, vm: AppViewModel, nav: Navigator, list: ReminderListState?, sounds: SoundServices?) {
    val state = list ?: return
    var shown by remember(sheet) { mutableStateOf<Folder?>(null) }
    val folder = shown ?: state.folder(sheet.targetId)?.also { shown = it }
    val dismiss = { nav.dismiss(sheet) }
    when {
        // Из созданной группы сразу видно, как её наполнить.
        sheet.kind == Sheet.Kind.GROUP_NEW -> GroupEditSheet(null, state.folders, dismiss, vm::saveFolder, nav::openGroup, sounds)
        folder == null -> LaunchedEffect(sheet) { nav.dismiss(sheet) }
        sheet.kind == Sheet.Kind.GROUP_EDIT -> GroupEditSheet(folder, state.folders, dismiss, vm::saveFolder, {}, sounds)
        else -> AddExistingSheet(folder, state, dismiss) { vm.moveToFolder(it, folder) }
    }
}

@Composable
private fun AppSnackbar(vm: AppViewModel, modifier: Modifier) {
    val posted by vm.message.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    val text = posted?.let { messageText(it.message) }
    val undoCount = (posted?.message as? AppMessage.Undoable)?.actions?.size ?: 0
    val undo = when (undoCount) {
        0 -> null
        1 -> stringResource(Res.string.message_undo)
        else -> stringResource(Res.string.message_undo_many, undoCount)
    }
    LaunchedEffect(posted?.id) {
        val current = posted ?: return@LaunchedEffect
        val result = host.showSnackbar(text.orEmpty(), undo, duration = if (undo != null) SnackbarDuration.Long else SnackbarDuration.Short)
        vm.messageClosed(current, undo = result == SnackbarResult.ActionPerformed)
    }
    SticklySnackbarHost(host, modifier.widthIn(max = 600.dp))
}

@Composable
private fun messageText(message: AppMessage): String = when (message) {
    is AppMessage.Text -> message.text
    is AppMessage.Snoozed -> snoozedText(message.until, message.today)
    AppMessage.Gone -> stringResource(Res.string.message_gone)
    AppMessage.AlreadyDone -> stringResource(Res.string.message_already_done)
    AppMessage.Failed -> stringResource(Res.string.message_failed)
    is AppMessage.Undoable -> undoText(message.actions)
}

/** «Напоминание удалено», «Выполнено: 2», «Удалено: 1, выполнено: 1». */
@Composable
private fun undoText(actions: List<UndoAction>): String {
    val done = actions.count { it is UndoAction.Closed && !it.completion.skipped }
    val skipped = actions.count { it is UndoAction.Closed && it.completion.skipped }
    val deleted = actions.count { it is UndoAction.Deleted }
    val folders = actions.count { it is UndoAction.FolderDeleted }
    val moves = actions.filterIsInstance<UndoAction.Moved>()
    val moved = moves.flatMapTo(HashSet()) { it.from.keys }.size // одно и то же могли переложить дважды
    if (moves.size == 1 && actions.size == 1) {
        val name = moves.single().to?.name ?: return stringResource(Res.string.message_moved_out)
        return stringResource(Res.string.message_moved, name)
    }
    return when (actions.size) {
        moves.size -> stringResource(Res.string.message_moved_many, moved)
        deleted -> oneOrMany(deleted, Res.string.message_deleted, Res.string.message_deleted_many)
        folders -> oneOrMany(folders, Res.string.message_folder_deleted, Res.string.message_folder_deleted_many)
        done -> oneOrMany(done, Res.string.message_done, Res.string.message_done_many)
        skipped -> oneOrMany(skipped, Res.string.message_skipped, Res.string.message_skipped_many)
        else -> listOfNotNull(
            if (deleted > 0) stringResource(Res.string.message_deleted_many, deleted) else null,
            if (folders > 0) stringResource(Res.string.message_folder_deleted_many, folders) else null,
            if (done > 0) stringResource(Res.string.message_done_many, done) else null,
            if (moved > 0) stringResource(Res.string.message_moved_many, moved) else null,
            if (skipped > 0) stringResource(Res.string.message_skipped_short, skipped) else null,
        ).joinToString(", ").lowercase().replaceFirstChar { it.uppercaseChar() }
    }
}

@Composable
private fun oneOrMany(count: Int, one: StringResource, many: StringResource): String =
    if (count == 1) stringResource(one) else stringResource(many, count)
