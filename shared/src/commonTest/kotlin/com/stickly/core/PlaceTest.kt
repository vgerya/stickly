package com.stickly.core

import com.stickly.core.model.GeoPoint
import com.stickly.core.model.Place
import com.stickly.core.model.Reminder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

class PlaceTest {
    @Test fun cleaning() {
        assertNull(Place.clean(null))
        assertNull(Place.clean(Place("  ", " ")))
        assertEquals(Place("Офис"), Place.clean(Place("  Офис \n")))
        assertEquals(Place("Садовая, 5", "", GeoPoint(1.0, 2.0)), Place.clean(Place("", "Садовая,  5", GeoPoint(1.0, 2.0))))
        assertNull(Place.clean(Place("А", "", GeoPoint(91.0, 0.0)))?.point)
        assertNull(Place.clean(Place("А", "", GeoPoint(Double.NaN, 0.0)))?.point)
    }

    @Test fun recentHasNoRepeats() {
        fun r(id: Long, place: Place?) = Reminder(
            id = id, title = "$id", startDate = LocalDate(2026, 1, 1), time = LocalTime(9, 0),
            createdAt = Instant.fromEpochSeconds(id), place = place,
        )
        val list = listOf(r(1, Place("Дом")), r(2, Place("Офис")), r(3, null), r(4, Place("дом")))
        assertEquals(listOf("дом", "Офис"), Place.recent(list).map { it.name })
    }

    @Test fun distance() {
        assertTrue(GeoPoint(50.0, 30.0).distanceTo(GeoPoint(51.0, 30.0)) in 111_000.0..111_400.0)
        assertEquals(0.0, GeoPoint(50.0, 30.0).distanceTo(GeoPoint(50.0, 30.0)))
    }
}
