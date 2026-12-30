package com.stickly.ui.editor

import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Alarm
import com.stickly.core.model.PlaceTrigger
import com.stickly.core.phrase.Phrase
import com.stickly.res.phrase_speak
import com.stickly.res.nag_title
import com.stickly.res.nag_off
import com.stickly.res.nag_hint
import com.stickly.res.nag_minutes
import com.stickly.res.nag_hour
import com.stickly.res.place_when_time
import com.stickly.res.place_when_arrive
import com.stickly.res.place_when_leave
import com.stickly.res.place_allow
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.sp
import com.stickly.core.engine.ReminderEngine
import com.stickly.core.engine.SaveFolderResult
import com.stickly.core.model.Completion
import com.stickly.core.model.Folder
import com.stickly.core.model.MonthlyMode
import com.stickly.core.model.Place
import com.stickly.core.model.Reminder
import com.stickly.res.Res
import com.stickly.res.action_restore
import com.stickly.res.editor_all_day
import com.stickly.res.editor_current
import com.stickly.res.editor_date
import com.stickly.res.editor_date_in_repeat
import com.stickly.res.editor_dates_chosen
import com.stickly.res.editor_days
import com.stickly.res.editor_end
import com.stickly.res.editor_end_count
import com.stickly.res.editor_end_never
import com.stickly.res.editor_end_until
import com.stickly.res.editor_history
import com.stickly.res.editor_history_done
import com.stickly.res.editor_history_skipped
import com.stickly.res.editor_hours
import com.stickly.res.editor_lead
import com.stickly.res.editor_lead_amount
import com.stickly.res.editor_lead_custom
import com.stickly.res.editor_lead_none
import com.stickly.res.editor_leap_day
import com.stickly.res.editor_minutes
import com.stickly.res.editor_month_day
import com.stickly.res.editor_name_hint
import com.stickly.res.editor_next
import com.stickly.res.editor_notes_hint
import com.stickly.res.editor_quick_evening
import com.stickly.res.editor_quick_hour
import com.stickly.res.editor_quick_now
import com.stickly.res.editor_quick_tomorrow
import com.stickly.res.editor_repeat
import com.stickly.res.editor_repeat_dates
import com.stickly.res.editor_repeat_day
import com.stickly.res.editor_repeat_month
import com.stickly.res.editor_repeat_none
import com.stickly.res.editor_repeat_week
import com.stickly.res.editor_repeat_year
import com.stickly.res.editor_season
import com.stickly.res.editor_season_all
import com.stickly.res.editor_season_empty
import com.stickly.res.editor_season_part
import com.stickly.res.editor_short_months
import com.stickly.res.editor_time
import com.stickly.res.editor_time_all_day
import com.stickly.res.editor_time_now
import com.stickly.res.editor_time_passed
import com.stickly.res.editor_times
import com.stickly.res.editor_unit_days
import com.stickly.res.editor_unit_hours
import com.stickly.res.editor_unit_minutes
import com.stickly.res.group_field
import com.stickly.res.groups_none
import com.stickly.res.place_add
import com.stickly.res.place_field
import com.stickly.res.place_open
import com.stickly.res.place_remove
import com.stickly.res.state_collapsed
import com.stickly.res.state_expanded
import com.stickly.ui.calendar.MonthCalendar
import com.stickly.ui.calendar.MonthChooser
import com.stickly.ui.calendar.rememberMonthPagerState
import com.stickly.ui.components.ChipGroup
import com.stickly.ui.components.ColorPicker
import com.stickly.ui.components.DaySlider
import com.stickly.ui.components.HeaderAction
import com.stickly.ui.components.Island
import com.stickly.ui.components.IslandDivider
import com.stickly.ui.components.LinkChip
import com.stickly.ui.components.MonthGridStyle
import com.stickly.ui.components.NumberStepper
import com.stickly.ui.components.SeasonPicker
import com.stickly.ui.components.SegmentedChoice
import com.stickly.ui.components.SettingRow
import com.stickly.ui.components.Stepper
import com.stickly.ui.components.SticklyButton
import com.stickly.ui.components.SticklyButtonStyle
import com.stickly.ui.components.TimeWheelPicker
import com.stickly.ui.components.WeekdayPicker
import com.stickly.ui.format.everyText
import com.stickly.ui.format.findLinks
import com.stickly.ui.format.nthWeekdayText
import com.stickly.ui.format.occurrenceText
import com.stickly.ui.format.recurrenceText
import com.stickly.ui.format.shortDate
import com.stickly.ui.format.timeText
import com.stickly.ui.groups.GroupPicker
import com.stickly.ui.list.CompletionOrder
import com.stickly.ui.theme.SticklySizes
import com.stickly.ui.theme.SticklySpacing
import com.stickly.ui.theme.SticklyTheme
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Раскрываемые строки: открыта всегда не больше чем одна. */
internal enum class EditorSection { DATE, TIME, LEAD, NAG, REPEAT, FOLDER, HISTORY }

@Composable
internal fun NameIsland(
    form: EditorState, onChange: (EditorState) -> Unit, focusRequester: FocusRequester,
    /** Что поняли из набранного; null — нечего предложить. */
    phrase: Phrase? = null, today: LocalDate = form.date,
    onSpeak: (() -> Unit)? = null,
) {
    val focus = LocalFocusManager.current
    Island {
        Row(verticalAlignment = Alignment.CenterVertically) { PlainField(
            form.title,
            { text ->
                // Enter на клавиатуре — «готово»; перенос из вставленного текста станет пробелом.
                if (text.count { it == '\n' } == 1 && text.length == form.title.length + 1) focus.clearFocus()
                else onChange(form.withTitle(text))
            },
            stringResource(Res.string.editor_name_hint), MaterialTheme.typography.headlineSmall,
            Modifier.weight(1f).focusRequester(focusRequester), ImeAction.Done,
        )
            if (onSpeak != null) HeaderAction(Icons.Rounded.Mic, stringResource(Res.string.phrase_speak), onSpeak, Modifier.padding(end = SticklySpacing.s))
        }
        if (phrase != null) SticklyButton(
            phraseText(phrase, today), { focus.clearFocus(); onChange(form.withPhrase(phrase)) },
            Modifier.padding(start = SticklySpacing.l, end = SticklySpacing.l, bottom = SticklySpacing.m), icon = Icons.Rounded.AutoAwesome,
        )
        ColorPicker(
            form.color, { onChange(form.withColor(it)) },
            Modifier.padding(start = SticklySpacing.s, end = SticklySpacing.s, bottom = SticklySpacing.m),
        )
    }
}

/** «пт, 1 янв, 09:00 · каждый день». */
@Composable
private fun phraseText(phrase: Phrase, today: LocalDate): String {
    val rule = remember(phrase) { EditorState(date = phrase.date, time = phrase.time).withPhrase(phrase).recurrence }
    val at = shortDate(phrase.date, today) + ", " + timeText(phrase.time)
    return if (rule == null) at else at + " · " + recurrenceText(rule, phrase.date)
}

@Composable
internal fun FolderIsland(
    form: EditorState, folders: List<Folder>, expanded: EditorSection?, onToggle: (EditorSection) -> Unit,
    onSelect: (Folder?) -> Unit, onCreate: suspend (Folder) -> SaveFolderResult?,
) {
    Island {
        SettingRow(
            stringResource(Res.string.group_field), icon = Icons.Rounded.Folder,
            value = folders.firstOrNull { it.id == form.folderId }?.name ?: stringResource(Res.string.groups_none),
            onClick = { onToggle(EditorSection.FOLDER) },
            expanded = expanded == EditorSection.FOLDER,
            expandedContent = { Reveal { GroupPicker(folders, form.folderId, onSelect, onCreate) } },
        )
    }
}

/** [onOpen] == null — точки нет или открыть нечем. */
@Composable
internal fun PlaceIsland(
    place: Place?, onPick: () -> Unit, onRemove: () -> Unit, onOpen: (() -> Unit)?,
    /** null — следить за местом нечем или у места нет точки на карте. */
    onTrigger: ((PlaceTrigger?) -> Unit)? = null, trigger: PlaceTrigger? = null, triggerText: String? = null, onAllow: (() -> Unit)? = null,
) {
    Island {
        if (place == null) {
            SettingRow(stringResource(Res.string.place_field), icon = Icons.Rounded.Place, value = stringResource(Res.string.place_add), onClick = onPick)
            return@Island
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingRow(
                place.name, Modifier.weight(1f), icon = Icons.Rounded.Place, supportingText = place.address.ifEmpty { null }, onClick = onPick,
                stateText = stringResource(Res.string.place_field),
            )
            if (onOpen != null) HeaderAction(Icons.Rounded.Map, stringResource(Res.string.place_open), onOpen)
            HeaderAction(Icons.Rounded.Close, stringResource(Res.string.place_remove), onRemove, Modifier.padding(end = SticklySpacing.s))
        }
        if (onTrigger != null) Column(
            Modifier.padding(start = SticklySpacing.l, end = SticklySpacing.l, bottom = SticklySpacing.l),
            verticalArrangement = Arrangement.spacedBy(SticklySpacing.s),
        ) {
            SegmentedChoice(
                listOf(stringResource(Res.string.place_when_time), stringResource(Res.string.place_when_arrive), stringResource(Res.string.place_when_leave)),
                trigger?.let { it.ordinal + 1 } ?: 0, { onTrigger(PlaceTrigger.entries.getOrNull(it - 1)) },
            )
            if (triggerText != null) Hint(triggerText, error = onAllow != null)
            if (onAllow != null) SticklyButton(stringResource(Res.string.place_allow), onAllow, style = SticklyButtonStyle.SECONDARY)
        }
    }
}

@Composable
internal fun NotesIsland(form: EditorState, onChange: (EditorState) -> Unit) {
    Island {
        PlainField(form.notes, { onChange(form.withNotes(it)) }, stringResource(Res.string.editor_notes_hint), MaterialTheme.typography.bodyLarge)
        val links = remember(form.notes) { findLinks(form.notes).map { it.url }.distinct() }
        if (links.isNotEmpty()) FlowRow(
            Modifier.padding(start = SticklySpacing.l, end = SticklySpacing.l, bottom = SticklySpacing.l),
            horizontalArrangement = Arrangement.spacedBy(SticklySpacing.s), verticalArrangement = Arrangement.spacedBy(SticklySpacing.s),
        ) { links.forEach { LinkChip(it) } }
    }
}

/** Поле без рамки на всю ширину острова. */
@Composable
private fun PlainField(
    value: String, onChange: (String) -> Unit, hint: String, style: TextStyle, modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Default,
) {
    val scheme = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    BasicTextField(
        value, onChange,
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        textStyle = style.copy(color = scheme.onSurface),
        cursorBrush = SolidColor(scheme.primary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        decorationBox = { field ->
            Box(Modifier.fillMaxWidth().heightIn(min = SticklySizes.row).padding(horizontal = SticklySpacing.island, vertical = SticklySpacing.l)) {
                if (value.isEmpty()) Text(hint, style = style, color = scheme.onSurfaceVariant)
                field()
            }
        },
    )
}

@Composable
internal fun quickText(option: QuickTime): String = stringResource(
    when (option) {
        QuickTime.NOW -> Res.string.editor_quick_now
        QuickTime.IN_HOUR -> Res.string.editor_quick_hour
        QuickTime.EVENING -> Res.string.editor_quick_evening
        QuickTime.TOMORROW_MORNING -> Res.string.editor_quick_tomorrow
    },
)

/** Большой час и ползунок по суткам с шагом 15 минут; тап по часу открывает точные колёса. */
@Composable
private fun TimeHero(form: EditorState, expanded: Boolean, onToggle: () -> Unit, onTime: (LocalTime) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val state = stringResource(if (expanded) Res.string.state_expanded else Res.string.state_collapsed)
    val label = stringResource(if (form.allDay) Res.string.editor_time_all_day else Res.string.editor_time)
    Column(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onToggle).semantics(mergeDescendants = true) { stateDescription = state }
            .padding(start = SticklySpacing.island, end = SticklySpacing.island, top = SticklySpacing.m),
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall, color = scheme.onSurfaceVariant)
        BasicText(
            timeText(form.time), style = SticklyTheme.clock.hero.copy(color = scheme.primary), maxLines = 1, softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 32.sp, maxFontSize = SticklyTheme.clock.hero.fontSize, stepSize = 2.sp),
        )
    }
    DaySlider(form.time, onTime, Modifier.padding(horizontal = SticklySpacing.island).padding(bottom = SticklySpacing.m))
    AnimatedVisibility(expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Column(Modifier.fillMaxWidth().padding(start = SticklySpacing.island, end = SticklySpacing.island, bottom = SticklySpacing.l)) {
            Reveal { TimeWheelPicker(form.time, onTime) }
        }
    }
}

@Composable
internal fun WhenIsland(
    form: EditorState, baseline: EditorState, stored: Reminder?, isNew: Boolean, now: Instant, zone: TimeZone,
    expanded: EditorSection?, onToggle: (EditorSection) -> Unit, onChange: (EditorState) -> Unit,
) {
    val today = now.toLocalDateTime(zone).date
    // Правило может начаться не в день «Дата», а у начатого повтора показываем, где он сейчас.
    // Подсказка не стоит падения редактора.
    val preview = if (isNew || stored != null) runCatching { form.preview(stored, now, zone) }.getOrNull() else null
    val next = preview?.next
    // Как в списке и шторке: у висящего — последнее наступившее повторение.
    val pinned = preview?.let { ReminderEngine.pinned(it, now, zone) }?.occurrence
    val shown = pinned ?: next
    val byDates = form.repeat == RepeatKind.DATES
    Island {
        val scheduleChanged = isNew || form.date != baseline.date || form.time != baseline.time || form.recurrence != baseline.recurrence
        TimeHero(form, expanded == EditorSection.TIME, { onToggle(EditorSection.TIME) }, { onChange(form.withTime(it)) })
        if (scheduleChanged && next != null && next.toInstant(zone) <= now) Text(
            stringResource(if (form.quick == QuickTime.NOW) Res.string.editor_time_now else Res.string.editor_time_passed),
            Modifier.padding(start = SticklySpacing.island, end = SticklySpacing.island, bottom = SticklySpacing.m),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
        )
        IslandDivider()
        SettingRow(
            stringResource(Res.string.editor_all_day), icon = Icons.Rounded.WbSunny,
            checked = form.allDay, onCheckedChange = { onChange(form.copy(allDay = it)) },
        )
        IslandDivider()
        SettingRow(
            stringResource(Res.string.editor_date), icon = Icons.Rounded.CalendarToday,
            value = shortDate(form.date, today),
            supportingText = when {
                byDates -> stringResource(Res.string.editor_date_in_repeat)
                shown == null || shown.date == form.date -> null
                pinned != null -> stringResource(Res.string.editor_current, shortDate(shown.date, today))
                else -> stringResource(Res.string.editor_next, shortDate(shown.date, today))
            },
            enabled = !byDates,
            onClick = { onToggle(EditorSection.DATE) },
            expanded = expanded == EditorSection.DATE && !byDates,
            expandedContent = {
                Reveal { DatePicker(form.date, today, setOf(form.date), { onChange(form.withDate(it)) }) }
            },
        )
        if (!form.allDay) {
            IslandDivider()
            val options = EditorState.LEAD_OPTIONS
            var custom by rememberSaveable { mutableStateOf(form.leadMinutes !in options) }
            SettingRow(
                stringResource(Res.string.editor_lead), icon = Icons.Rounded.NotificationsActive,
                value = leadText(form.leadMinutes),
                onClick = { onToggle(EditorSection.LEAD) },
                expanded = expanded == EditorSection.LEAD,
                expandedContent = {
                    Reveal {
                        ChipGroup(
                            options.map { leadText(it) } + stringResource(Res.string.editor_lead_custom),
                            if (custom) options.size else options.indexOf(form.leadMinutes),
                            { index ->
                                custom = index == options.size
                                onChange(form.copy(leadMinutes = options.getOrNull(index) ?: form.leadMinutes.takeIf { it > 0 } ?: DEFAULT_CUSTOM_LEAD))
                            },
                        )
                        if (custom) CustomLead(form.leadMinutes, { onChange(form.copy(leadMinutes = it)) })
                    }
                },
            )
        }
    }
}

/** «Звенеть, пока не выполнено». */
@Composable
internal fun NagRow(form: EditorState, expanded: EditorSection?, onToggle: (EditorSection) -> Unit, onChange: (EditorState) -> Unit) {
    val options = EditorState.NAG_OPTIONS
    SettingRow(
        stringResource(Res.string.nag_title), icon = Icons.Rounded.Alarm, value = nagText(form.nagMinutes),
        onClick = { onToggle(EditorSection.NAG) }, expanded = expanded == EditorSection.NAG,
        expandedContent = {
            Reveal {
                ChipGroup(options.map { nagText(it) }, options.indexOf(form.nagMinutes), { onChange(form.copy(nagMinutes = options[it])) })
                Hint(stringResource(Res.string.nag_hint))
            }
        },
    )
}

@Composable
private fun nagText(minutes: Int): String = when {
    minutes <= 0 -> stringResource(Res.string.nag_off)
    minutes == 60 -> stringResource(Res.string.nag_hour)
    else -> pluralStringResource(Res.plurals.nag_minutes, minutes, minutes)
}

/** «Другое»: число и единица. */
@Composable
private fun CustomLead(minutes: Int, onChange: (Int) -> Unit) {
    var unit by rememberSaveable { mutableStateOf(LeadUnit.of(minutes)) }
    val amount = (minutes / unit.minutes).coerceAtLeast(1)
    NumberStepper(amount, { onChange(it * unit.minutes) }, stringResource(Res.string.editor_lead_amount), range = 1..LeadUnit.MAX_AMOUNT)
    SegmentedChoice(
        listOf(stringResource(Res.string.editor_unit_minutes), stringResource(Res.string.editor_unit_hours), stringResource(Res.string.editor_unit_days)),
        unit.ordinal,
        { unit = LeadUnit.entries[it]; onChange(amount * unit.minutes) },
    )
}

private const val DEFAULT_CUSTOM_LEAD = 15

@Composable
private fun leadText(minutes: Int): String = when {
    minutes <= 0 -> stringResource(Res.string.editor_lead_none)
    minutes % (24 * 60) == 0 -> pluralStringResource(Res.plurals.editor_days, minutes / (24 * 60), minutes / (24 * 60))
    minutes % 60 == 0 -> pluralStringResource(Res.plurals.editor_hours, minutes / 60, minutes / 60)
    else -> pluralStringResource(Res.plurals.editor_minutes, minutes, minutes)
}

@Composable
internal fun RepeatIsland(
    form: EditorState, today: LocalDate, expanded: EditorSection?, onToggle: (EditorSection) -> Unit, onChange: (EditorState) -> Unit,
) {
    Island {
        SettingRow(
            stringResource(Res.string.editor_repeat), icon = Icons.Rounded.Repeat,
            value = form.recurrence?.let { recurrenceText(it, form.date) } ?: stringResource(Res.string.editor_repeat_none),
            supportingText = if (form.seasonEmpty) stringResource(Res.string.editor_season_empty) else null,
            onClick = { onToggle(EditorSection.REPEAT) },
            expanded = expanded == EditorSection.REPEAT,
            expandedContent = {
                Reveal(form.repeat) {
                    ChipGroup(RepeatKind.entries.map { repeatText(it) }, form.repeat.ordinal, { onChange(form.withRepeat(RepeatKind.entries[it])) })
                    if (form.repeat == RepeatKind.DATES) ChosenDates(form, today, onChange)
                    form.repeat.frequency?.let { frequency ->
                        Stepper(
                            form.interval, everyText(frequency, form.interval).replaceFirstChar { it.lowercaseChar() },
                            { onChange(form.withInterval(it)) }, range = EditorState.INTERVAL_RANGE,
                        )
                        when (form.repeat) {
                            RepeatKind.WEEKLY -> WeekdayPicker(form.weekDays, { onChange(form.toggleWeekDay(it)) })
                            RepeatKind.MONTHLY -> MonthlyOptions(form, onChange)
                            RepeatKind.YEARLY -> if (form.date.month == Month.FEBRUARY && form.date.day == 29) Hint(stringResource(Res.string.editor_leap_day))
                            else -> Unit
                        }
                        if (form.repeat != RepeatKind.YEARLY) SeasonOptions(form, onChange)
                        EndOptions(form, today, onChange)
                    }
                }
            },
        )
    }
}

@Composable
private fun repeatText(kind: RepeatKind): String = stringResource(
    when (kind) {
        RepeatKind.NONE -> Res.string.editor_repeat_none
        RepeatKind.DAILY -> Res.string.editor_repeat_day
        RepeatKind.WEEKLY -> Res.string.editor_repeat_week
        RepeatKind.MONTHLY -> Res.string.editor_repeat_month
        RepeatKind.YEARLY -> Res.string.editor_repeat_year
        RepeatKind.DATES -> Res.string.editor_repeat_dates
    },
)

@Composable
private fun MonthlyOptions(form: EditorState, onChange: (EditorState) -> Unit) {
    val options = form.monthlyOptions
    ChipGroup(
        options.map { (_, mode) ->
            when (mode) {
                MonthlyMode.DayOfMonth -> stringResource(Res.string.editor_month_day, form.date.day)
                is MonthlyMode.NthWeekday -> nthWeekdayText(mode).replaceFirstChar { it.uppercaseChar() }
            }
        },
        form.monthlyIndex,
        { onChange(form.copy(monthly = options[it].first)) },
    )
    if (form.date.day > 28 && options[form.monthlyIndex].second == MonthlyMode.DayOfMonth) Hint(stringResource(Res.string.editor_short_months))
}

@Composable
private fun ChosenDates(form: EditorState, today: LocalDate, onChange: (EditorState) -> Unit) {
    // Прошедший день не напомнит о себе; уже выбранный убрать можно.
    DatePicker(null, today, form.dates, { onChange(form.toggleDate(it)) }, { it >= today || it in form.dates }, form.date)
    Hint(stringResource(Res.string.editor_dates_chosen, form.dates.size))
}

/** «С 15 октября по 10 апреля», каждый год. */
@Composable
private fun SeasonOptions(form: EditorState, onChange: (EditorState) -> Unit) {
    Text(
        stringResource(Res.string.editor_season), Modifier.padding(top = SticklySpacing.xs).semantics { heading() },
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface,
    )
    SegmentedChoice(
        listOf(stringResource(Res.string.editor_season_all), stringResource(Res.string.editor_season_part)),
        if (form.seasonal) 1 else 0, { onChange(form.copy(seasonal = it == 1, season = form.seasonMonths)) },
    )
    if (form.seasonal) Reveal {
        val season = form.seasonMonths
        SeasonPicker(season, { onChange(form.copy(season = it)) })
        if (form.seasonEmpty) Hint(stringResource(Res.string.editor_season_empty), error = true)
    }
}

@Composable
private fun EndOptions(form: EditorState, today: LocalDate, onChange: (EditorState) -> Unit) {
    Text(
        stringResource(Res.string.editor_end), Modifier.padding(top = SticklySpacing.xs).semantics { heading() },
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface,
    )
    SegmentedChoice(
        listOf(stringResource(Res.string.editor_end_never), stringResource(Res.string.editor_end_until), stringResource(Res.string.editor_end_count)),
        form.end.ordinal, { onChange(form.copy(end = EndKind.entries[it])) },
    )
    when (form.end) {
        EndKind.NEVER -> Unit
        EndKind.UNTIL -> Reveal {
            val first = form.firstOccurrence
            DatePicker(form.untilDate, today, setOf(form.untilDate), { onChange(form.withUntil(it)) }, { it >= first })
        }
        EndKind.COUNT -> Reveal {
            Stepper(
                form.count, pluralStringResource(Res.plurals.editor_times, form.count, form.count),
                { onChange(form.withCount(it)) }, range = EditorState.COUNT_RANGE,
            )
        }
    }
}

@Composable
internal fun HistoryIsland(
    records: List<Completion>, allDay: Boolean, today: LocalDate, expanded: EditorSection?, onToggle: (EditorSection) -> Unit,
    onRestore: (Completion) -> Unit,
) {
    Island {
        SettingRow(
            stringResource(Res.string.editor_history), icon = Icons.Rounded.History, value = records.size.toString(),
            onClick = { onToggle(EditorSection.HISTORY) },
            expanded = expanded == EditorSection.HISTORY,
            expandedContent = {
                Reveal {
                    records.sortedWith(CompletionOrder.reversed()).take(HISTORY_ROWS).forEachIndexed { index, record ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                                Text(
                                    occurrenceText(record.occurrence, today, allDay),
                                    style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    stringResource(if (record.skipped) Res.string.editor_history_skipped else Res.string.editor_history_done),
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            // Нажали «Выполнено» случайно, в том числе в шторке, — последнее закрытие можно откатить.
                            if (index == 0) SticklyButton(stringResource(Res.string.action_restore), { onRestore(record) }, style = SticklyButtonStyle.TEXT)
                        }
                    }
                }
            },
        )
    }
}

private const val HISTORY_ROWS = 20

/**
 * Месяц прямо в строке. Тап по заголовку меняет сетку на выбор месяца и года — без отдельного окна.
 *
 * @param follow дата, за которой следует показанный месяц; null — месяц меняет только пользователь.
 */
@Composable
private fun DatePicker(
    follow: LocalDate?, today: LocalDate, selected: Set<LocalDate>, onDayClick: (LocalDate) -> Unit,
    isEnabled: (LocalDate) -> Boolean = { true }, initial: LocalDate = follow ?: today,
) {
    val months = rememberMonthPagerState(initial)
    val scope = rememberCoroutineScope()
    var choosing by rememberSaveable { mutableStateOf(false) }
    if (follow != null) LaunchedEffect(follow) { if (!months.shows(follow)) months.show(follow) }
    if (choosing) {
        MonthChooser(months.month, { month ->
            choosing = false
            scope.launch { months.show(month) }
        })
    } else {
        MonthCalendar(
            months, today, selected, onDayClick, style = MonthGridStyle.PICKER, isEnabled = isEnabled,
            onTitleClick = { choosing = true },
            onToday = if (months.shows(today)) null else ({ scope.launch { months.show(today) } }),
        )
    }
}

@Composable
private fun Hint(text: String, error: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Text(text, style = MaterialTheme.typography.bodyMedium, color = if (error) scheme.error else scheme.onSurfaceVariant)
}

/** Содержимое, которое после раскрытия и при смене [key] прокручивается в видимую область. */
@Composable
private fun Reveal(key: Any? = null, content: @Composable ColumnScope.() -> Unit) {
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(key) {
        delay(EXPAND_MS) // раньше высота ещё растёт
        requester.bringIntoView()
    }
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(requester), verticalArrangement = Arrangement.spacedBy(SticklySpacing.m), content = content)
}

private const val EXPAND_MS = 350L
