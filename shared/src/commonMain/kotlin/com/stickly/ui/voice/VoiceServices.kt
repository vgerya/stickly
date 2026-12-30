package com.stickly.ui.voice

/** Распознавание речи — окно самой системы, поэтому доступ к микрофону приложению не нужен. */
interface VoiceServices {
    /** Есть чем распознавать. */
    val available: Boolean
    /** null — ничего не сказали или распознавать нечем. */
    suspend fun listen(): String?
}
