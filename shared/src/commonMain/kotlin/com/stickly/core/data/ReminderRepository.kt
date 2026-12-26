package com.stickly.core.data

import com.stickly.core.model.Completion
import com.stickly.core.model.DeletedReminder
import com.stickly.core.model.Reminder
import kotlinx.coroutines.flow.Flow

/** Только хранение. Бизнес-правила — в [com.stickly.core.engine.ReminderEngine]. */
interface ReminderRepository {
    fun observeAll(): Flow<List<Reminder>>
    fun observeHistory(): Flow<List<Completion>>
    suspend fun getAll(): List<Reminder>
    suspend fun get(id: Long): Reminder?
    /** id == 0 — вставка, иначе запись под этим id (создаётся, если её уже удалили). Возвращает id. */
    suspend fun save(reminder: Reminder): Long
    /** Состояние и запись истории атомарно. Возвращает id записи истории или null.
     *  Удалённое напоминание не воскрешает: ничего не меняет и возвращает null. */
    suspend fun apply(reminder: Reminder, completion: Completion?): Long?
    /**
     * Атомарно удалить запись истории [completionId] и записать состояние [reminder].
     * Если записи уже нет (повторное «Отменить»), ничего не меняет и возвращает false.
     */
    suspend fun restore(reminder: Reminder, completionId: Long): Boolean
    /** Удаляет вместе с историей. Возвращает снимок для [restoreDeleted] или null, если такого id нет. */
    suspend fun delete(id: Long): DeletedReminder?
    /** Вернуть удалённое с прежними id. Если напоминание с этим id уже есть, ничего не меняет и возвращает false. */
    suspend fun restoreDeleted(deleted: DeletedReminder): Boolean
}
