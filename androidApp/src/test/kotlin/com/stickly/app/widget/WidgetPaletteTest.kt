package com.stickly.app.widget

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createComposeRule
import com.stickly.app.R
import com.stickly.core.model.ReminderColor
import com.stickly.ui.theme.SticklyTheme
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Лаунчеру нужны ресурсы, а палитра живёт в Compose: копии обязаны совпадать. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetPaletteTest {
    @get:Rule val compose = createComposeRule()

    @Test fun light() = check(dark = false)

    @Test @Config(qualifiers = "night") fun dark() = check(dark = true)

    private fun check(dark: Boolean) {
        val expected = LinkedHashMap<Int, Color>()
        compose.setContent {
            SticklyTheme(dark) {
                val c = SticklyTheme.colors
                val m = MaterialTheme.colorScheme
                expected[R.color.widget_background] = m.background
                expected[R.color.widget_island] = c.island
                expected[R.color.widget_text] = m.onBackground
                expected[R.color.widget_text_muted] = m.onSurfaceVariant
                expected[R.color.widget_primary] = m.primaryContainer
                expected[R.color.widget_on_primary] = m.onPrimaryContainer
                expected[R.color.widget_pin] = c.pin
                expected[R.color.widget_badge] = c.badge
                expected[R.color.widget_on_badge] = c.onBadge
                for (color in ReminderColor.entries) {
                    val note = noteOf(color)
                    val label = c.label(color)
                    expected[note.paper] = label.container
                    expected[note.ink] = label.onContainer
                    expected[note.accent] = label.accent
                }
            }
        }
        compose.waitForIdle()
        val app = RuntimeEnvironment.getApplication()
        assertEquals(9 + 3 * ReminderColor.entries.size, expected.size)
        for ((id, color) in expected) assertEquals(color.toArgb(), app.getColor(id), app.resources.getResourceEntryName(id))
    }
}
