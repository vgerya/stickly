package com.stickly.ui.place

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.stickly.core.model.GeoPoint
import com.stickly.core.model.Place
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Ближе этого сдвиг булавки — дрожание, а не новое место. */
private const val SAME_POINT_METERS = 5.0

/** Что выбирают прямо сейчас. Переживает поворот и гибель процесса: [encode] и [decode]. */
@Stable
class PlacePickerState internal constructor(val camera: CameraState) {
    var query by mutableStateOf("")
    /** Открыт список поиска; иначе видна карта с карточкой. */
    var searching by mutableStateOf(true)
    /** Название и адрес точки под булавкой. */
    var name by mutableStateOf("")
        private set
    var address by mutableStateOf("")
        private set
    /** Название правили руками: при сдвиге карты оно остаётся. */
    var renamed by mutableStateOf(false)
        private set
    /** Точка, которой соответствует [address]; null — место на карте ещё не выбирали. */
    var described by mutableStateOf<GeoPoint?>(null)
        private set
    /** Карту двигали или нажали «Где я»: точка под булавкой — уже выбор. */
    private var touched by mutableStateOf(false)
    /** Последнее известное «Где я» — для расстояний. */
    var here by mutableStateOf<GeoPoint?>(null)

    /** На карте есть что выбирать. */
    val hasPoint: Boolean get() = touched || described != null || !isAt(startedAt)
    private var startedAt = camera.center

    /** Адрес для точки под булавкой ещё не искали. */
    val needsAddress: Boolean get() = hasPoint && !camera.moving && !(described?.let(::isAt) ?: false)

    private fun isAt(point: GeoPoint) = camera.center.distanceTo(point) < SAME_POINT_METERS

    fun rename(text: String) {
        name = text.replace('\n', ' ').take(Place.MAX_LENGTH)
        renamed = true
    }

    /** Показать найденное на карте. [place] обязан иметь точку. */
    fun show(place: Place) {
        val point = place.point ?: return
        name = place.name
        address = place.address
        renamed = false
        described = point
        searching = false
        camera.moveTo(point, maxOf(camera.zoom, STREET_ZOOM))
    }

    fun showHere(point: GeoPoint) {
        here = point
        touched = true
        renamed = false
        described = null
        searching = false
        camera.moveTo(point, maxOf(camera.zoom, STREET_ZOOM))
    }

    /** Ответ для точки [point]; null — адреса нет, остаётся просто точка. Опоздавший ответ отбрасывается. */
    fun describe(point: GeoPoint, place: Place?) {
        if (!isAt(point)) return
        described = point
        address = place?.address.orEmpty().ifEmpty { if (place == null) coordinates(point) else "" }
        if (!renamed) name = place?.name.orEmpty()
    }

    /** Выбранное место; [unnamed] — название точки, у которой нет ни имени, ни адреса. */
    fun result(unnamed: String): Place? {
        if (!hasPoint) return null
        val point = camera.center
        val known = described?.let(::isAt) ?: false
        return Place.clean(Place(name.ifBlank { if (known) "" else unnamed }.ifBlank { unnamed }, if (known) address else coordinates(point), point))
    }

    fun zoomBy(delta: Double) = camera.moveTo(camera.center, (camera.zoom + delta).coerceIn(1.0, 19.0))

    internal fun encode(): List<String> = listOf(
        query, searching.toString(), name, address, renamed.toString(), point(described), touched.toString(), point(here),
        point(camera.center), camera.zoom.toString(), point(startedAt),
    )

    companion object {
        fun create(initial: Place?, recent: List<Place>, zoneId: String): PlacePickerState {
            val start = startPoint(initial, recent, zoneId)
            return PlacePickerState(CameraState(start.point, start.zoom)).apply {
                val point = initial?.point
                if (point != null) {
                    described = point
                    name = initial.name
                    address = initial.address
                    renamed = true // своё название не должно пропасть, если булавку поправят
                    searching = false
                } else query = initial?.name.orEmpty()
            }
        }

        internal fun decode(parts: List<String>): PlacePickerState? = try {
            PlacePickerState(CameraState(point(parts[8])!!, parts[9].toDouble())).apply {
                query = parts[0]; searching = parts[1].toBoolean(); name = parts[2]; address = parts[3]; renamed = parts[4].toBoolean()
                described = point(parts[5]); touched = parts[6].toBoolean(); here = point(parts[7])
                startedAt = point(parts[10])!!
            }
        } catch (_: Exception) { null }

        private fun point(p: GeoPoint?) = if (p == null) "" else "${p.lat} ${p.lon}"
        private fun point(s: String) = s.split(' ').takeIf { it.size == 2 }?.let { GeoPoint(it[0].toDouble(), it[1].toDouble()) }
    }
}

/** «55.75580, 37.61730» */
internal fun coordinates(point: GeoPoint): String {
    fun format(x: Double): String {
        val scaled = abs((x * 100_000).roundToLong())
        return (if (x < 0 && scaled > 0) "-" else "") + scaled / 100_000 + "." + (scaled % 100_000).toString().padStart(5, '0')
    }
    return format(point.lat) + ", " + format(point.lon)
}

/** Расстояние: число и единица. До километра — метры десятками, до десяти — с десятыми. */
internal data class Distance(val value: String, val kilometers: Boolean)

internal fun distance(meters: Double): Distance = when {
    meters < 995 -> Distance(((meters / 10).roundToInt() * 10).toString(), false)
    meters < 9_950 -> (meters / 100).roundToInt().let { Distance(if (it % 10 == 0) "${it / 10}" else "${it / 10},${it % 10}", true) }
    else -> Distance((meters / 1000).roundToInt().toString(), true)
}
