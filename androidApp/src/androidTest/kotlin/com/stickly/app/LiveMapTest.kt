package com.stickly.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.util.Log
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.stickly.app.place.AndroidPlaceServices
import com.stickly.app.place.LocationPermission
import com.stickly.app.place.PhotonGeocoding
import com.stickly.core.model.GeoPoint
import com.stickly.ui.place.CameraState
import com.stickly.ui.theme.SticklyTheme
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView

/** Настоящая карта из сети. Запускает workflow maps.yml; снимки складываются в файлы приложения. */
class LiveMapTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val services = AndroidPlaceServices(context, LocationPermission(context))
    private val moscow = GeoPoint(55.7520, 37.6175)
    private val camera = CameraState(moscow, 15.0)
    private var visible by mutableStateOf(true)
    private var dark by mutableStateOf(false)

    @Before fun russian() = Locale.setDefault(Locale("ru", "RU"))

    private fun open() = rule.setContent {
        SticklyTheme(dark) {
            Box(Modifier.fillMaxSize()) { if (visible) services.Map(camera, Modifier.fillMaxSize().testTag("map")) }
        }
    }

    private fun find(view: View): MapView? = view as? MapView
        ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }

    private fun mapView(): MapView? = find(rule.activity.window.decorView)

    private fun map(): MapLibreMap {
        val ready = AtomicReference<MapLibreMap>()
        rule.runOnUiThread { assertNotNull(mapView()).getMapAsync(ready::set) }
        rule.waitUntil(30_000) { ready.get() != null }
        return ready.get()
    }

    /** Стиль загружен, и в середине экрана нарисованы настоящие дома и улицы. */
    private fun waitDrawn(map: MapLibreMap) = rule.waitUntil(90_000) {
        rule.runOnUiThread {
            val view = mapView() ?: return@runOnUiThread false
            val w = view.width; val h = view.height
            map.style?.isFullyLoaded == true && w > 0 &&
                map.queryRenderedFeatures(RectF(w * .25f, h * .25f, w * .75f, h * .75f)).size > 10
        }
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(3_000) // подписи проявляются плавно
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        val dir = File(context.getExternalFilesDir(null), "maps").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Настоящий свайп от системы: события performTouchInput идут по виртуальным часам Compose, и карта видит их рывком. */
    private fun swipe() {
        val (w, h) = rule.runOnUiThread { rule.activity.window.decorView.let { it.width to it.height } }
        val command = "input swipe ${w * 3 / 4} ${h / 2} ${w / 4} ${h / 2} 500"
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).use { out ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes() } // дождаться конца
        }
    }

    private fun near(a: GeoPoint, b: GeoPoint, meters: Double) =
        assertTrue(a.distanceTo(b) < meters, "расхождение ${a.distanceTo(b)} м")

    private fun MapLibreMap.centerNow(): GeoPoint = rule.runOnUiThread { cameraPosition.target!!.let { GeoPoint(it.latitude, it.longitude) } }

    @Test fun drawsMovesAndReopens() {
        open()
        val map = map()
        waitDrawn(map)
        assertFalse(camera.failed)
        near(moscow, map.centerNow(), 5.0)
        shot("light")

        swipe()
        rule.waitUntil(20_000) { camera.center.distanceTo(moscow) > 50 && !camera.moving }
        near(camera.center, map.centerNow(), 5.0)
        assertEquals(0, camera.command)

        val kazan = GeoPoint(55.7963, 49.1064)
        rule.runOnUiThread { camera.moveTo(kazan, 14.0) }
        rule.waitUntil(20_000) { map.centerNow().distanceTo(kazan) < 5 }
        assertEquals(kazan, camera.center)
        assertTrue(abs(camera.zoom - 14.0) < 0.001)
        assertFalse(camera.moving)
        waitDrawn(map)

        rule.runOnUiThread { dark = true }
        Thread.sleep(1_000)
        waitDrawn(map)
        shot("dark")

        // «Повторить» и повторное открытие экрана создают карту заново.
        repeat(2) {
            rule.runOnUiThread { visible = false }
            rule.waitUntil(5_000) { rule.runOnUiThread { mapView() == null } }
            rule.runOnUiThread { visible = true }
            rule.waitUntil(5_000) { rule.runOnUiThread { mapView() != null } }
        }
        val again = map()
        waitDrawn(again)
        near(kazan, again.centerNow(), 5.0)
    }

    @Test fun stress() {
        open()
        val map = map()
        waitDrawn(map)
        val (w, h) = rule.runOnUiThread { rule.activity.window.decorView.let { it.width to it.height } }
        var lost = 0; var stuck = 0; var apart = 0
        for (i in 0 until 60) {
            val before = map.centerNow()
            val ms = listOf(80, 200, 500)[i % 3]
            val (a, b) = if (i % 2 == 0) w * 3 / 4 to w / 4 else w / 4 to w * 3 / 4
            if (i == 20 || i == 40) shot("s$i")
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("input swipe $a ${h / 2} $b ${h / 2} $ms").use { out ->
                android.os.ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes() }
            }
            Thread.sleep(if (i % 5 == 4) 50L else 2_500L)
            if (i % 5 == 4) continue
            rule.waitForIdle()
            val real = map.centerNow()
            val moved = real.distanceTo(before) > 50
            val gap = camera.center.distanceTo(real)
            if (!moved) lost++
            if (camera.moving) stuck++
            if (gap > 5) apart++
            println("STRESS $i ms=$ms moved=$moved moving=${camera.moving} gap=$gap command=${camera.command}")
        }
        println("STRESS total lost=$lost stuck=$stuck apart=$apart")
        assertEquals("0/0/0", "$lost/$stuck/$apart")
    }

    @Test fun survivesLeavingTheApp() {
        open()
        waitDrawn(map())
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        waitDrawn(map())
        rule.activityRule.scenario.recreate()
    }

    /** Формат ответа настоящего Photon. Его недоступность — не наша ошибка: тогда проверка пропускается. */
    @Test fun photonAnswerIsUnderstood() = runBlocking {
        val photon = PhotonGeocoding("Stickly/ci (+https://github.com/vgerya/stickly)")
        val found = try {
            photon.search("Третьяковская галерея", moscow)
        } catch (e: IOException) {
            Log.w("LiveMapTest", "Photon не ответил")
            Assume.assumeNoException(e)
            return@runBlocking
        }
        assertTrue(found.isNotEmpty())
        assertTrue(found.all { it.name.isNotBlank() && it.point?.isValid == true })
    }
}
