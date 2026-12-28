package com.stickly.app

import android.content.Context
import android.graphics.PointF
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.stickly.app.place.AndroidPlaceServices
import com.stickly.app.place.LocationPermission
import com.stickly.core.model.GeoPoint
import com.stickly.ui.place.CameraState
import com.stickly.ui.theme.SticklyTheme
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView

/** Много настоящих свайпов на обычных часах: после каждого булавка опускается ровно в центре карты. */
class MapGestureTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val camera = CameraState(GeoPoint(55.7520, 37.6175), 15.0)

    private fun find(view: View): MapView? = view as? MapView
        ?: (view as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }

    private fun <T> onMain(block: () -> T): T {
        val out = AtomicReference<T>()
        instrumentation.runOnMainSync { out.set(block()) }
        return out.get()
    }

    private fun await(ms: Long, condition: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (onMain(condition)) return true; Thread.sleep(50) }
        return onMain(condition)
    }

    @Test fun pinSettlesAfterEverySwipe() {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            val holder = AtomicReference<ComponentActivity>()
            val ready = AtomicReference<MapLibreMap>()
            scenario.onActivity { activity ->
                holder.set(activity)
                val services = AndroidPlaceServices(context, LocationPermission(context))
                activity.setContent { SticklyTheme(false) { services.Map(camera, Modifier.fillMaxSize()) } }
            }
            val root = holder.get().window.decorView
            assertTrue(await(30_000) { find(root) != null })
            onMain { find(root)!!.getMapAsync(ready::set) }
            assertTrue(await(30_000) { ready.get() != null })
            val map = ready.get()
            val (w, h) = onMain { find(root)!!.let { it.width to it.height } }
            assertTrue(await(90_000) {
                map.style?.isFullyLoaded == true &&
                    map.queryRenderedFeatures(RectF(w * .25f, h * .25f, w * .75f, h * .75f)).size > 10
            })
            // То, что видно в середине экрана: cameraPosition отдаёт запомненное.
            fun center() = map.projection.fromScreenLocation(PointF(w / 2f, h / 2f)).let { GeoPoint(it.latitude, it.longitude) }

            val bad = mutableListOf<String>()
            var ignored = 0
            repeat(ROUNDS) { i ->
                val before = onMain { center() }
                val (a, b) = if (i % 2 == 0) w * 3 / 4 to w / 4 else w / 4 to w * 3 / 4
                val command = "input swipe $a ${h / 2} $b ${h / 2} ${listOf(80, 200, 500)[i % 3]}"
                instrumentation.uiAutomation.executeShellCommand(command).use { out ->
                    android.os.ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes() }
                }
                if (i % 5 == 4) return@repeat // следующий свайп ловит карту на ходу
                Thread.sleep(300)
                val settled = await(6_000) { !camera.moving && camera.center.distanceTo(center()) < 1 }
                if (onMain { center() }.distanceTo(before) < 20) ignored++
                if (!settled) bad += "$i moving=${camera.moving} gap=${onMain { camera.center.distanceTo(center()) }}"
            }
            println("STRESS focus=${onMain { root.hasWindowFocus() }} ignored=$ignored bad=$bad")
            assertEquals(emptyList<String>(), bad)
            assertTrue(ignored < ROUNDS / 4, "Эмулятор пропустил слишком много свайпов: $ignored")
        }
    }

    private companion object { const val ROUNDS = 150 }
}
