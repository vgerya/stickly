package com.stickly.core.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Следит за целостью базы. Реализует платформа, которая умеет подменить повреждённый файл. */
internal interface StorageGuard {
    val recovery: StateFlow<StorageRecovery?>
    /** Растёт при каждой подмене базы: сорвавшееся чтение после этого можно повторить. */
    val generation: Int
    val needsSalvage: Boolean
    fun salvaged()
    fun acknowledge()

    object None : StorageGuard {
        override val recovery = MutableStateFlow<StorageRecovery?>(null)
        override val generation = 0
        override val needsSalvage = false
        override fun salvaged() = Unit
        override fun acknowledge() = Unit
    }
}
