package com.stickly.core.data

import com.stickly.core.model.Completion
import com.stickly.core.model.Reminder
import kotlinx.coroutines.flow.Flow

/** Только хранение. Бизнес-правила — в [com.stickly.core.engine.ReminderEngine]. */
interface ReminderRepository {
    fun observeAll(): Flow<List<Reminder>>
    fun observeHistory(): Flow<List<Completion>>
    suspend fun getAll(): List<Reminder>
    suspend fun get(id: Long): Reminder?
    /** id == 0 — вставка. Возвращает id. */
    suspend fun save(reminder: Reminder): Long
    /** Состояние и запись истории атомарно. Возвращает id записи истории или null. */
    suspend fun apply(reminder: Reminder, completion: Completion?): Long?
    suspend fun restore(reminder: Reminder, completionId: Long)
    suspend fun delete(id: Long)
}
