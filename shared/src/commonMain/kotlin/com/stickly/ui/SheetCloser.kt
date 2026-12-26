package com.stickly.ui

import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Выполняет выбранное действие ровно один раз и плавно закрывает лист. */
@Stable
class SheetCloser internal constructor(val state: SheetState, private val scope: CoroutineScope, private val dismissed: () -> Unit) {
    private var closing = false

    fun close(action: () -> Unit) {
        if (closing) return
        closing = true
        action()
        scope.launch { state.hide() }.invokeOnCompletion { dismissed() }
    }
}

@Composable
fun rememberSheetCloser(onDismiss: () -> Unit): SheetCloser {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val dismissed by rememberUpdatedState(onDismiss)
    return remember(state, scope) { SheetCloser(state, scope) { dismissed() } }
}
