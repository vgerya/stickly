package com.stickly.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stickly.res.Res
import com.stickly.res.manrope_bold
import com.stickly.res.manrope_extrabold
import com.stickly.res.manrope_medium
import com.stickly.res.mono_bold
import com.stickly.res.mono_medium
import org.jetbrains.compose.resources.Font

/** Отступы. Других значений в экранах не использовать. */
object SticklySpacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    /** От края экрана до острова. */
    val screen = 12.dp
    /** Внутри острова. */
    val island = 20.dp
    /** Низ списка под FAB. */
    val listBottom = 112.dp
}

object SticklySizes {
    val touch = 48.dp
    val button = 48.dp
    val row = 60.dp
    val icon = 24.dp
}

object SticklyShapes {
    /** Острова и карточки. */
    val island = RoundedCornerShape(18.dp)
    val sheet = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    /** Вложенное: ячейка дня, мелкие плашки. */
    val inner = RoundedCornerShape(10.dp)
    val fab = RoundedCornerShape(14.dp)
    /** Кнопки, чипы, поля. */
    val button = RoundedCornerShape(12.dp)
    /** Точки, счётчики, образцы цвета. */
    val pill = CircleShape
}

private val MaterialShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

/** Manrope для текста и JetBrains Mono для времени: часы и шкала читаются столбцом, цифры не прыгают. */
private fun style(family: FontFamily, size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0) =
    TextStyle(fontFamily = family, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = tracking.sp, fontFeatureSettings = "tnum")

@Composable
private fun textFamily() = FontFamily(
    Font(Res.font.manrope_medium, FontWeight.Medium), Font(Res.font.manrope_bold, FontWeight.Bold), Font(Res.font.manrope_extrabold, FontWeight.ExtraBold),
)

@Composable
private fun monoFamily() = FontFamily(Font(Res.font.mono_medium, FontWeight.Medium), Font(Res.font.mono_bold, FontWeight.Bold))

/** Время на шкале, в колёсах и на большом циферблате редактора. */
@Immutable
data class ClockStyles(val hero: TextStyle, val rail: TextStyle, val tick: TextStyle)

private fun clockStyles(mono: FontFamily) = ClockStyles(
    hero = style(mono, 60, 66, FontWeight.Bold, -2.5),
    rail = style(mono, 16, 21, FontWeight.Bold, -0.4),
    tick = style(mono, 12, 16, FontWeight.Medium),
)

private fun typography(text: FontFamily, mono: FontFamily) = Typography(
    displayLarge = style(mono, 44, 56, FontWeight.Medium, -1.5),   // колесо времени
    displayMedium = style(mono, 38, 48, FontWeight.Medium, -1.0),
    displaySmall = style(text, 34, 42, FontWeight.ExtraBold, -0.6),
    headlineLarge = style(text, 27, 34, FontWeight.ExtraBold, -0.5),  // заголовок экрана
    headlineMedium = style(text, 24, 32, FontWeight.ExtraBold, -0.4),
    headlineSmall = style(text, 22, 29, FontWeight.ExtraBold, -0.3),  // заголовок листа, поле названия
    titleLarge = style(text, 19, 25, FontWeight.ExtraBold, -0.2),     // висящая карточка, свёрнутый заголовок
    titleMedium = style(text, 16, 22, FontWeight.Bold),               // обычная карточка, строка настройки
    titleSmall = style(text, 14, 20, FontWeight.Bold),                // заголовок секции
    bodyLarge = style(text, 16, 23, FontWeight.Medium),
    bodyMedium = style(text, 14, 20, FontWeight.Medium),
    bodySmall = style(text, 13, 18, FontWeight.Medium),
    labelLarge = style(text, 14, 20, FontWeight.ExtraBold),           // кнопки, чипы
    labelMedium = style(text, 12, 17, FontWeight.Bold),
    labelSmall = style(text, 11, 15, FontWeight.Bold),                // полоска события в сетке
)

private val LocalSticklyColors = staticCompositionLocalOf { LightSticklyColors }
private val LocalClockStyles = staticCompositionLocalOf { clockStyles(FontFamily.Monospace) }

object SticklyTheme {
    val colors: SticklyColors
        @Composable @ReadOnlyComposable get() = LocalSticklyColors.current
    val clock: ClockStyles
        @Composable @ReadOnlyComposable get() = LocalClockStyles.current
}

@Composable
fun SticklyTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val text = textFamily()
    val mono = monoFamily()
    val typography = remember(text, mono) { typography(text, mono) }
    val clock = remember(mono) { clockStyles(mono) }
    CompositionLocalProvider(LocalSticklyColors provides if (darkTheme) DarkSticklyColors else LightSticklyColors, LocalClockStyles provides clock) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            shapes = MaterialShapes,
            typography = typography,
        ) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground, content = content)
        }
    }
}
