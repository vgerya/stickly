package com.stickly.ui.place

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.stickly.core.model.GeoPoint
import com.stickly.core.model.Place

/** Карта, поиск и геолокация — у платформы: MapLibre и Geocoder на Android, MapKit на iOS. */
interface PlaceServices {
    /** Поиск по словам, ближние к [near] впереди. Вызывать с паузой после ввода, не на каждую букву. */
    suspend fun search(query: String, near: GeoPoint?): SearchResult

    /** Адрес точки; null — не нашёлся или нет сети. Точку всё равно можно выбрать. */
    suspend fun describe(point: GeoPoint): Place?

    /** Сам попросит разрешение, если его ещё нет. Вызывать только по нажатию «Где я». */
    suspend fun locate(): LocateResult

    /** Карта; [CameraState.center] всегда под булавкой, которую рисует экран поверх. */
    @Composable
    fun Map(camera: CameraState, modifier: Modifier)

    /** Открыть место в приложении карт (маршрут строится там). false — открыть нечем. */
    fun openInMaps(place: Place): Boolean

    /** Умеет ли устройство будить приложение по приходу в место. */
    val canWatch: Boolean get() = false
    /** Геолокация разрешена всегда, а не только при открытом приложении. */
    fun watchAllowed(): Boolean = false
    /** Попросить её. Перед этим экран обязан объяснить зачем. */
    suspend fun allowWatch(): Boolean = false

    /** Разрешения приложения в настройках системы: после окончательного отказа спросить ещё раз нельзя. */
    fun openPermissions() {}
}

sealed interface SearchResult {
    data class Found(val places: List<Place>) : SearchResult
    /** Нет сети или поиск недоступен. */
    data object Unavailable : SearchResult
}

sealed interface LocateResult {
    data class Here(val point: GeoPoint) : LocateResult
    data object Denied : LocateResult
    data object Unavailable : LocateResult
}

/** Связь экрана и карты. Экран двигает карту через [moveTo], карта сообщает о жестах через [onGesture]. */
@Stable
class CameraState(center: GeoPoint, zoom: Double) {
    var center by mutableStateOf(center)
        private set
    var zoom by mutableStateOf(zoom)
        private set
    /** Пользователь ведёт карту прямо сейчас: булавка приподнята, адрес ещё не ищем. */
    var moving by mutableStateOf(false)
        private set
    /** Карта не загрузилась (нет сети): экран покажет подсказку, поиск и ввод словами работают. */
    var failed by mutableStateOf(false)
    /** Растёт с каждым программным перемещением: карта плавно едет к [center]. */
    var command by mutableStateOf(0)
        private set

    fun moveTo(point: GeoPoint, zoom: Double = this.zoom) {
        center = point
        this.zoom = zoom
        moving = false
        command++
    }

    /** Вызывает только реализация карты. */
    fun onGesture(center: GeoPoint, zoom: Double, moving: Boolean) {
        this.center = center
        this.zoom = zoom
        this.moving = moving
    }
}
