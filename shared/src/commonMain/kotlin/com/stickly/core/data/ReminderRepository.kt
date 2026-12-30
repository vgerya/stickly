package com.stickly.core.data

import com.stickly.core.model.Completion
import com.stickly.core.model.DeletedFolder
import com.stickly.core.model.DeletedReminder
import com.stickly.core.model.Folder
import com.stickly.core.model.Reminder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDateTime

/** Что пришлось сделать с повреждённой базой. */
enum class StorageRecovery {
    /** Восстановлена из копии: самые последние изменения могли пропасть. */
    RESTORED,
    /** Исправной копии не было: уцелело только то, что висело в шторке. */
    LOST,
}

private val NoRecovery = MutableStateFlow<StorageRecovery?>(null)

/**
 * Только хранение. Бизнес-правила — в [com.stickly.core.engine.ReminderEngine].
 * Напоминание, записанное с folderId несуществующей группы, оказывается без группы.
 */
interface ReminderRepository {
    fun observeAll(): Flow<List<Reminder>>
    fun observeHistory(): Flow<List<Completion>>
    suspend fun getAll(): List<Reminder>
    suspend fun get(id: Long): Reminder?
    /** id == 0 — вставка, иначе запись под этим id (создаётся, если её уже удалили). Возвращает id. */
    suspend fun save(reminder: Reminder): Long
    /**
     * Состояние и записи истории атомарно. Возвращает записи с присвоенными id и общим groupId.
     * Удалённое напоминание не воскрешает: ничего не меняет и возвращает пустой список.
     */
    suspend fun apply(reminder: Reminder, completions: List<Completion> = emptyList()): List<Completion>
    /** Записи одного «Выполнено» по возрастанию occurrence. */
    suspend fun completionGroup(groupId: Long): List<Completion>
    /** Записать только heldThrough (id → повторение). Остальное не трогает. */
    suspend fun hold(marks: Map<Long, LocalDateTime>)
    /**
     * Атомарно удалить группу истории [groupId] и записать состояние [reminder].
     * Если группы уже нет (повторное «Отменить»), ничего не меняет и возвращает false.
     */
    suspend fun restore(reminder: Reminder, groupId: Long): Boolean
    /** Удаляет вместе с историей. Возвращает снимок для [restoreDeleted] или null, если такого id нет. */
    suspend fun delete(id: Long): DeletedReminder?
    /** Вернуть удалённое с прежними id. Если напоминание с этим id уже есть, ничего не меняет и возвращает false. */
    suspend fun restoreDeleted(deleted: DeletedReminder): Boolean

    /** Ключи событий календаря, удалённых в Stickly. Пополняет их [delete], возвращает — [restoreDeleted]. */
    suspend fun skippedEvents(): Set<String> = emptySet()
    /** Событие исчезло из календаря: убрать напоминание, не запоминая ключ. */
    suspend fun dropEvent(id: Long) { delete(id) }
    suspend fun forgetSkippedEvents() {}

    fun observeFolders(): Flow<List<Folder>>
    suspend fun getFolders(): List<Folder>
    /** id == 0 — вставка в конец (position назначается), иначе запись под этим id. Возвращает id. */
    suspend fun saveFolder(folder: Folder): Long
    /** Удаляет группу; её напоминания остаются без группы. null — такой нет. */
    suspend fun deleteFolder(id: Long): DeletedFolder?
    /**
     * Вернуть группу с прежним id и её напоминания — кроме удалённых и уже переложенных в другую группу.
     * Если группа с этим id есть, ничего не меняет и возвращает false.
     */
    suspend fun restoreFolder(deleted: DeletedFolder): Boolean
    /** Меняет только группу. null — «Без группы». false — группы [folderId] нет, ничего не изменилось. */
    suspend fun moveToFolder(reminderIds: Collection<Long>, folderId: Long?): Boolean

    /** Не null — с базой случилась беда, о которой пользователь ещё не знает. Переживает перезапуск. */
    val recovery: StateFlow<StorageRecovery?> get() = NoRecovery.asStateFlow()
    /** Пользователь прочитал сообщение о [recovery]. */
    suspend fun acknowledgeRecovery() {}
    /** Базу только что заменили: напоминания из шторки нужно вернуть через [salvage] прежде, чем что-то снимать. */
    suspend fun needsSalvage(): Boolean = false
    /** Добавить из [hanging] те, которых в базе нет, с прежними id и больше этого не требовать. */
    suspend fun salvage(hanging: List<Reminder>) {}
}
