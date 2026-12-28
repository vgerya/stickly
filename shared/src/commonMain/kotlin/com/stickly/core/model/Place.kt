package com.stickly.core.model

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class GeoPoint(val lat: Double, val lon: Double) {
    val isValid: Boolean get() = abs(lat) <= 90.0 && abs(lon) <= 180.0

    /** Расстояние по прямой, метры. */
    fun distanceTo(other: GeoPoint): Double {
        fun rad(x: Double) = x * 0.017453292519943295
        val a = sin(rad(other.lat - lat) / 2).pow(2) + cos(rad(lat)) * cos(rad(other.lat)) * sin(rad(other.lon - lon) / 2).pow(2)
        return 2 * 6_371_000 * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }
}

/**
 * Место напоминания. [point] == null — место названо словами («Офис»), на карте его нет: так тоже можно.
 * На расписание и шторку место не влияет.
 */
data class Place(val name: String, val address: String = "", val point: GeoPoint? = null) {
    companion object {
        const val MAX_LENGTH = 200

        /** null — называть нечего. Без названия берётся адрес, негодные координаты отбрасываются. */
        fun clean(place: Place?): Place? {
            if (place == null) return null
            fun tidy(s: String) = s.trim().replace(Regex("\\s+"), " ").take(MAX_LENGTH)
            val address = tidy(place.address)
            val name = tidy(place.name).ifEmpty { address }
            if (name.isEmpty()) return null
            return Place(name, if (address == name) "" else address, place.point?.takeIf { it.isValid })
        }

        /** Недавние места из уже созданных напоминаний, новые впереди, без повторов. */
        fun recent(reminders: List<Reminder>, limit: Int = 8): List<Place> =
            reminders.sortedByDescending { it.createdAt }.mapNotNull { it.place }
                .distinctBy { it.name.lowercase() to it.address.lowercase() }.take(limit)
    }
}
