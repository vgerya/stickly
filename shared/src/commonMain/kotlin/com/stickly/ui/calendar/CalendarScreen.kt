package com.stickly.ui.calendar

import com.stickly.ui.format.placeText
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarViewMonth
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.stickly.core.engine.CalendarOccurrence
import com.stickly.core.engine.OccurrenceStatus
import com.stickly.core.engine.ReminderEngine
import com.stickly.core.engine.ReminderService
import com.stickly.core.model.Completion
import com.stickly.res.Res
import com.stickly.res.calendar_all_day
import com.stickly.res.calendar_empty_day
import com.stickly.res.calendar_go_to_month
import com.stickly.res.calendar_missed
import com.stickly.res.calendar_new
import com.stickly.res.calendar_show_day
import com.stickly.res.calendar_show_month
import com.stickly.res.calendar_skipped
import com.stickly.res.calendar_title
import com.stickly.res.timeline_all_day
import com.stickly.ui.components.DayMark
import com.stickly.ui.components.HeaderAction
import com.stickly.ui.components.Island
import com.stickly.ui.components.LargeTitleScaffold
import com.stickly.ui.components.MonthGridStyle
import com.stickly.ui.components.RailMark
import com.stickly.ui.components.ReminderCard
import com.stickly.ui.components.ReminderCardState
import com.stickly.ui.components.SectionHeader
import com.stickly.ui.components.SticklyBottomSheet
import com.stickly.ui.components.SticklyFab
import com.stickly.ui.format.dayTitle
import com.stickly.ui.format.recurrenceText
import com.stickly.ui.format.snoozedText
import com.stickly.ui.format.timeText
import com.stickly.ui.list.latestCompletions
import com.stickly.ui.theme.SticklySpacing
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

private val MaxWidth = 600.dp

private val DateSaver = Saver<LocalDate, String>({ it.toString() }, { LocalDate.parse(it) })

/** Текущее время, обновляется раз в минуту и при возвращении в приложение. */
@Composable
internal fun rememberNow(service: ReminderService): State<Instant> {
    val now = remember(service) { mutableStateOf(service.now()) }
    LaunchedEffect(service) {
        while (true) {
            delay(MINUTE_MS - service.now().toEpochMilliseconds().mod(MINUTE_MS))
            now.value = service.now()
        }
    }
    LifecycleResumeEffect(service) {
        now.value = service.now()
        onPauseOrDispose { }
    }
    return now
}

private const val MINUTE_MS = 60_000L

@Composable
fun CalendarScreen(
    service: ReminderService,
    contentPadding: PaddingValues,
    onOpen: (Long) -> Unit,
    onSnooze: (Long) -> Unit,
    onComplete: (Long, LocalDateTime?) -> Unit,
    onActions: (Long) -> Unit,
    onNew: (LocalDate) -> Unit,
    onRestore: (Completion) -> Unit,
) {
    val now by rememberNow(service)
    val zone = service.timeZone()
    val today = now.toLocalDateTime(zone).date
    val reminders by service.reminders.collectAsState(null)
    val history by service.history.collectAsState(null)
    val folders by service.folders.collectAsState(emptyList())
    val scope = rememberCoroutineScope()

    var selected by rememberSaveable(stateSaver = DateSaver) { mutableStateOf(today) }
    var wholeMonth by rememberSaveable { mutableStateOf(false) }
    var choosingMonth by rememberSaveable { mutableStateOf(false) }
    val months = rememberMonthPagerState(selected)

    // Перелистнули месяц — выбран сегодняшний день или первое число. Тап по дню соседнего месяца сам задаёт выбор.
    val currentToday by rememberUpdatedState(today)
    LaunchedEffect(months) {
        snapshotFlow { months.settledMonth }.drop(1).collect { month ->
            if (!selected.sameMonth(month)) selected = if (currentToday.sameMonth(month)) currentToday else month
        }
    }

    fun occurrences(from: LocalDate, to: LocalDate) =
        ReminderEngine.calendar(reminders.orEmpty(), history.orEmpty(), from, to, now, zone)

    val pickDay: (LocalDate) -> Unit = { date ->
        selected = date
        wholeMonth = false
        if (!months.shows(date)) scope.launch { months.show(date) }
    }
    val marks: @Composable (LocalDate) -> Map<LocalDate, List<DayMark>> = { month ->
        remember(month, reminders, history, now, zone) {
            val days = visibleDays(month)
            occurrences(days.start, days.endInclusive).groupBy { it.at.date }
                .mapValues { (_, list) -> list.map { DayMark(it.reminder.color, it.reminder.title, it.isClosed) }.sortedBy { it.done } }
        }
    }

    LargeTitleScaffold(
        title = stringResource(Res.string.calendar_title),
        collapsible = false,
        actions = {
            HeaderAction(
                if (wholeMonth) Icons.Rounded.ViewAgenda else Icons.Rounded.CalendarViewMonth,
                stringResource(if (wholeMonth) Res.string.calendar_show_day else Res.string.calendar_show_month),
                { wholeMonth = !wholeMonth },
            )
        },
        // Место под нижнюю навигацию, которую рисует приложение.
        bottomBar = { Spacer(Modifier.height(contentPadding.calculateBottomPadding())) },
        floatingActionButton = { SticklyFab(stringResource(Res.string.calendar_new), { onNew(selected) }) },
    ) { inner ->
        val latest = remember(history) { latestCompletions(history.orEmpty()) }
        val loaded = reminders != null && history != null
        val day = remember(selected, reminders, history, now, zone) { occurrences(selected, selected) }
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = SticklySpacing.screen, end = SticklySpacing.screen, bottom = SticklySpacing.listBottom),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item(key = "month") {
                Island(Modifier.widthIn(max = MaxWidth)) {
                    MonthCalendar(
                        months, today, setOf(selected), pickDay, Modifier.padding(SticklySpacing.s),
                        style = if (wholeMonth) MonthGridStyle.TITLES else MonthGridStyle.BARS,
                        marks = marks,
                        onTitleClick = { choosingMonth = true },
                        onToday = if (selected == today && months.month.sameMonth(today)) null else {
                            { selected = today; scope.launch { months.show(today) } }
                        },
                    )
                }
            }
            if (!wholeMonth) {
                item(key = "day") {
                    SectionHeader(dayTitle(selected), Modifier.widthIn(max = MaxWidth), count = day.size.takeIf { it > 0 })
                }
                items(day, key = { "${it.reminder.id}/${it.occurrence}" }) { item ->
                    Box(Modifier.animateItem().widthIn(max = MaxWidth).padding(bottom = SticklySpacing.s)) {
                        OccurrenceCard(item, now, zone, onOpen, onSnooze, onActions, { onComplete(item.reminder.id, item.reminder.next) },
                            restore = latest[item.reminder.id]?.takeIf { item.isClosed && it.occurrence == item.occurrence }, onRestore = onRestore,
                            folderText = folders.firstOrNull { it.id == item.reminder.folderId }?.name,
                        )
                    }
                }
                if (loaded && day.isEmpty()) item(key = "empty") {
                    Text(
                        stringResource(Res.string.calendar_empty_day),
                        Modifier.widthIn(max = MaxWidth).fillMaxWidth().padding(SticklySpacing.m),
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (choosingMonth) SticklyBottomSheet(stringResource(Res.string.calendar_go_to_month), { choosingMonth = false }) {
        MonthChooser(
            months.month,
            onChoose = { month -> choosingMonth = false; scope.launch { months.show(month) } },
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(start = SticklySpacing.xl, end = SticklySpacing.xl, bottom = SticklySpacing.xl),
        )
    }
}

private val CalendarOccurrence.isClosed: Boolean
    get() = status == OccurrenceStatus.DONE || status == OccurrenceStatus.SKIPPED

private fun LocalDate.sameMonth(other: LocalDate) = year == other.year && month == other.month

@Composable
private fun OccurrenceCard(
    item: CalendarOccurrence, now: Instant, zone: TimeZone,
    onOpen: (Long) -> Unit, onSnooze: (Long) -> Unit, onActions: (Long) -> Unit, onDone: () -> Unit,
    restore: Completion?, onRestore: (Completion) -> Unit, folderText: String?,
) {
    val reminder = item.reminder
    val isCurrent = item.occurrence == reminder.next && !item.isClosed
    val pinned = if (item.isClosed) null else ReminderEngine.pinned(reminder, now, zone)
    // Счётчик — на той же карточке, что в списке и шторке: на последнем наступившем повторении.
    val missed = pinned?.takeIf { it.occurrence == item.occurrence }?.missed ?: 0
    val state = when {
        item.isClosed -> ReminderCardState.DONE
        missed > 0 -> ReminderCardState.OVERDUE
        item.status == OccurrenceStatus.OVERDUE -> ReminderCardState.PINNED
        // Повешено заранее: событие ещё впереди, но листок уже в шторке.
        pinned?.occurrence == item.occurrence -> ReminderCardState.PINNED
        item.status == OccurrenceStatus.SNOOZED -> ReminderCardState.SNOOZED
        else -> ReminderCardState.UPCOMING
    }
    // Действия относятся к текущему повторению; у будущих их нет.
    val actionable = isCurrent || pinned?.occurrence == item.occurrence || item.status == OccurrenceStatus.OVERDUE
    ReminderCard(
        title = reminder.title,
        timeText = when {
            item.status == OccurrenceStatus.SKIPPED -> stringResource(Res.string.calendar_skipped)
            item.status == OccurrenceStatus.SNOOZED -> snoozedText(item.at, item.at.date)
            reminder.allDay -> stringResource(Res.string.calendar_all_day)
            else -> timeText(item.at.time)
        },
        state = state,
        color = reminder.color,
        mark = RailMark(
            clock = if (reminder.allDay) stringResource(Res.string.timeline_all_day) else timeText(item.at.time), isTime = !reminder.allDay,
            past = state == ReminderCardState.PINNED || state == ReminderCardState.OVERDUE,
        ),
        shownTime = when (item.status) {
            OccurrenceStatus.SKIPPED -> stringResource(Res.string.calendar_skipped)
            OccurrenceStatus.SNOOZED -> snoozedText(item.at, item.at.date)
            else -> null
        },
        onClick = { onOpen(reminder.id) },
        notes = reminder.notes,
        repeatText = reminder.recurrence?.let { recurrenceText(it, reminder.startDate) },
        placeText = placeText(reminder.place, reminder.placeTrigger),
        photos = reminder.photos,
        folderText = folderText,
        missedText = if (missed > 0) stringResource(Res.string.calendar_missed, missed) else null,
        onLongClick = { onActions(reminder.id) },
        onDone = if (actionable) onDone else null,
        onSnooze = if (actionable) ({ onSnooze(reminder.id) }) else null,
        onRestore = if (restore != null) ({ onRestore(restore) }) else null,
    )
}
