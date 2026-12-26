package com.stickly.core.engine

import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** Быстрые варианты «Отложить». Общие для шторки, списка и будущей iOS-версии. */
enum class SnoozePreset { MIN_10, MIN_30, HOUR_1, HOUR_3, THIS_EVENING, TOMORROW_MORNING, NEXT_MONDAY;

    /** null — вариант сейчас не имеет смысла (например «вечером» в 22:00). Вечер 19:00, утро 9:00. */
    fun resolve(now: Instant, zone: TimeZone): Instant? {
        val today = now.toLocalDateTime(zone).date
        fun at(date: LocalDate, time: LocalTime) = date.atTime(time).toInstant(zone).takeIf { it > now }
        return when (this) {
            MIN_10 -> now + 10.minutes
            MIN_30 -> now + 30.minutes
            HOUR_1 -> now + 1.hours
            HOUR_3 -> now + 3.hours
            THIS_EVENING -> at(today, EVENING)
            TOMORROW_MORNING -> at(today.plus(1, DateTimeUnit.DAY), MORNING)
            NEXT_MONDAY -> at(today.plus(8 - today.dayOfWeek.isoDayNumber, DateTimeUnit.DAY), MORNING)
        }
    }

    private companion object {
        val EVENING = LocalTime(19, 0)
        val MORNING = LocalTime(9, 0)
    }
}
