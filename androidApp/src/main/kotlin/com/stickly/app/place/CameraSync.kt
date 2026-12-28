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

    /**
     * Карта сообщает об остановке и раньше времени: между пальцем и инерцией, а порой и посреди инерции, уже без нового
     * начала движения. Поэтому жест закончен, только когда [position] за [SETTLE] не изменилась: иначе сохранилась бы
     * не та точка, что под булавкой.
     */
    fun idle(position: () -> Pair<GeoPoint, Double>) {
        if (!gesture) return
        settling?.cancel()
        settling = scope.launch {
            var last = position()
            while (true) {
                delay(SETTLE)
                val now = position()
                if (now == last) break
                last = now
                camera.onGesture(now.first, now.second, moving = true)
            }
            gesture = false
            camera.onGesture(last.first, last.second, moving = false)
        }
    }

    companion object { val SETTLE = 120.milliseconds }
}
