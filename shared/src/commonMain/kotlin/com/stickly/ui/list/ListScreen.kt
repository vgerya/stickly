package com.stickly.ui.list

import com.stickly.ui.format.placeText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import com.stickly.core.data.StorageRecovery
import com.stickly.core.model.Completion
import com.stickly.res.Res
import com.stickly.res.action_back
import com.stickly.res.list_clear_text
import com.stickly.res.list_clear_title
import com.stickly.res.list_create
import com.stickly.res.list_done
import com.stickly.res.list_empty_text
import com.stickly.res.list_empty_title
import com.stickly.res.list_missed
import com.stickly.res.list_new
import com.stickly.res.list_nothing_pinned
import com.stickly.res.list_pinned_count
import com.stickly.res.list_search
import com.stickly.res.list_section_later
import com.stickly.res.list_section_today
import com.stickly.res.list_section_tomorrow
import com.stickly.res.list_section_week
import com.stickly.res.list_settings
import com.stickly.res.list_title
import com.stickly.res.recovery_lost
import com.stickly.res.recovery_ok
import com.stickly.res.recovery_restored
import com.stickly.res.recovery_title
import com.stickly.res.search_clear
import com.stickly.res.search_empty_text
import com.stickly.res.search_empty_title
import com.stickly.res.search_hint
import com.stickly.res.state_collapsed
import com.stickly.res.state_expanded
import com.stickly.res.timeline_all_day
import com.stickly.ui.ReliabilityIssue
import com.stickly.ui.components.EmptyIllustration
import com.stickly.ui.components.EmptyState
import com.stickly.ui.components.HeaderAction
import com.stickly.ui.components.Island
import com.stickly.ui.components.LargeTitleScaffold
import com.stickly.ui.components.NoticeCard
import com.stickly.ui.components.NowRow
import com.stickly.ui.components.RailMark
import com.stickly.ui.components.ReminderCard
import com.stickly.ui.components.ReminderCardState
import com.stickly.ui.components.SettingRow
import com.stickly.ui.components.SticklyFab
import com.stickly.ui.components.TimelineHeader
import com.stickly.ui.format.dayMonth
import com.stickly.ui.format.dayTitle
import com.stickly.ui.format.occurrenceText
import com.stickly.ui.format.recurrenceText
import com.stickly.ui.format.relativeText
import com.stickly.ui.format.snoozedText
import com.stickly.ui.format.timeText
import com.stickly.ui.screenSidePadding
import com.stickly.ui.settings.ReliabilityNotice
import com.stickly.ui.theme.SticklySizes
import com.stickly.ui.theme.SticklySpacing
import kotlinx.datetime.LocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Что умеет список; экран сам ничего не меняет. */
@Stable
interface ListActions {
    /** Сказать новое напоминание; null — распознавать нечем. */
    val onSpeak: (() -> Unit)? get() = null
    fun open(id: Long)
    fun create()
    fun complete(item: ReminderItem)
    fun snooze(id: Long)
    fun more(id: Long)
    fun restore(completion: Completion)
    fun settings()
    fun fix(issue: ReliabilityIssue)
    fun acknowledgeRecovery()
}

/** Экран «Список». [state] = null — ещё загружается; [issue] — самая важная проблема надёжности. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ListScreen(state: ReminderListState?, issue: ReliabilityIssue?, recovery: StorageRecovery?, actions: ListActions, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    val searching = query
    if (searching != null) {
        BackHandler(true) { query = null }
        SearchScreen(state, searching, { query = it }, { query = null }, actions, modifier)
    } else {
        MainList(state, issue, recovery, listState, { query = "" }, actions, modifier)
    }
}

@Composable
private fun MainList(
    state: ReminderListState?, issue: ReliabilityIssue?, recovery: StorageRecovery?, listState: LazyListState,
    onSearch: () -> Unit, actions: ListActions, modifier: Modifier,
) {
    var showDone by rememberSaveable { mutableStateOf(false) }
    LargeTitleScaffold(
        title = if (state == null) stringResource(Res.string.list_title) else dayTitle(state.today),
        modifier = modifier,
        subtitle = when {
            state == null -> "" // место под подпись занято сразу, чтобы список не прыгнул
            state.pinned.isEmpty() -> stringResource(Res.string.list_nothing_pinned)
            else -> pluralStringResource(Res.plurals.list_pinned_count, state.pinned.size, state.pinned.size)
        },
        actions = {
            HeaderAction(Icons.Rounded.Search, stringResource(Res.string.list_search), onSearch)
            HeaderAction(Icons.Rounded.Settings, stringResource(Res.string.list_settings), actions::settings)
        },
        floatingActionButton = { SticklyFab(stringResource(Res.string.list_new), actions::create, onSpeak = actions.onSpeak) },
    ) { inner ->
        val side = screenSidePadding()
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            state = listState,
            contentPadding = PaddingValues(start = side, end = side, bottom = SticklySpacing.listBottom),
            verticalArrangement = Arrangement.spacedBy(SticklySpacing.s),
        ) {
            // Пустой якорь: без него карточка, вернувшаяся в начало («Отменить», наступило время), осталась бы за верхним краем.
            item(key = "top", contentType = "top") { Box(Modifier.fillMaxWidth()) }
            if (recovery != null) item(key = "recovery", contentType = "issue") {
                NoticeCard(
                    stringResource(Res.string.recovery_title),
                    stringResource(if (recovery == StorageRecovery.RESTORED) Res.string.recovery_restored else Res.string.recovery_lost),
                    stringResource(Res.string.recovery_ok), actions::acknowledgeRecovery, Modifier.animateItem(), Icons.Rounded.Warning,
                )
            }
            if (issue != null) item(key = "issue", contentType = "issue") {
                ReliabilityNotice(issue, { actions.fix(issue) }, Modifier.animateItem())
            }
            if (state != null) sections(state, showDone, { showDone = !showDone }, actions)
        }
    }
}

/**
 * Висящие, предстоящие и выполненные. Общие для «Списка» и экрана группы.
 *
 * @param showFolder подписывать карточки группой.
 * @param empty что показать, если активных нет; null — обычное пустое состояние «Списка».
 */
internal fun LazyListScope.sections(
    state: ReminderListState, showDone: Boolean, onToggleDone: () -> Unit, actions: ListActions,
    showFolder: Boolean = true, empty: (@Composable LazyItemScope.() -> Unit)? = null,
) {
    if (state.pinned.isEmpty() && state.sections.isEmpty() && empty != null) item(key = "empty", contentType = "empty") { empty() }
    else if (state.pinned.isEmpty() && state.sections.isEmpty()) item(key = "empty", contentType = "empty") {
        val clear = state.done.isNotEmpty()
        EmptyState(
            stringResource(if (clear) Res.string.list_clear_title else Res.string.list_empty_title),
            stringResource(if (clear) Res.string.list_clear_text else Res.string.list_empty_text),
            Modifier.padding(vertical = SticklySpacing.xxl).animateItem(),
            illustration = if (clear) EmptyIllustration.ALL_CLEAR else EmptyIllustration.NO_REMINDERS,
            actionText = stringResource(Res.string.list_create),
            onAction = actions::create,
        )
    }
    // Ключи висящих и предстоящих различаются: иначе список прокрутился бы вслед за выполненной карточкой.
    items(state.pinned, key = { "pinned-${it.id}" }, contentType = { "pinned" }) { Card(it, state.now, actions, showFolder) }
    if (state.pinned.isNotEmpty() || state.sections.isNotEmpty()) item(key = "now", contentType = "now") { NowRow(state.now.time, Modifier.animateItem()) }
    state.sections.forEach { section ->
        // Сегодняшнее идёт сразу за отметкой «сейчас».
        if (section.kind != ListSectionKind.TODAY) item(key = section.kind.name, contentType = "header") {
            TimelineHeader(
                stringResource(
                    when (section.kind) {
                        ListSectionKind.TODAY -> Res.string.list_section_today
                        ListSectionKind.TOMORROW -> Res.string.list_section_tomorrow
                        ListSectionKind.THIS_WEEK -> Res.string.list_section_week
                        ListSectionKind.LATER -> Res.string.list_section_later
                    },
                ),
                Modifier.animateItem(), count = section.items.size,
            )
        }
        items(section.items, key = { "upcoming-${it.id}" }, contentType = { "quiet" }) { Card(it, state.now, actions, showFolder, dated = section.kind >= ListSectionKind.THIS_WEEK) }
    }
    if (state.done.isNotEmpty()) {
        item(key = "done", contentType = "done") {
            Island(Modifier.padding(top = SticklySpacing.m).animateItem()) {
                SettingRow(
                    stringResource(Res.string.list_done),
                    icon = if (showDone) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    value = state.done.size.toString(),
                    stateText = stringResource(if (showDone) Res.string.state_expanded else Res.string.state_collapsed),
                    onClick = onToggleDone,
                )
            }
        }
        if (showDone) items(state.done, key = { "done-${it.id}" }, contentType = { "quiet" }) { Card(it, state.now, actions, showFolder, dated = true, line = false) }
    }
}

@Composable
private fun LazyItemScope.Card(
    item: ReminderItem, now: LocalDateTime, actions: ListActions, showFolder: Boolean = true, dated: Boolean = false, line: Boolean = true,
) {
    val today = now.date
    val pinned = item.state == ReminderCardState.PINNED || item.state == ReminderCardState.OVERDUE
    val open = item.state != ReminderCardState.DONE
    val restore = item.restore
    ReminderCard(
        title = item.title,
        timeText = if (item.state == ReminderCardState.SNOOZED) snoozedText(item.at, today) else occurrenceText(item.at, today, item.allDay),
        state = item.state,
        color = item.color,
        mark = RailMark(
            clock = if (item.allDay) stringResource(Res.string.timeline_all_day) else timeText(item.at.time), isTime = !item.allDay,
            date = if (item.at.date != today && (dated || pinned)) dayMonth(item.at.date) else null, past = pinned,
        ),
        line = line,
        shownTime = when {
            item.state == ReminderCardState.SNOOZED -> snoozedText(item.at, today)
            item.allDay || item.state == ReminderCardState.DONE -> null
            pinned || item.at.date == today -> relativeText(item.at, now)
            else -> null
        },
        onClick = { actions.open(item.id) },
        modifier = Modifier.animateItem(),
        notes = item.notes,
        repeatText = item.recurrence?.let { recurrenceText(it, item.startDate) },
        placeText = placeText(item.place, item.placeTrigger),
        photos = item.photos,
        folderText = item.folderName.takeIf { showFolder },
        missedText = if (item.missed > 0) stringResource(Res.string.list_missed, item.missed) else null,
        onLongClick = { actions.more(item.id) },
        onDone = if (open) ({ actions.complete(item) }) else null,
        onSnooze = if (open) ({ actions.snooze(item.id) }) else null,
        onRestore = if (restore != null) ({ actions.restore(restore) }) else null,
    )
}

@Composable
private fun SearchScreen(
    state: ReminderListState?, query: String, onQuery: (String) -> Unit, onClose: () -> Unit, actions: ListActions, modifier: Modifier,
) {
    val found = remember(state, query) { state?.search(query) }
    Scaffold(
        modifier = modifier.imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { SearchBar(query, onQuery, onClose) },
    ) { inner ->
        val side = screenSidePadding()
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = side, end = side, top = SticklySpacing.s, bottom = SticklySpacing.xl),
            verticalArrangement = Arrangement.spacedBy(SticklySpacing.s),
        ) {
            if (state != null && found != null) {
                if (found.isEmpty()) item(key = "empty") {
                    EmptyState(
                        stringResource(Res.string.search_empty_title), stringResource(Res.string.search_empty_text),
                        illustration = EmptyIllustration.NOTHING_FOUND,
                    )
                }
                items(found, key = { it.id }) { Card(it, state.now, actions, dated = true, line = false) }
            }
        }
    }
}

@Composable
private fun SearchBar(query: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val hint = stringResource(Res.string.search_hint)
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = SticklySizes.row).padding(horizontal = SticklySpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HeaderAction(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(Res.string.action_back), onClose)
        val style = MaterialTheme.typography.titleLarge
        BasicTextField(
            query, onQuery,
            Modifier.weight(1f).padding(horizontal = SticklySpacing.xs).focusRequester(focus).semantics { contentDescription = hint },
            textStyle = style.copy(color = scheme.onBackground),
            singleLine = true,
            cursorBrush = SolidColor(scheme.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions { focusManager.clearFocus() },
            decorationBox = { field ->
                Box(Modifier.heightIn(min = SticklySizes.touch), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text(hint, style = style, color = scheme.onSurfaceVariant)
                    field()
                }
            },
        )
        if (query.isNotEmpty()) HeaderAction(Icons.Rounded.Close, stringResource(Res.string.search_clear), { onQuery(""); focus.requestFocus() })
        else Box(Modifier.size(SticklySizes.touch))
    }
}
