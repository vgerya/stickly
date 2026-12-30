package com.stickly.ui.list

import androidx.compose.runtime.Immutable
import com.stickly.core.engine.FolderOverview
import com.stickly.core.engine.ReminderEngine
import com.stickly.core.model.Completion
import com.stickly.core.model.Folder
import com.stickly.core.model.Place
import com.stickly.core.model.PlaceTrigger
import com.stickly.core.model.Recurrence
import com.stickly.core.model.Reminder
import com.stickly.core.model.ReminderColor
import com.stickly.ui.components.ReminderCardState
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.atTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** Всё, что нужно карточке списка. Равные значения — карточка не перерисовывается. */
@Immutable
data class ReminderItem(
    val id: Long,
    val title: String,
    val notes: String,
    val color: ReminderColor,
    val state: ReminderCardState,
    /** Что показать: момент повторения, для отложенных — до какого отложено, для выполненных — когда выполнено. */
    val at: LocalDateTime,
    val allDay: Boolean,
    val recurrence: Recurrence?,
    val startDate: LocalDate,
    /** Текущее незакрытое повторение (reminder.next) — его ждут «Выполнено» и «Отложить»; null — всё выполнено. */
    val occurrence: LocalDateTime?,
    /** Сколько повторений пропущено сверх текущего. */
    val missed: Int = 0,
    /** Запись, которую откатит «Вернуть». */
    val restore: Completion? = null,
    val folderId: Long? = null,
    val folderName: String? = null,
    val place: Place? = null,
    val placeTrigger: PlaceTrigger? = null,
    val photos: List<String> = emptyList(),
)

/** Карточка группы: что висит, что ближайшее и сколько всего. */
@Immutable
data class GroupItem(
    /** null — «Без группы». */
    val folder: Folder?,
    val pinned: Int,
    val active: Int,
    val done: Int,
    /** Чьё событие ближайшее и когда оно. Может быть и у висящего: тогда это его следующее повторение. */
    val nextTitle: String?,
    val nextAt: LocalDateTime?,
    /** Показывать «весь день» вместо времени. */
    val nextAllDay: Boolean,
    /** Названия висящих, самые старые первыми. */
    val hanging: List<String>,
    /** Остальные активные по времени: не висящие и не ближайшее. */
    val others: List<String>,
)

enum class ListSectionKind { TODAY, TOMORROW, THIS_WEEK, LATER }

@Immutable
data class ListSection(val kind: ListSectionKind, val items: List<ReminderItem>)

@Immutable
data class ReminderListState(
    val today: LocalDate,
    val pinned: List<ReminderItem>,
    val sections: List<ListSection>,
    val done: List<ReminderItem>,
    val groups: List<GroupItem> = emptyList(),
    /** Все группы, в том числе пустые, по position. */
    val folders: List<Folder> = emptyList(),
    /** Сейчас, с точностью до минуты: отметка на шкале и «5 мин назад». */
    val now: LocalDateTime = today.atTime(0, 0),
) {
    val all: List<ReminderItem> = pinned + sections.flatMap { it.items } + done

    fun find(id: Long): ReminderItem? = all.firstOrNull { it.id == id }

    fun folder(id: Long?): Folder? = folders.firstOrNull { it.id == id }

    /** Те же секции, но только одной группы; null — «Без группы». */
    fun inFolder(id: Long?): ReminderListState = copy(
        pinned = pinned.filter { it.folderId == id },
        sections = sections.mapNotNull { s -> s.items.filter { it.folderId == id }.takeIf { it.isNotEmpty() }?.let { s.copy(items = it) } },
        done = done.filter { it.folderId == id },
    )

    /** Поиск по названию, заметке, группе и месту без учёта регистра; «ё» и «е» равнозначны. */
    fun search(query: String): List<ReminderItem> {
        val needle = query.trim().normalized()
        return if (needle.isEmpty()) all
        else all.filter { needle in it.title.normalized() || needle in it.notes.normalized() || needle in it.folderName.orEmpty().normalized() ||
                needle in it.place?.name.orEmpty().normalized() || needle in it.place?.address.orEmpty().normalized() }
    }

    private fun String.normalized() = lowercase().replace('ё', 'е')
}

/** Порядок записей истории: последняя закрытая — наибольшая. */
val CompletionOrder: Comparator<Completion> = compareBy({ it.completedAt }, { it.occurrence }, { it.id })

/** Последнее закрытие каждого напоминания: только его и можно «Вернуть». */
fun latestCompletions(history: List<Completion>): Map<Long, Completion> =
    history.groupBy { it.reminderId }.mapValues { (_, list) -> list.maxWith(CompletionOrder) }

/** Раскладывает напоминания по секциям экрана на момент [now]. */
fun reminderListState(
    reminders: List<Reminder>, history: List<Completion>, folders: List<Folder>, now: Instant, zone: TimeZone,
): ReminderListState {
    val folderById = folders.associateBy { it.id }
    val local = now.toLocalDateTime(zone)
    val today = local.date
    val lastCompletion = latestCompletions(history)
    val items = reminders.map { it.toItem(lastCompletion[it.id], folderById[it.folderId], now, zone) }
    val byState = items.groupBy {
        when (it.state) {
            ReminderCardState.PINNED, ReminderCardState.OVERDUE -> 0
            ReminderCardState.UPCOMING, ReminderCardState.SNOOZED -> 1
            ReminderCardState.DONE -> 2
        }
    }
    val order = compareBy<ReminderItem>({ it.at }, { it.id })
    val upcoming = byState[1].orEmpty().sortedWith(order).groupBy { sectionOf(it.at.date, today) }
    val pinned = byState[0].orEmpty().sortedWith(order)
    val pinnedByFolder = pinned.groupBy { it.folderId }
    val waitingByFolder = byState[1].orEmpty().sortedWith(order).groupBy { it.folderId }
    return ReminderListState(
        today = today,
        pinned = pinned,
        sections = ListSectionKind.entries.mapNotNull { kind -> upcoming[kind]?.let { ListSection(kind, it) } },
        done = byState[2].orEmpty().sortedWith(order.reversed()),
        groups = FolderOverview.summaries(folders, reminders, now, zone).map { s ->
            GroupItem(
                folder = s.folder, pinned = s.pinned, active = s.active, done = s.done,
                nextTitle = s.next?.title, nextAt = s.nextAt?.toLocalDateTime(zone),
                // Отложили на час — важен час, а не «весь день».
                nextAllDay = s.next?.let { it.allDay && it.snoozedUntil != s.nextAt } ?: false,
                hanging = pinnedByFolder[s.folder?.id].orEmpty().map { it.title },
                others = waitingByFolder[s.folder?.id].orEmpty().filter { it.id != s.next?.id }.map { it.title },
            )
        },
        folders = folders,
        now = today.atTime(local.hour, local.minute),
    )
}

/** Через сколько список может измениться сам: ближайшее закрепление, полночь, но не реже раза в минуту. */
fun timeToNextChange(reminders: List<Reminder>, now: Instant, zone: TimeZone): Duration {
    val midnight = now.toLocalDateTime(zone).date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone)
    val due = reminders.mapNotNull { r -> ReminderEngine.nextChange(r, now, zone)?.takeIf { it > now } }.minOrNull()
    return minOf(due ?: midnight, midnight, now + 1.minutes) - now
}

private fun sectionOf(date: LocalDate, today: LocalDate): ListSectionKind = when {
    date <= today -> ListSectionKind.TODAY
    date == today.plus(1, DateTimeUnit.DAY) -> ListSectionKind.TOMORROW
    date <= today.plus(7 - today.dayOfWeek.isoDayNumber, DateTimeUnit.DAY) -> ListSectionKind.THIS_WEEK
    else -> ListSectionKind.LATER
}

private fun Reminder.toItem(last: Completion?, folder: Folder?, now: Instant, zone: TimeZone): ReminderItem {
    val current = next
    // Та же функция, что и у шторки: показываем последнее наступившее повторение и сколько пропущено до него.
    val pinned = ReminderEngine.pinned(this, now, zone)
    val snooze = snoozedUntil?.takeIf { it > now }
    return ReminderItem(
        id = id, title = title, notes = notes, color = color,
        state = when {
            current == null -> ReminderCardState.DONE
            pinned != null -> if (pinned.missed > 0) ReminderCardState.OVERDUE else ReminderCardState.PINNED
            snooze != null -> ReminderCardState.SNOOZED
            else -> ReminderCardState.UPCOMING
        },
        at = when {
            current == null -> last?.completedAt?.toLocalDateTime(zone) ?: startDate.atTime(time)
            pinned != null -> pinned.occurrence
            snooze != null -> snooze.toLocalDateTime(zone)
            else -> current
        },
        allDay = allDay && current != null,
        recurrence = recurrence, startDate = startDate, occurrence = current,
        missed = pinned?.missed ?: 0,
        restore = last.takeIf { current == null },
        folderId = folder?.id, folderName = folder?.name, place = place, placeTrigger = placeTrigger, photos = photos,
    )
}
