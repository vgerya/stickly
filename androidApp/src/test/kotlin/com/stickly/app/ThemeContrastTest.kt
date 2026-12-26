package com.stickly.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.createComposeRule
import com.stickly.core.model.ReminderColor
import com.stickly.ui.theme.SticklyTheme
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** WCAG AA: текст ≥4.5, значимая графика ≥3. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ThemeContrastTest {
    @get:Rule val rule = createComposeRule()

    @Test fun light() = check(false)
    @Test fun dark() = check(true)

    private fun check(dark: Boolean) {
        val bad = mutableListOf<String>()
        fun need(name: String, fg: Color, bg: Color, min: Double) {
            val (hi, lo) = listOf(fg.luminance() + 0.05, bg.luminance() + 0.05).sortedDescending()
            if (hi / lo < min) bad += "$name ${hi / lo} < $min"
        }
        rule.setContent {
            SticklyTheme(dark) {
                val s = MaterialTheme.colorScheme
                val c = SticklyTheme.colors
                for ((n, bg) in listOf("bg" to s.background, "island" to c.island, "inset" to c.inset)) {
                    need("onSurface/$n", s.onSurface, bg, 4.5)
                    need("onSurfaceVariant/$n", s.onSurfaceVariant, bg, 4.5)
                    need("primary/$n", s.primary, bg, 4.5)
                    need("error/$n", s.error, bg, 4.5)
                }
                need("onPrimary", s.onPrimary, s.primary, 4.5)
                need("onPrimaryContainer", s.onPrimaryContainer, s.primaryContainer, 4.5)
                need("onErrorContainer", s.onErrorContainer, s.errorContainer, 4.5)
                need("snackbar", s.inverseOnSurface, s.inverseSurface, 4.5)
                need("snackbar action", s.inversePrimary, s.inverseSurface, 4.5)
                need("badge", c.onBadge, c.badge, 4.5)
                ReminderColor.entries.forEach {
                    val l = c.label(it)
                    need("$it text", l.onContainer, l.container, 4.5)
                    need("$it tonal button", l.onContainer, l.onContainer.copy(alpha = 0.10f).compositeOver(l.container), 4.5)
                    need("$it accent", l.accent, c.island, 3.0)
                    need("$it onAccent", l.onAccent, l.accent, 3.0)
                }
            }
        }
        rule.waitForIdle()
        assertTrue(bad.isEmpty(), bad.joinToString("\n"))
    }
}
