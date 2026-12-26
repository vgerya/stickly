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
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
    val island = RoundedCornerShape(26.dp)
    val sheet = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    /** Вложенное: ячейка дня, мелкие плашки. */
    val inner = RoundedCornerShape(14.dp)
    val fab = RoundedCornerShape(22.dp)
    val pill = CircleShape
}

private val MaterialShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/**
 * Шрифт — системный намеренно: на Samsung это шрифт, выбранный пользователем в настройках.
 * Цифры времени табличные, чтобы не прыгали.
 */
private fun style(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = tracking.sp, fontFeatureSettings = "tnum")

private val SticklyTypography = Typography(
    displayLarge = style(48, 56, FontWeight.Medium, -0.5),   // колесо времени
    displayMedium = style(40, 48, FontWeight.Medium, -0.5),
    displaySmall = style(36, 44, FontWeight.Bold, -0.6),     // заголовок экрана
    headlineLarge = style(30, 38, FontWeight.Bold, -0.4),
    headlineMedium = style(26, 34, FontWeight.Bold, -0.3),
    headlineSmall = style(22, 30, FontWeight.Bold, -0.2),    // заголовок листа, поле названия
    titleLarge = style(20, 26, FontWeight.Bold, -0.1),       // висящая карточка, свёрнутый заголовок
    titleMedium = style(17, 23, FontWeight.SemiBold),        // обычная карточка, строка настройки
    titleSmall = style(15, 20, FontWeight.SemiBold),         // заголовок секции
    bodyLarge = style(17, 24, FontWeight.Normal),
    bodyMedium = style(15, 21, FontWeight.Normal),
    bodySmall = style(13, 18, FontWeight.Normal),
    labelLarge = style(15, 20, FontWeight.SemiBold),         // кнопки, чипы
    labelMedium = style(13, 18, FontWeight.SemiBold),
    labelSmall = style(11, 15, FontWeight.Medium),           // полоска события в сетке
)

private val LocalSticklyColors = staticCompositionLocalOf { LightSticklyColors }

object SticklyTheme {
    val colors: SticklyColors
        @Composable @ReadOnlyComposable get() = LocalSticklyColors.current
}

@Composable
fun SticklyTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalSticklyColors provides if (darkTheme) DarkSticklyColors else LightSticklyColors) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            shapes = MaterialShapes,
            typography = SticklyTypography,
        ) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground, content = content)
        }
    }
}
