package com.stickly.core.engine

import kotlin.time.Instant
import kotlinx.datetime.TimeZone

/** Быстрые варианты «Отложить». Общие для шторки, списка и будущей iOS-версии. */
enum class SnoozePreset { MIN_10, MIN_30, HOUR_1, HOUR_3, THIS_EVENING, TOMORROW_MORNING, NEXT_MONDAY;

    /** null — вариант сейчас не имеет смысла (например «вечером» в 22:00). Вечер 19:00, утро 9:00. */
    fun resolve(now: Instant, zone: TimeZone): Instant? = TODO("engineer-core")
}
