package com.stickly.app.place

import androidx.lifecycle.Lifecycle.State
import com.stickly.core.model.GeoPoint
import com.stickly.ui.place.CameraState
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CameraSyncTest {
    private val start = GeoPoint(55.0, 37.0)
    private fun p(i: Int) = GeoPoint(55.0 + i, 37.0)

    @Test fun `программное перемещение экрану не возвращается`() = runTest {
        val camera = CameraState(start, 10.0)
        val sync = CameraSync(camera, this)
        camera.moveTo(p(5), 14.0)
        val n = sync.commandStarted()
        sync.moveStarted(byFinger = false)
        sync.moved(p(1), 11.0); sync.moved(p(3), 12.0)
        sync.idle { p(5) to 13.9999 }
        sync.commandEnded(n)
        testScheduler.advanceUntilIdle()
        assertEquals(p(5) to 14.0, camera.center to camera.zoom)
        assertFalse(camera.moving)
    }

    @Test fun `жест с инерцией — одно движение без дрожания`() = runTest {
        val camera = CameraState(start, 10.0)
        val sync = CameraSync(camera, this)
        sync.moveStarted(byFinger = true); sync.moved(p(1), 10.0)
        assertTrue(camera.moving)
        sync.idle { p(1) to 10.0 }
        advanceTimeBy(50)
        assertTrue(camera.moving)
        sync.moveStarted(byFinger = false); sync.moved(p(2), 10.0) // инерция
        advanceTimeBy(500)
        assertTrue(camera.moving)
        sync.idle { p(3) to 10.0 }
        testScheduler.advanceUntilIdle()
        assertFalse(camera.moving)
        assertEquals(p(3), camera.center)
        assertEquals(0, camera.command)
    }

    @Test fun `ранняя остановка посреди инерции не сбивает точку`() = runTest {
        val camera = CameraState(start, 10.0)
        val sync = CameraSync(camera, this)
        var real = p(1)
        sync.moveStarted(byFinger = true); sync.moved(real, 10.0)
        sync.idle { real to 10.0 } // карта ещё едет, а нового начала движения не будет
        advanceTimeBy(60)
        real = p(2); sync.moved(real, 10.0)
        advanceTimeBy(100)
        assertTrue(camera.moving)
        real = p(3)
        advanceTimeBy(121)
        testScheduler.advanceUntilIdle()
        assertFalse(camera.moving)
        assertEquals(p(3), camera.center)
    }

    @Test fun `карта поехала после объявленной остановки — точка едет за ней`() = runTest {
        val camera = CameraState(start, 10.0)
        val sync = CameraSync(camera, this)
        sync.changed { p(9) to 10.0 } // руки ещё не было
        assertEquals(start, camera.center)
        sync.moveStarted(byFinger = true); sync.moved(p(1), 10.0); sync.idle { p(1) to 10.0 }
        testScheduler.advanceUntilIdle()
        sync.changed { p(1) to 10.0 }
        assertFalse(camera.moving)
        sync.changed { p(2) to 10.0 }
        assertTrue(camera.moving)
        testScheduler.advanceUntilIdle()
        assertFalse(camera.moving)
        assertEquals(p(2), camera.center)

        camera.moveTo(p(5)); val n = sync.commandStarted()
        sync.changed { p(3) to 10.0 }
        sync.commandEnded(n)
        sync.changed { p(4) to 10.0 } // хвост нашей же анимации
        testScheduler.advanceUntilIdle()
        assertEquals(p(5), camera.center)
    }

    @Test fun `палец перехватывает анимацию, а запоздалый ответ о ней ничего не портит`() = runTest {
        val camera = CameraState(start, 10.0)
        val sync = CameraSync(camera, this)
        val first = sync.commandStarted()
        val second = sync.commandStarted()
        sync.commandEnded(first)
        sync.moveStarted(byFinger = false); sync.moved(p(1), 10.0)
        assertEquals(start, camera.center)
        sync.moveStarted(byFinger = true); sync.moved(p(2), 10.0)
        sync.commandEnded(second)
        assertEquals(p(2), camera.center)
        assertTrue(camera.moving)
        sync.idle { p(2) to 10.0 }
        testScheduler.advanceUntilIdle()
        assertFalse(camera.moving)
    }

    @Test fun `кнопка сразу после жеста отменяет его завершение`() = runTest {
        val camera = CameraState(start, 10.0)
        val sync = CameraSync(camera, this)
        sync.moveStarted(byFinger = true); sync.moved(p(1), 10.0); sync.idle { p(1) to 10.0 }
        camera.moveTo(p(7)); sync.commandStarted()
        testScheduler.advanceUntilIdle()
        assertEquals(p(7), camera.center)
    }

    @Test fun `жизненный цикл проходит все шаги и закрывается один раз`() {
        val log = mutableListOf<String>()
        fun lifecycle() = MapLifecycle(object : MapSteps {
            override fun create() { log += "create" }
            override fun start() { log += "start" }
            override fun resume() { log += "resume" }
            override fun pause() { log += "pause" }
            override fun stop() { log += "stop" }
            override fun destroy() { log += "destroy" }
        })
        val full = lifecycle()
        listOf(State.RESUMED, State.CREATED, State.RESUMED, State.DESTROYED, State.DESTROYED, State.RESUMED).forEach(full::moveTo)
        assertEquals("create start resume pause stop start resume pause stop destroy", log.joinToString(" "))
        log.clear()
        lifecycle().apply { moveTo(State.DESTROYED); moveTo(State.RESUMED) }
        assertTrue(log.isEmpty())
    }
}
