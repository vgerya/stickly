package com.stickly.app.place

import com.stickly.core.model.GeoPoint
import com.stickly.core.model.Place
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONException
import org.json.JSONObject

/**
 * Публичный Photon (OpenStreetMap) — только для устройств без системного поиска адресов.
 * Его условия: редкие запросы и понятный User-Agent, поэтому не чаще одного в секунду.
 */
class PhotonGeocoding(
    private val userAgent: String,
    private val locale: () -> Locale = Locale::getDefault,
    private val nanoTime: () -> Long = System::nanoTime,
    private val fetch: suspend (url: String, userAgent: String) -> String = ::httpGet,
) : Geocoding {
    private val turn = Mutex()
    private var lastStart: Long? = null

    override suspend fun search(query: String, near: GeoPoint?): List<Place> {
        val bias = near?.let { "&lat=${coordinate(it.lat)}&lon=${coordinate(it.lon)}" }.orEmpty()
        return request("api/?q=${URLEncoder.encode(query, "UTF-8")}&limit=$LIMIT$bias${language()}")
    }

    override suspend fun describe(point: GeoPoint): Place? =
        request("reverse?lat=${coordinate(point.lat)}&lon=${coordinate(point.lon)}${language()}")
            .firstOrNull()?.copy(point = point)

    private suspend fun request(path: String): List<Place> {
        turn.withLock {
            // Отменённый во время ожидания запрос в сеть не уйдёт.
            lastStart?.let { delay(((it + INTERVAL_NANOS - nanoTime()) / 1_000_000 + 1).coerceAtLeast(0)) }
            lastStart = nanoTime()
        }
        return AddressText.distinct(parse(fetch(BASE + path, userAgent), locale().country))
    }

    /** Другие языки Photon отвергает ошибкой; без параметра названия приходят на местном. */
    private fun language() = locale().language.takeIf { it in LANGUAGES }?.let { "&lang=$it" }.orEmpty()

    private fun coordinate(value: Double) = String.format(Locale.ROOT, "%.5f", value)

    companion object {
        private const val BASE = "https://photon.komoot.io/"
        private const val LIMIT = 10
        private const val INTERVAL_NANOS = 1_000_000_000L
        private val LANGUAGES = setOf("en", "de", "fr")

        /** Негодные записи пропускает; негодный ответ целиком — [IOException], как и сбой сети. */
        internal fun parse(json: String, homeCountry: String?): List<Place> {
            val features = try {
                JSONObject(json).getJSONArray("features")
            } catch (e: JSONException) {
                throw IOException("Непонятный ответ поиска", e)
            }
            return (0 until features.length()).mapNotNull { i ->
                try {
                    val feature = features.getJSONObject(i)
                    val at = feature.getJSONObject("geometry").getJSONArray("coordinates")
                    val p = feature.getJSONObject("properties")
                    fun text(key: String) = p.optString(key).takeIf { !p.isNull(key) && it.isNotBlank() }
                    val point = GeoPoint(lat = at.getDouble(1), lon = at.getDouble(0)).takeIf { it.isValid }
                        ?: return@mapNotNull null
                    // У самой улицы и города название лежит в name, а не в своём поле.
                    AddressText.place(
                        RawAddress(
                            text("name"), text("street"), text("housenumber"), text("district"), text("city") ?: text("county"),
                            text("state"), text("country"), text("countrycode"), point,
                        ),
                        homeCountry,
                    )
                } catch (_: JSONException) {
                    null
                }
            }
        }
    }
}

private const val CONNECT_MS = 5_000
private const val READ_MS = 7_000
private const val MAX_BYTES = 512 * 1024

private suspend fun httpGet(url: String, userAgent: String): String = coroutineScope {
    val connection = URL(url).openConnection() as HttpURLConnection
    // Чтение из сокета само не прерывается: при отмене закрываем соединение.
    val watcher = launch(Dispatchers.IO) { try { awaitCancellation() } finally { connection.disconnect() } }
    try {
        async(Dispatchers.IO) {
            connection.connectTimeout = CONNECT_MS
            connection.readTimeout = READ_MS
            connection.setRequestProperty("User-Agent", userAgent)
            connection.setRequestProperty("Accept", "application/json")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode}")
            connection.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > MAX_BYTES) throw IOException("Слишком большой ответ")
                }
                out.toString("UTF-8")
            }
        }.await()
    } catch (e: CancellationException) {
        throw e
    } catch (e: RuntimeException) { // HttpURLConnection бросает и такое при разрыве на середине
        throw IOException(e)
    } finally {
        watcher.cancel()
    }
}
