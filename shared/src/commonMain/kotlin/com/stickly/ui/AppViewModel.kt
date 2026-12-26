package com.stickly.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import com.stickly.core.engine.ReminderService
import com.stickly.core.model.Completion
import com.stickly.core.model.DeletedReminder
import com.stickly.ui.list.ReminderListState
import com.stickly.ui.list.reminderListState
import com.stickly.ui.list.timeToNextChange
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.toLocalDateTime

/** Что сказать в снекбаре. Варианты со списком — с «Отменить». */
sealed interface AppMessage {
    data class Text(val text: String) : AppMessage
    data class Snoozed(val until: LocalDateTime, val today: LocalDate) : AppMessage
    data object Gone : AppMessage
    data object AlreadyDone : AppMessage
    data class Done(val items: List<Completion>) : AppMessage
    data class Skipped(val items: List<Completion>) : AppMessage
    data class Deleted(val items: List<DeletedReminder>) : AppMessage
}

data class PostedMessage(val id: Long, val message: AppMessage)

/** Общее состояние приложения: список, действия с «Отменить» и очередь снекбара. Переживает поворот. */
class AppViewModel(private val service: ReminderService) : ViewModel() {
    private val refresh = MutableStateFlow(0)

    /** null — ещё не загружено. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val list: StateFlow<ReminderListState?> =
        combine(service.reminders, service.history, refresh) { reminders, history, _ -> reminders to history }
            .flatMapLatest { (reminders, history) ->
                flow {
                    while (currentCoroutineContext().isActive) {
                        val now = service.now()
                        val zone = service.timeZone()
                        emit(reminderListState(reminders, history, now, zone))
                        // Таймер может сработать на долю миллисекунды раньше часов — не крутимся вхолостую.
                        delay(maxOf(timeToNextChange(reminders, now, zone), 10.milliseconds))
                    }
                }
            }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val posted = MutableStateFlow<PostedMessage?>(null)
    val message: StateFlow<PostedMessage?> = posted.asStateFlow()

    /** Приложение вернулось на экран: время, пояс и дата могли измениться. */
    fun onResume() = refresh.update { it + 1 }

    /** [occurrence] — что видел пользователь: второе быстрое нажатие не закроет следующее повторение. */
    fun complete(id: Long, occurrence: LocalDateTime?, skipped: Boolean = false) {
        viewModelScope.launch { service.complete(id, skipped, occurrence)?.let(::onCompleted) }
    }

    fun snooze(id: Long, occurrence: LocalDateTime?, until: Instant) {
        viewModelScope.launch {
            val current = service.get(id)
            when {
                current == null -> post(AppMessage.Gone)
                // Пока лист был открыт, повторение закрыли из шторки: следующее не трогаем.
                current.next == null || current.next != occurrence -> post(AppMessage.AlreadyDone)
                else -> {
                    service.snooze(id, until)
                    val zone = service.timeZone()
                    post(AppMessage.Snoozed(until.toLocalDateTime(zone), service.now().toLocalDateTime(zone).date))
                }
            }
        }
    }

    fun delete(id: Long) {
        viewModelScope.launch { service.delete(id)?.let(::onDeleted) }
    }

    fun restore(completion: Completion) {
        viewModelScope.launch { service.undo(completion) }
    }

    fun onCompleted(completion: Completion) = post(
        if (completion.skipped) AppMessage.Skipped(listOf(completion)) else AppMessage.Done(listOf(completion)),
    )

    fun onDeleted(deleted: DeletedReminder) = post(AppMessage.Deleted(listOf(deleted)))

    private var lastMessageId = 0L

    fun post(message: AppMessage) {
        posted.value = PostedMessage(++lastMessageId, merge(posted.value?.message, message))
    }

    /** Подряд выполненные или удалённые отменяются вместе: новый снекбар не отнимает прежнее «Отменить». */
    private fun merge(old: AppMessage?, new: AppMessage): AppMessage = when {
        old is AppMessage.Done && new is AppMessage.Done -> AppMessage.Done(old.items + new.items)
        old is AppMessage.Skipped && new is AppMessage.Skipped -> AppMessage.Skipped(old.items + new.items)
        old is AppMessage.Deleted && new is AppMessage.Deleted -> AppMessage.Deleted(old.items + new.items)
        else -> new
    }

    /** Снекбар [shown] закрыт сам или кнопкой ([undo]). */
    fun messageClosed(shown: PostedMessage, undo: Boolean) {
        posted.update { if (it?.id == shown.id) null else it }
        if (undo) viewModelScope.launch {
            when (val m = shown.message) {
                is AppMessage.Done -> m.items.asReversed().forEach { service.undo(it) }
                is AppMessage.Skipped -> m.items.asReversed().forEach { service.undo(it) }
                is AppMessage.Deleted -> m.items.forEach { service.restoreDeleted(it) }
                else -> Unit
            }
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
