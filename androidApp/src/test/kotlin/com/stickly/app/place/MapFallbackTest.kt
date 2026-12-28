package com.stickly.app.place

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import com.stickly.core.model.GeoPoint
import com.stickly.ui.place.CameraState
import com.stickly.ui.theme.SticklyTheme
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** В Robolectric нет ни OpenGL ES 3, ни библиотеки карты — как на неподходящем устройстве. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MapFallbackTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `без карты экран не падает, а узнаёт об этом`() {
        val app = RuntimeEnvironment.getApplication()
        val camera = CameraState(GeoPoint(55.0, 37.0), 10.0)
        compose.setContent { SticklyTheme { AndroidPlaceServices(app, LocationPermission(app)).Map(camera, Modifier) } }
        compose.waitForIdle()
        assertTrue(camera.failed)
    }
}
