package com.stickly.core

import com.stickly.core.engine.SnoozePreset.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

class SnoozePresetTest {
    private val zone = TimeZone.of("Europe/Berlin")
    private fun at(s: String) = LocalDateTime.parse(s).toInstant(zone)
    private fun check(now: String, preset: com.stickly.core.engine.SnoozePreset, expected: String?) =
        assertEquals(expected, preset.resolve(at(now), zone)?.toLocalDateTime(zone)?.toString())

    @Test fun relative() {
        check("2026-01-07T23:55", MIN_10, "2026-01-08T00:05")
        check("2026-01-07T10:00", MIN_30, "2026-01-07T10:30")
        check("2026-01-07T10:00", HOUR_1, "2026-01-07T11:00")
        check("2026-03-29T01:30", HOUR_3, "2026-03-29T05:30") // часы переведены вперёд: прошло ровно 3 часа
    }

    @Test fun evening() {
        check("2026-01-07T18:59", THIS_EVENING, "2026-01-07T19:00")
        assertNull(THIS_EVENING.resolve(at("2026-01-07T19:00"), zone))
        assertNull(THIS_EVENING.resolve(at("2026-01-07T22:00"), zone))
    }

    @Test fun morningAndMonday() {
        check("2026-03-28T12:00", TOMORROW_MORNING, "2026-03-29T09:00")
        check("2026-12-31T23:59", TOMORROW_MORNING, "2027-01-01T09:00")
        check("2026-01-07T10:00", NEXT_MONDAY, "2026-01-12T09:00")
        check("2026-01-05T08:00", NEXT_MONDAY, "2026-01-12T09:00") // в понедельник — следующий
        check("2026-01-11T10:00", NEXT_MONDAY, "2026-01-12T09:00")
    }
}
