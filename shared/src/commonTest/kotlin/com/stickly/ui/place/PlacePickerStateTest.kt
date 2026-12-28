package com.stickly.ui.place

import com.stickly.core.model.GeoPoint
import com.stickly.core.model.Place
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlacePickerStateTest {
    private val clinic = Place("Клиника", "Садовая, 5", GeoPoint(55.76, 37.62))
    private fun new(initial: Place? = null) = PlacePickerState.create(initial, emptyList(), "Europe/Moscow")

    @Test fun startGoesFromChosenToWorld() {
        val recent = listOf(Place("Словами"), Place("Дача", point = GeoPoint(56.0, 38.0)))
        assertEquals(clinic.point, startPoint(clinic, recent, "Europe/Moscow").point)
        assertEquals(GeoPoint(56.0, 38.0), startPoint(Place("Офис"), recent, "Europe/Moscow").point)
        assertEquals(GeoPoint(55.7558, 37.6173), startPoint(null, listOf(Place("Словами")), "Europe/Moscow").point)
        assertTrue(startPoint(null, emptyList(), "Europe/Nowhere").zoom < 5)
        assertTrue(startPoint(null, emptyList(), "UTC").zoom < 2)
        assertTrue(startPoint(null, emptyList(), "+03:00").point.isValid)
    }

    @Test fun nothingToChooseUntilMapIsMoved() {
        val s = new()
        assertFalse(s.hasPoint)
        assertNull(s.result("Точка"))
        s.camera.onGesture(GeoPoint(55.70, 37.60), 12.0, moving = true)
        assertFalse(s.needsAddress)
        s.camera.onGesture(GeoPoint(55.70, 37.60), 12.0, moving = false)
        assertTrue(s.needsAddress)
        assertEquals(Place("Точка", "55.70000, 37.60000", GeoPoint(55.70, 37.60)), s.result("Точка"))
        s.describe(GeoPoint(55.70, 37.60), Place("Парк", "Ленинский, 1"))
        assertFalse(s.needsAddress)
        assertEquals(Place("Парк", "Ленинский, 1", GeoPoint(55.70, 37.60)), s.result("Точка"))
    }

    @Test fun ownNameSurvivesPinCorrection() {
        val s = new()
        s.show(clinic)
        assertFalse(s.needsAddress)
        s.rename("Доктор")
        s.camera.onGesture(GeoPoint(55.77, 37.62), 16.0, moving = false)
        s.describe(GeoPoint(55.77, 37.62), Place("Садовая, 9", ""))
        assertEquals("Доктор", s.result("Точка")?.name)
        s.show(clinic) // новый выбор из поиска — название его
        assertEquals("Клиника", s.name)
    }

    @Test fun lateAnswerIsIgnored() {
        val s = new()
        s.show(clinic)
        s.describe(GeoPoint(50.0, 30.0), Place("Чужой"))
        assertEquals(clinic, s.result("Точка"))
    }

    @Test fun pointWithoutAddressIsStillChosen() {
        val s = new()
        s.camera.onGesture(GeoPoint(-0.5, 10.123456), 15.0, moving = false)
        s.describe(GeoPoint(-0.5, 10.123456), null)
        assertEquals(Place("Точка", "-0.50000, 10.12346", GeoPoint(-0.5, 10.123456)), s.result("Точка"))
    }

    /** Приблизительная геолокация ошибается на километры: сама по себе она ещё не место. */
    @Test fun hereIsNotAChoiceUntilPinIsMoved() {
        val s = new(clinic)
        s.showHere(GeoPoint(55.70, 37.50))
        assertTrue(s.approximate)
        assertFalse(s.needsAddress)
        assertNull(s.result("Точка"))
        assertEquals(AREA_ZOOM, s.camera.zoom)
        s.camera.onGesture(GeoPoint(55.701, 37.501), 15.0, moving = false)
        assertFalse(s.approximate)
        assertTrue(s.needsAddress)
        assertEquals("Точка", s.result("Точка")?.name)
    }

    @Test fun searchIsNotPulledToTimeZoneCity() {
        val s = new()
        assertNull(s.near)
        s.camera.onGesture(GeoPoint(59.93, 30.33), 12.0, moving = false)
        assertEquals(GeoPoint(59.93, 30.33), s.near)
        val known = PlacePickerState.create(null, listOf(clinic), "Europe/Moscow")
        assertEquals(clinic.point, known.near)
        assertEquals(clinic.point, PlacePickerState.decode(known.encode())!!.near)
    }

    @Test fun backReturnsToListOnlyWhenCameFromIt() {
        val s = new()
        assertFalse(s.back())
        s.show(clinic)
        assertTrue(s.back())
        assertTrue(s.searching)
        assertFalse(s.back())
        assertFalse(new(clinic).back())
    }

    @Test fun survivesEncoding() {
        val s = new(clinic)
        s.query = "кл, |"; s.rename("Доктор"); s.here = GeoPoint(1.0, 2.0)
        val copy = PlacePickerState.decode(s.encode())!!
        assertEquals(s.encode(), copy.encode())
        assertEquals(s.result("Точка"), copy.result("Точка"))
        assertNull(PlacePickerState.decode(listOf("мусор")))
        assertFalse(PlacePickerState.decode(new().encode())!!.hasPoint)
    }

    @Test fun wordsOnlyPlaceIsReadyToSearch() {
        val s = new(Place("Офис"))
        assertTrue(s.searching)
        assertEquals("Офис", s.query)
    }

    @Test fun distances() {
        assertEquals(Distance("350", false), distance(352.0))
        assertEquals(Distance("1", true), distance(999.0))
        assertEquals(Distance("2,4", true), distance(2_430.0))
        assertEquals(Distance("12", true), distance(12_100.0))
    }
}
