package com.stickly.core.widget

import com.stickly.core.model.Folder
import com.stickly.core.model.Reminder
import com.stickly.core.shade.FreshestFirst
import com.stickly.core.shade.PinnedItem
import com.stickly.core.shade.ShadeSnapshot
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/**
 * Ещё не висящее напоминание. [occurrence] — его reminder.next.
 * [at] — что показать: срок отсрочки или момент самого события (не закрепления), как в списке приложения.
 */
data class UpcomingItem(val reminder: Reminder, val occurrence: LocalDateTime, val at: Instant)

/** Содержимое виджета, общее для Android и будущей iOS-версии. */
data class WidgetContent(
    /** Выбранная группа; null — виджет показывает все напоминания. */
    val folder: Folder?,
    /** Висящие, в том же порядке, что в шторке: свежие первыми. */
    val pinned: List<PinnedItem>,
    /** Сколько висит всего, даже если не поместилось в [pinned]. */
    val pinnedTotal: Int,
    val upcoming: List<UpcomingItem>,
    /** Полночь: сменятся «сегодня» и «завтра». Остальные перемены приходят со сверкой. */
    val updateAt: Instant,
)

/**
 * [folderId] удалённой группы — то же, что null: все напоминания. [limit] — сколько строк всего; висящие занимают их
 * первыми. Напоминание, которое не удалось рассчитать, пропускается и остальным не мешает.
 */
fun widgetContent(
    reminders: List<Reminder>, folders: List<Folder>, folderId: Long?, now: Instant, zone: TimeZone,
    limit: Int = Int.MAX_VALUE,
): WidgetContent {
    val folder = folders.firstOrNull { it.id == folderId }
    val chosen = if (folder == null) reminders else reminders.filter { it.folderId == folder.id }
    val snapshot = ShadeSnapshot.of(chosen, now, zone)
    val pinned = snapshot.pinned.sortedWith(FreshestFirst)
    val taken = pinned.mapTo(HashSet(snapshot.unresolved)) { it.reminder.id }
    val upcoming = chosen.filter { it.id !in taken }
        .mapNotNull { r -> r.next?.let { UpcomingItem(r, it, r.snoozedUntil ?: it.toInstant(zone)) } }
        .sortedWith(compareBy({ it.at }, { it.reminder.id }))
    val rows = limit.coerceAtLeast(0)
    return WidgetContent(
        folder = folder,
        pinned = pinned.take(rows),
        pinnedTotal = pinned.size,
        upcoming = upcoming.take((rows - pinned.size).coerceAtLeast(0)),
        updateAt = now.toLocalDateTime(zone).date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone),
    )
}
