package com.stickly.app.place

import android.net.Uri
import com.stickly.core.model.GeoPoint
import com.stickly.core.model.Place
import java.util.Locale

/** Ссылки на место для приложений карт, от лучшей к запасной. */
object GeoLinks {
    fun of(place: Place): List<Uri> {
        val point = place.point
        val text = listOf(place.name, place.address).filter { it.isNotBlank() }.joinToString(", ")
        // Скобки в geo-ссылке отделяют подпись, поэтому внутри неё им не место.
        val label = Uri.encode(place.name.replace(Regex("[()]"), " ").replace(Regex("\\s+"), " ").trim())
        return if (point != null) {
            val at = coordinates(point)
            listOf(Uri.parse("geo:$at?q=$at($label)"), web(at))
        } else {
            listOf(Uri.parse("geo:0,0?q=${Uri.encode(text)}"), web(text))
        }
    }

    private fun web(query: String): Uri = Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(query)}")

    /** Точка в дробях при любом языке устройства. */
    private fun coordinates(point: GeoPoint) = String.format(Locale.ROOT, "%.6f,%.6f", point.lat, point.lon)
}
