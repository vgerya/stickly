package com.stickly.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import com.stickly.core.data.StorageRecovery
import com.stickly.core.engine.ReminderService
import com.stickly.core.engine.SaveFolderResult
import com.stickly.core.model.Completion
import com.stickly.core.model.DeletedFolder
import com.stickly.core.model.DeletedReminder
import com.stickly.core.model.Folder
import com.stickly.ui.list.ReminderListState
import com.stickly.ui.list.reminderListState
import com.stickly.ui.list.timeToNextChange
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.toLocalDateTime

/** Действие, которое можно отменить. */
sealed interface UndoAction {
    data class Closed(val completion: Completion) : UndoAction
    data class Deleted(val deleted: DeletedReminder) : UndoAction
    data class FolderDeleted(val deleted: DeletedFolder) : UndoAction
    /** [from] — где напоминания были до переноса в [to]; null — «Без группы». */
    data class Moved(val from: Map<Long, Long?>, val to: Folder?) : UndoAction
}

/** Что сказать в снекбаре. */
sealed interface AppMessage {
    data class Text(val text: String) : AppMessage
    data class Snoozed(val until: LocalDateTime, val today: LocalDate) : AppMessage
    data object Gone : AppMessage
    data object AlreadyDone : AppMessage
    data object Failed : AppMessage
    /** С кнопкой «Отменить»: она возвращает все [actions]. */
    data class Undoable(val actions: List<UndoAction>) : AppMessage
}

data class PostedMessage(val id: Long, val message: AppMessage)

/** Общее состояние приложения: список, действия с «Отменить» и очередь снекбара. Переживает поворот. */
class AppViewModel(private val service: ReminderService) : ViewModel() {
    private val refresh = MutableStateFlow(0)

    /** null — ещё не загружено. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val list: StateFlow<ReminderListState?> =
        combine(service.reminders, service.history, service.folders, refresh) { reminders, history, folders, _ -> Triple(reminders, history, folders) }
            .flatMapLatest { (reminders, history, folders) ->
                flow {
                    while (currentCoroutineContext().isActive) {
                        val now = service.now()
                        val zone = service.timeZone()
                        emit(reminderListState(reminders, history, folders, now, zone))
                        // Таймер может сработать на долю миллисекунды раньше часов — не крутимся вхолостую.
                        delay(maxOf(timeToNextChange(reminders, now, zone), 10.milliseconds))
                    }
                }
            }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Доска сообщений: [note] показывается первым, под ним ждут отменяемые действия.
     * Поэтому «Отложено до 19:00» не отнимает «Отменить» у удаления, сделанного секундой раньше.
     */
    private data class Board(val id: Long = 0, val note: AppMessage? = null, val undo: List<UndoAction> = emptyList()) {
        val shown: PostedMessage?
            get() = (note ?: undo.takeIf { it.isNotEmpty() }?.let(AppMessage::Undoable))?.let { PostedMessage(id, it) }
    }

    private val board = MutableStateFlow(Board())
    val message: StateFlow<PostedMessage?> = board.map { it.shown }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** База была повреждена: сообщение висит, пока его не закроют. */
    val recovery: StateFlow<StorageRecovery?> = service.recovery

    fun acknowledgeRecovery() = act { service.acknowledgeRecovery() }

    /** Приложение вернулось на экран: время, пояс и дата могли измениться. */
    fun onResume() = refresh.update { it + 1 }

    /** Ошибка базы или шторки — сообщение, а не падение. */
    private fun act(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                post(AppMessage.Failed)
            }
        }
    }

    /** [occurrence] — что видел пользователь: второе быстрое нажатие не закроет следующее повторение. */
    fun complete(id: Long, occurrence: LocalDateTime?, skipped: Boolean = false) =
        act { service.complete(id, skipped, occurrence)?.let(::onCompleted) }

    fun snooze(id: Long, occurrence: LocalDateTime?, until: Instant) = act {
        // Листок может вернуться раньше, чем просили (к следующему повторению), — говорим, как вышло на самом деле.
        // null — пока лист был открыт, повторение закрыли из шторки: следующее не трогаем.
        val actual = service.snooze(id, until, occurrence)
        if (actual == null) post(if (service.get(id) == null) AppMessage.Gone else AppMessage.AlreadyDone)
        else {
            val zone = service.timeZone()
            post(AppMessage.Snoozed(actual.toLocalDateTime(zone), service.now().toLocalDateTime(zone).date))
        }
    }

    fun delete(id: Long) = act { service.delete(id)?.let(::onDeleted) }

    fun deleteFolder(id: Long) = act { service.deleteFolder(id)?.let { push(listOf(UndoAction.FolderDeleted(it))) } }

    fun moveToFolder(reminderIds: Collection<Long>, folder: Folder?) = act {
        val from = reminderIds.mapNotNull { service.get(it) }.filter { it.folderId != folder?.id }.associate { it.id to it.folderId }
        when {
            from.isEmpty() -> Unit
            service.moveToFolder(from.keys, folder?.id) -> push(listOf(UndoAction.Moved(from, folder)))
            else -> post(AppMessage.Failed)
        }
    }

    /**
     * Возвращает только то, что так и лежит, куда положили: переложенное потом ещё раз не трогаем.
     * Прежней группы уже нет — «Без группы».
     */
    private suspend fun moveBack(move: UndoAction.Moved) {
        val alive = service.folders.first().mapTo(HashSet()) { it.id }
        val target = move.to?.id
        val still = move.from.filterKeys { id ->
            val now = service.get(id) ?: return@filterKeys false
            now.folderId == target || (target !in alive && now.folderId == null)
        }
        still.entries.groupBy({ it.value }, { it.key }).forEach { (folder, ids) ->
            if (!service.moveToFolder(ids, folder)) service.moveToFolder(ids, null)
        }
    }

    /** null — не получилось, пользователь уже предупреждён. */
    suspend fun saveFolder(folder: Folder): SaveFolderResult? = try {
        service.saveFolder(folder)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        post(AppMessage.Failed)
        null
    }

    fun restore(completion: Completion) = act {
        service.undo(completion)
        // Уже вернули кнопкой «Вернуть» — в снекбаре отменять нечего.
        board.update { b ->
            val rest = b.undo.filterNot { it is UndoAction.Closed && it.completion == completion }
            if (rest.size == b.undo.size) b else b.copy(id = b.id + 1, undo = rest)
        }
    }

    fun onCompleted(completion: Completion) = push(listOf(UndoAction.Closed(completion)))

    fun onDeleted(deleted: DeletedReminder) = push(listOf(UndoAction.Deleted(deleted)))

    private fun push(actions: List<UndoAction>) = board.update { Board(it.id + 1, undo = it.undo + actions) }

    /** Показать сообщение без отмены. Ждущие «Отменить» появятся снова, когда оно закроется. */
    fun post(message: AppMessage) = board.update { it.copy(id = it.id + 1, note = message) }

    /** Снекбар [shown] закрыт сам или кнопкой ([undo]). */
    fun messageClosed(shown: PostedMessage, undo: Boolean) {
        val actions = (shown.message as? AppMessage.Undoable)?.actions.orEmpty()
        board.update {
            when {
                undo -> it.copy(id = it.id + 1, undo = it.undo - actions.toSet())
                it.id != shown.id -> it
                it.note != null -> it.copy(id = it.id + 1, note = null)
                else -> Board(it.id + 1)
            }
        }
        // Строго по одному и с конца: перенос из удалённой группы отменяется, когда сама группа уже вернулась.
        if (undo && actions.isNotEmpty()) act {
            var failure: Exception? = null
            for (action in actions.asReversed()) try {
                when (action) {
                    is UndoAction.Closed -> service.undo(action.completion)
                    is UndoAction.Deleted -> service.restoreDeleted(action.deleted)
                    is UndoAction.FolderDeleted -> service.restoreFolder(action.deleted)
                    is UndoAction.Moved -> moveBack(action)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Не вышло — возможность отменить остаётся, прежний порядок тоже.
                board.update { it.copy(id = it.id + 1, undo = listOf(action) + it.undo) }
                failure = e
            }
            failure?.let { throw it }
        }
    }

    /** У каждого экрана поверх вкладок своё хранилище ViewModel: закрыли — забыли черновик. */
    private val stores = HashMap<Int, ViewModelStore>()

    fun storeFor(entry: Int): ViewModelStore = stores.getOrPut(entry) { ViewModelStore() }

    fun clearStore(entry: Int) { stores.remove(entry)?.clear() }

    override fun onCleared() {
        stores.values.forEach { it.clear() }
        stores.clear()
    }
}
