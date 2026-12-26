package com.stickly.core.engine

import com.stickly.core.model.Folder
import com.stickly.core.model.Reminder
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

/** Сводка по группе. */
data class FolderSummary(
    /** null — «Без группы». */
    val folder: Folder?,
    /** Сколько висит сейчас. */
    val pinned: Int,
    /** Сколько не выполнено всего, вместе с висящими. */
    val active: Int,
    val done: Int,
    /** Ближайшее из ещё не висящих. */
    val next: Reminder?,
    /** Когда [next] закрепится. */
    val nextAt: Instant?,
)

object FolderOverview {
    /**
     * Сводки всех групп, в том числе пустых: сначала те, где что-то висит, затем по ближайшему моменту, затем по имени.
     * Последней — «Без группы», если там что-то есть.
     */
    fun summaries(folders: List<Folder>, reminders: List<Reminder>, now: Instant, zone: TimeZone): List<FolderSummary> {
        val known = folders.mapTo(HashSet()) { it.id }
        // Группу могли удалить между двумя чтениями: её напоминания уже «без группы».
        val byFolder = reminders.groupBy { r -> r.folderId?.takeIf { it in known } }
        val named = folders.map { summary(it, byFolder[it.id].orEmpty(), now, zone) }.sortedWith(
            compareBy<FolderSummary> { it.pinned == 0 }
                .thenBy(nullsLast<Instant>()) { it.nextAt }
                .thenBy { it.folder!!.name.lowercase() }
                .thenBy { it.folder!!.id },
        )
        val loose = byFolder[null] ?: return named
        return named + summary(null, loose, now, zone)
    }

    private fun summary(folder: Folder?, reminders: List<Reminder>, now: Instant, zone: TimeZone): FolderSummary {
        val active = reminders.filter { it.next != null }
        val (pinned, waiting) = active.partition { ReminderEngine.isPinned(it, now, zone) }
        val next = waiting.map { it to ReminderEngine.triggerAt(it, zone)!! }
            .minWithOrNull(compareBy({ it.second }, { it.first.id }))
        return FolderSummary(
            folder = folder,
            pinned = pinned.size,
            active = active.size,
            done = reminders.size - active.size,
            next = next?.first,
            nextAt = next?.second,
        )
    }
}
