package com.stickly.app

import com.stickly.core.data.ReminderRepository
import com.stickly.core.model.Completion
import com.stickly.core.model.DeletedFolder
import com.stickly.core.model.DeletedReminder
import com.stickly.core.model.Folder
import com.stickly.core.model.Reminder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDateTime

/** Хранилище в памяти для тестов экранов. Записи истории без группы получают собственную, равную id. */
class FakeReminderRepository(
    reminders: List<Reminder> = emptyList(), history: List<Completion> = emptyList(), folders: List<Folder> = emptyList(),
) : ReminderRepository {
    private data class Data(val reminders: List<Reminder>, val history: List<Completion>, val folders: List<Folder>)

    private val data = MutableStateFlow(Data(reminders, history.map { if (it.groupId == 0L) it.copy(groupId = it.id) else it }, folders))
    private var lastId = 1000L

    override fun observeAll() = data.map { it.reminders }
    override fun observeHistory() = data.map { d -> d.history.sortedByDescending { it.completedAt } }
    override suspend fun getAll() = data.value.reminders
    override suspend fun get(id: Long) = data.value.reminders.find { it.id == id }

    override suspend fun save(reminder: Reminder): Long {
        val saved = (if (reminder.id == 0L) reminder.copy(id = ++lastId) else reminder).living()
        data.value = data.value.let { d -> d.copy(reminders = d.reminders.filter { it.id != saved.id } + saved) }
        return saved.id
    }

    override suspend fun apply(reminder: Reminder, completions: List<Completion>): List<Completion> {
        if (get(reminder.id) == null) return emptyList()
        save(reminder)
        val group = lastId + 1
        val entries = completions.map { it.copy(id = ++lastId, groupId = group) }
        data.value = data.value.copy(history = data.value.history + entries)
        return entries
    }

    override suspend fun completionGroup(groupId: Long) =
        data.value.history.filter { it.groupId == groupId }.sortedBy { it.occurrence }

    override suspend fun hold(marks: Map<Long, LocalDateTime>) {
        data.value = data.value.let { d ->
            d.copy(reminders = d.reminders.map { r -> marks[r.id]?.let { r.copy(heldThrough = it) } ?: r })
        }
    }

    override suspend fun restore(reminder: Reminder, groupId: Long): Boolean {
        if (completionGroup(groupId).isEmpty()) return false
        save(reminder)
        data.value = data.value.copy(history = data.value.history.filter { it.groupId != groupId })
        return true
    }

    override suspend fun delete(id: Long): DeletedReminder? {
        val reminder = get(id) ?: return null
        val own = data.value.history.filter { it.reminderId == id }
        data.value = data.value.let { it.copy(reminders = it.reminders - reminder, history = it.history - own.toSet()) }
        return DeletedReminder(reminder, own)
    }

    override suspend fun restoreDeleted(deleted: DeletedReminder): Boolean {
        if (get(deleted.reminder.id) != null) return false
        data.value = data.value.let { it.copy(reminders = it.reminders + deleted.reminder.living(), history = it.history + deleted.history) }
        return true
    }

    private fun Reminder.living() = if (data.value.folders.any { it.id == folderId }) this else copy(folderId = null)

    override fun observeFolders() = data.map { d -> d.folders.sortedWith(compareBy({ it.position }, { it.id })) }
    override suspend fun getFolders() = data.value.folders

    override suspend fun saveFolder(folder: Folder): Long {
        val saved = if (folder.id != 0L) folder
        else folder.copy(id = ++lastId, position = (data.value.folders.maxOfOrNull { it.position } ?: -1) + 1)
        data.value = data.value.let { d -> d.copy(folders = d.folders.filter { it.id != saved.id } + saved) }
        return saved.id
    }

    override suspend fun deleteFolder(id: Long): DeletedFolder? {
        val folder = data.value.folders.find { it.id == id } ?: return null
        val own = data.value.reminders.filter { it.folderId == id }.map { it.id }
        data.value = data.value.let { it.copy(folders = it.folders - folder) }
        assign(own, null)
        return DeletedFolder(folder, own)
    }

    override suspend fun restoreFolder(deleted: DeletedFolder): Boolean {
        if (data.value.folders.any { it.id == deleted.folder.id }) return false
        saveFolder(deleted.folder)
        assign(data.value.reminders.filter { it.id in deleted.reminderIds && it.folderId == null }.map { it.id }, deleted.folder.id)
        return true
    }

    override suspend fun moveToFolder(reminderIds: Collection<Long>, folderId: Long?): Boolean {
        if (folderId != null && data.value.folders.none { it.id == folderId }) return false
        assign(reminderIds, folderId)
        return true
    }

    private fun assign(ids: Collection<Long>, folderId: Long?) {
        data.value = data.value.let { d -> d.copy(reminders = d.reminders.map { if (it.id in ids) it.copy(folderId = folderId) else it }) }
    }
}
