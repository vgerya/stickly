package com.stickly.app

import com.stickly.core.data.ReminderRepository
import com.stickly.core.model.Completion
import com.stickly.core.model.DeletedReminder
import com.stickly.core.model.Reminder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** Хранилище в памяти для тестов экранов. */
class FakeReminderRepository(reminders: List<Reminder> = emptyList(), history: List<Completion> = emptyList()) : ReminderRepository {
    private data class Data(val reminders: List<Reminder>, val history: List<Completion>)

    private val data = MutableStateFlow(Data(reminders, history))
    private var lastId = 1000L

    override fun observeAll() = data.map { it.reminders }
    override fun observeHistory() = data.map { d -> d.history.sortedByDescending { it.completedAt } }
    override suspend fun getAll() = data.value.reminders
    override suspend fun get(id: Long) = data.value.reminders.find { it.id == id }

    override suspend fun save(reminder: Reminder): Long {
        val saved = if (reminder.id == 0L) reminder.copy(id = ++lastId) else reminder
        data.value = data.value.let { d -> d.copy(reminders = d.reminders.filter { it.id != saved.id } + saved) }
        return saved.id
    }

    override suspend fun apply(reminder: Reminder, completion: Completion?): Long? {
        if (get(reminder.id) == null) return null
        save(reminder)
        val entry = completion?.copy(id = ++lastId) ?: return null
        data.value = data.value.copy(history = data.value.history + entry)
        return entry.id
    }

    override suspend fun restore(reminder: Reminder, completionId: Long): Boolean {
        if (data.value.history.none { it.id == completionId }) return false
        save(reminder)
        data.value = data.value.copy(history = data.value.history.filter { it.id != completionId })
        return true
    }

    override suspend fun delete(id: Long): DeletedReminder? {
        val reminder = get(id) ?: return null
        val own = data.value.history.filter { it.reminderId == id }
        data.value = Data(data.value.reminders - reminder, data.value.history - own.toSet())
        return DeletedReminder(reminder, own)
    }

    override suspend fun restoreDeleted(deleted: DeletedReminder): Boolean {
        if (get(deleted.reminder.id) != null) return false
        data.value = Data(data.value.reminders + deleted.reminder, data.value.history + deleted.history)
        return true
    }
}
