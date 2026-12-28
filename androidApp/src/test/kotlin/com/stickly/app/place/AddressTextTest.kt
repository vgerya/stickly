package com.stickly.app.place

import com.stickly.core.model.GeoPoint
import com.stickly.core.model.Place
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import org.junit.Test

class AddressTextTest {
    private val at = GeoPoint(55.75, 37.61)
    private fun raw(
        feature: String? = null, street: String? = null, house: String? = null, district: String? = null,
        city: String? = null, region: String? = null, country: String? = "Россия", code: String? = "RU",
    ) = RawAddress(feature, street, house, district, city, region, country, code, at)

    private fun text(raw: RawAddress, home: String? = "RU") = AddressText.place(raw, home)?.let { it.name to it.address }

    @Test fun `дом, где название — просто номер`() = assertEquals(
        "Тверская улица, 7" to "Москва",
        text(raw("7", "Тверская улица", "7", "Тверской район", "Москва", "Москва")),
    )

    @Test fun `адрес, повторённый в названии другими словами`() = assertEquals(
        "Main Street, 5" to "Springfield, США",
        text(raw("5 Main Street", "Main Street", "5", city = "Springfield", country = "США", code = "US")),
    )

    @Test fun `организация остаётся названием`() = assertEquals(
        "Третьяковская галерея" to "Лаврушинский переулок, 10, Москва",
        text(raw("Третьяковская галерея", "Лаврушинский переулок", "10", city = "Москва")),
    )

    @Test fun `город и страна без повторов, за границей страна видна`() {
        assertEquals("Казань" to "Татарстан", text(raw("Казань", city = "Казань", region = "Татарстан")))
        assertEquals("Париж" to "Франция", text(raw("Париж", city = "париж", region = "Париж", country = "Франция", code = "FR")))
    }

    @Test fun `безымянные дороги и plus-коды не показываются`() {
        assertEquals("Клин" to "", text(raw("Unnamed Road", "Unnamed Road", city = "Клин")))
        assertEquals("Клин" to "", text(raw("8RJ7+2V Клин", city = "Клин")))
        assertEquals("Клин" to "", text(raw("Безымянная улица", city = "Клин")))
        assertEquals("Россия" to "", text(raw("9G8F+6W")))
        assertNull(text(raw("9G8F+6W", country = null)))
    }

    @Test fun `двойники из двух запросов сливаются`() {
        val a = Place("Офис", "Москва", at)
        val moved = a.copy(address = "Россия, Москва", point = GeoPoint(at.lat + 0.0001, at.lon))
        val other = a.copy(address = "Казань", point = GeoPoint(55.79, 49.1))
        assertEquals(listOf(a, other), AddressText.distinct(listOf(a, moved, a.copy(), other)))
    }

    @Test fun `ближние впереди, одного удачного ответа достаточно`() {
        val far = Place("Дальнее", point = GeoPoint(56.0, 37.61))
        val near = Place("Ближнее", point = GeoPoint(55.76, 37.61))
        val world = Place("Париж", point = GeoPoint(48.85, 2.35))
        val fail = Result.failure<List<Place>>(IOException())
        assertEquals(
            listOf(near, far, world),
            SystemGeocoding.merge(at, Result.success(listOf(far, near)), Result.success(listOf(world, near))),
        )
        assertEquals(listOf(near), SystemGeocoding.merge(at, Result.success(listOf(near)), fail))
        assertEquals(listOf(world), SystemGeocoding.merge(at, fail, Result.success(listOf(world))))
        assertFailsWith<IOException> { SystemGeocoding.merge(at, fail, fail) }
        assertFailsWith<IOException> { SystemGeocoding.merge(null, null, fail) }
    }

    @Test fun `рамка поиска не выходит за край карты`() {
        for (p in listOf(GeoPoint(89.9, 179.9), GeoPoint(-90.0, -180.0), at)) {
            val b = Box.around(p, 60.0)
            assertEquals(true, b.south >= -90 && b.north <= 90 && b.west >= -180 && b.east <= 180 && b.south < b.north && b.west < b.east)
        }
    }

    @Test fun `долгота возвращается в пределы`() {
        assertEquals(-170.0, wrapLongitude(190.0), 1e-9)
        assertEquals(170.0, wrapLongitude(-190.0), 1e-9)
        assertEquals(180.0, wrapLongitude(180.0))
        assertEquals(10.0, wrapLongitude(730.0), 1e-9)
    }
}
