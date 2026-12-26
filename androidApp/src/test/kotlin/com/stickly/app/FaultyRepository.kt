package com.stickly.app

import com.stickly.core.data.ReminderRepository
import com.stickly.core.model.DeletedReminder
import com.stickly.core.model.Reminder
import kotlinx.coroutines.CompletableDeferred

/** Хранилище, которое ломается или медлит по команде теста. */
class FaultyRepository(private val inner: ReminderRepository) : ReminderRepository by inner {
    var broken = false
    /** Сохранение ждёт, пока не откроют. */
    var gate: CompletableDeferred<Unit>? = null

    private fun check() { if (broken) error("База недоступна") }

    override suspend fun get(id: Long): Reminder? { check(); return inner.get(id) }
    override suspend fun save(reminder: Reminder): Long { gate?.await(); check(); return inner.save(reminder) }
    override suspend fun delete(id: Long): DeletedReminder? { check(); return inner.delete(id) }
    override suspend fun restoreDeleted(deleted: DeletedReminder): Boolean { check(); return inner.restoreDeleted(deleted) }
}
