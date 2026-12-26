package com.stickly.ui.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stickly.core.engine.ReminderService
import com.stickly.core.model.Completion
import com.stickly.core.model.DeletedReminder
import com.stickly.core.model.Reminder
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDateTime

/** Чем закончилось действие редактора. Ждёт, пока экран его обработает, поэтому поворот его не теряет. */
sealed interface EditorOutcome {
    /** [reminder] — как сохранилось; null — исчезло сразу после сохранения. */
    data class Saved(val reminder: Reminder?) : EditorOutcome
    /** null — закрывать уже нечего. */
    data class Completed(val completion: Completion?) : EditorOutcome
    data class Restored(val reminder: Reminder?) : EditorOutcome
    data class Deleted(val deleted: DeletedReminder?) : EditorOutcome
    data object Failed : EditorOutcome
}

/** Действия редактора живут дольше экрана: поворот посреди сохранения ничего не обрывает и не дублирует. */
class EditorViewModel(private val service: ReminderService) : ViewModel() {
    private val _busy = MutableStateFlow(false)
    /** Одно действие за раз: второй тап по «Сохранить» ничего не делает. */
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _outcome = MutableStateFlow<EditorOutcome?>(null)
    val outcome: StateFlow<EditorOutcome?> = _outcome.asStateFlow()

    private val _savedId = MutableStateFlow<Long?>(null)
    /** id созданного напоминания: следующее «Сохранить» изменит его, а не создаст ещё одно. */
    val savedId: StateFlow<Long?> = _savedId.asStateFlow()

    fun save(id: Long?, form: EditorState) = act {
        val target = id ?: _savedId.value
        val saved = service.save(form.toReminder(target?.let { service.get(it) }, service.now()))
        _savedId.value = saved
        EditorOutcome.Saved(service.get(saved))
    }

    fun complete(id: Long, occurrence: LocalDateTime?) = act { EditorOutcome.Completed(service.complete(id, occurrence = occurrence)) }

    fun restore(completion: Completion) = act {
        service.undo(completion)
        EditorOutcome.Restored(service.get(completion.reminderId))
    }

    fun delete(id: Long) = act { EditorOutcome.Deleted(service.delete(id)) }

    fun handled(shown: EditorOutcome) {
        _outcome.compareAndSet(shown, null)
        _busy.value = false
    }

    private fun act(block: suspend () -> EditorOutcome) {
        if (!_busy.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            _outcome.value = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                EditorOutcome.Failed
            }
        }
    }
}
