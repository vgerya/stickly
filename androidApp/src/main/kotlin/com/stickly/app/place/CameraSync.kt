package com.stickly.app.place

import com.stickly.core.model.GeoPoint
import com.stickly.ui.place.CameraState
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Отличает жест от нашего же перемещения и сообщает экрану только о жестах. По причине движения судить нельзя:
 * инерция после броска и программная анимация приходят от MapLibre с одинаковой. Всё на главном потоке.
 */
class CameraSync(private val camera: CameraState, private val scope: CoroutineScope) {
    private var commands = 0
    private var programmatic = false
    private var gesture = false
    private var settling: Job? = null

    /** Начали перемещение сами. Возвращает номер для [commandEnded]: ответ о прежней анимации приходит с опозданием. */
    fun commandStarted(): Int {
        settling?.cancel()
        programmatic = true
        gesture = false
        return ++commands
    }

    fun commandEnded(number: Int) {
        if (number == commands) programmatic = false
    }

    fun moveStarted(byFinger: Boolean) {
        if (byFinger) programmatic = false
        if (programmatic) return
        settling?.cancel()
        gesture = true
    }

    fun moved(center: GeoPoint, zoom: Double) {
        if (gesture) camera.onGesture(center, zoom, moving = true)
    }

    /** Между пальцем и инерцией карта на миг замирает: ждём, чтобы булавка не дёргалась. */
    fun idle(center: GeoPoint, zoom: Double) {
        if (!gesture) return
        settling?.cancel()
        settling = scope.launch {
            delay(SETTLE)
            gesture = false
            camera.onGesture(center, zoom, moving = false)
        }
    }

    companion object { val SETTLE = 120.milliseconds }
}
