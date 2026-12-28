package com.stickly.app.place

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import androidx.annotation.RequiresApi
import com.stickly.core.model.GeoPoint
import com.stickly.core.model.Place
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.cos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine

/** Поиск мест. Любой сбой сети — [IOException]. */
interface Geocoding {
    suspend fun search(query: String, near: GeoPoint?): List<Place>
    suspend fun describe(point: GeoPoint): Place?
}

data class Box(val south: Double, val west: Double, val north: Double, val east: Double) {
    companion object {
        /** Квадрат примерно ±[km] вокруг точки; у полюсов и линии перемены дат обрезается, а не заворачивается. */
        fun around(point: GeoPoint, km: Double): Box {
            val lat = km / 111.0
            val lon = lat / cos(Math.toRadians(point.lat)).coerceAtLeast(0.05)
            return Box(
                (point.lat - lat).coerceAtLeast(-90.0), (point.lon - lon).coerceAtLeast(-180.0),
                (point.lat + lat).coerceAtMost(90.0), (point.lon + lon).coerceAtMost(180.0),
            )
        }
    }
}

/** Системный поиск адресов. */
class SystemGeocoding(context: Context, private val locale: () -> Locale = Locale::getDefault) : Geocoding {
    private val context = context.applicationContext

    // Старый Geocoder блокирует поток и не прерывается: отменённый запрос доработает здесь, никого не задерживая.
    private val blocking = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Рядом и везде — двумя запросами: рамка у Geocoder строгая, и «Казань» из Москвы в неё не попала бы. */
    override suspend fun search(query: String, near: GeoPoint?): List<Place> = coroutineScope {
        val local = near?.let { async { runCatching { find(query, Box.around(it, NEAR_KM)) } } }
        val everywhere = async { runCatching { find(query, null) } }
        merge(near, local?.await(), everywhere.await())
    }

    override suspend fun describe(point: GeoPoint): Place? {
        val geocoder = Geocoder(context, locale())
        val found = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listen { geocoder.getFromLocation(point.lat, point.lon, DESCRIBE, it) }
        } else {
            @Suppress("DEPRECATION")
            blocking.async { geocoder.getFromLocation(point.lat, point.lon, DESCRIBE).orEmpty() }.await()
        }
        // Первый ответ точнее, но бывает пустым («Unnamed Road»). Точка остаётся той, что под булавкой.
        return found.firstNotNullOfOrNull { AddressText.place(it.raw(), locale().country) }?.copy(point = point)
    }

    private suspend fun find(query: String, box: Box?): List<Place> {
        val geocoder = Geocoder(context, locale())
        val found = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listen {
                if (box == null) geocoder.getFromLocationName(query, LIMIT, it)
                else geocoder.getFromLocationName(query, LIMIT, box.south, box.west, box.north, box.east, it)
            }
        } else {
            blocking.async {
                @Suppress("DEPRECATION")
                if (box == null) geocoder.getFromLocationName(query, LIMIT)
                else geocoder.getFromLocationName(query, LIMIT, box.south, box.west, box.north, box.east)
            }.await().orEmpty()
        }
        return found.filter { it.hasLatitude() && it.hasLongitude() }
            .mapNotNull { AddressText.place(it.raw(), locale().country) }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun listen(start: (Geocoder.GeocodeListener) -> Unit): List<Address> =
        suspendCancellableCoroutine { continuation ->
            start(object : Geocoder.GeocodeListener {
                override fun onGeocode(addresses: MutableList<Address>) = continuation.resume(addresses)
                override fun onError(message: String?) = continuation.resumeWithException(IOException("Geocoder недоступен"))
            })
        }

    private fun Address.raw() = RawAddress(
        feature = featureName, street = thoroughfare, house = subThoroughfare, district = subLocality,
        city = locality ?: subAdminArea, region = adminArea, country = countryName, countryCode = countryCode,
        point = GeoPoint(latitude, longitude),
    )

    companion object {
        fun isPresent(): Boolean = Geocoder.isPresent()

        private const val LIMIT = 10
        private const val DESCRIBE = 3
        private const val CLOSE = 5
        private const val NEAR_KM = 60.0

        /**
         * Ближние по расстоянию, но не больше [CLOSE]: общий поиск упорядочен по уместности, и его первые ответы
         * обязаны остаться на виду. Хватает одного удачного ответа из двух.
         */
        internal fun merge(near: GeoPoint?, local: Result<List<Place>>?, everywhere: Result<List<Place>>): List<Place> {
            if (everywhere.isFailure && local?.isSuccess != true) everywhere.getOrThrow()
            val close = local?.getOrNull().orEmpty().sortedBy { near!!.distanceTo(it.point!!) }
            return AddressText.distinct(close.take(CLOSE) + everywhere.getOrNull().orEmpty() + close.drop(CLOSE)).take(LIMIT)
        }
    }
}
