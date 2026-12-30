package com.stickly.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.stickly.core.model.ReminderColor

/**
 * Цвет метки. [container] — заливка висящей карточки, [onContainer] — чернила на ней (AA),
 * [accent] — мелкие метки и полоски на обычном фоне (≥3:1), [onAccent] — значок поверх accent.
 */
@Immutable
data class LabelColors(val container: Color, val onContainer: Color, val accent: Color, val onAccent: Color)

/** Цвета, которых нет в Material ColorScheme. Доступ: `SticklyTheme.colors`. */
@Immutable
data class SticklyColors(
    val isDark: Boolean,
    /** Фон карточек-островов поверх background. */
    val island: Color,
    /** Нажимаемая/вложенная поверхность внутри острова: сегменты, чипы, степпер. */
    val inset: Color,
    /** Точка «висит»: булавка в виджете и пустых состояниях. */
    val pin: Color,
    val pinHighlight: Color,
    /** Счётчик пропущенного. */
    val badge: Color,
    val onBadge: Color,
    private val labels: Map<ReminderColor, LabelColors>,
) {
    fun label(color: ReminderColor): LabelColors = labels.getValue(color)
}

private fun label(container: Long, onContainer: Long, accent: Long, onAccent: Long) =
    LabelColors(Color(container), Color(onContainer), Color(accent), Color(onAccent))

/** Висящее горит одинаково ярко в обеих темах: на насыщенном цвете всегда тёмные чернила. */
private fun labels(dark: Boolean): Map<ReminderColor, LabelColors> = mapOf(
    ReminderColor.CORAL to label(0xFFFF7A5C, 0xFF240700, if (dark) 0xFFFF7A5C else 0xFFD2401C, if (dark) 0xFF240700 else 0xFFFFFFFF),
    ReminderColor.AMBER to label(0xFFFFB52E, 0xFF231500, if (dark) 0xFFFFB52E else 0xFFA86A00, if (dark) 0xFF231500 else 0xFFFFFFFF),
    ReminderColor.LIME to label(0xFFC8F135, 0xFF141A02, if (dark) 0xFFC8F135 else 0xFF5F7A00, if (dark) 0xFF141A02 else 0xFFFFFFFF),
    ReminderColor.MINT to label(0xFF4FE3A3, 0xFF001F12, if (dark) 0xFF4FE3A3 else 0xFF0B8553, if (dark) 0xFF001F12 else 0xFFFFFFFF),
    ReminderColor.SKY to label(0xFF5CC8FF, 0xFF001A29, if (dark) 0xFF5CC8FF else 0xFF0F78B0, if (dark) 0xFF001A29 else 0xFFFFFFFF),
    ReminderColor.INDIGO to label(0xFF9DAEFF, 0xFF0A1040, if (dark) 0xFF9DAEFF else 0xFF4A5FE0, if (dark) 0xFF0A1040 else 0xFFFFFFFF),
    ReminderColor.VIOLET to label(0xFFD2A3FF, 0xFF220540, if (dark) 0xFFD2A3FF else 0xFF8E4AD8, if (dark) 0xFF220540 else 0xFFFFFFFF),
    ReminderColor.GRAPHITE to label(0xFFC6D0CB, 0xFF111614, if (dark) 0xFFA9B6B0 else 0xFF62706A, if (dark) 0xFF111614 else 0xFFFFFFFF),
)

internal val LightSticklyColors = SticklyColors(
    isDark = false,
    island = Color(0xFFFFFFFF),
    inset = Color(0xFFE6EAE2),
    pin = Color(0xFF5F7A00),
    pinHighlight = Color(0xFFC8F135),
    badge = Color(0xFF161B19),
    onBadge = Color(0xFFF4F7F2),
    labels = labels(dark = false),
)

internal val DarkSticklyColors = SticklyColors(
    isDark = true,
    island = Color(0xFF1B211F),
    inset = Color(0xFF2C3532),
    pin = Color(0xFFC8F135),
    pinHighlight = Color(0xFFF1FFC2),
    badge = Color(0xFFF2F5F0),
    onBadge = Color(0xFF0C0F0E),
    labels = labels(dark = true),
)

internal val LightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF4A6000), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC8F135), onPrimaryContainer = Color(0xFF141A02),
    inversePrimary = Color(0xFFC8F135),
    secondary = Color(0xFF4C5752), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDDE3DA), onSecondaryContainer = Color(0xFF141917),
    tertiary = Color(0xFF7A5900), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFD98A), onTertiaryContainer = Color(0xFF231500),
    background = Color(0xFFF1F4EE), onBackground = Color(0xFF141917),
    surface = Color(0xFFF1F4EE), onSurface = Color(0xFF141917),
    surfaceVariant = Color(0xFFDDE3DA), onSurfaceVariant = Color(0xFF54605B),
    surfaceTint = Color(0xFFF1F4EE),
    inverseSurface = Color(0xFF1B211F), inverseOnSurface = Color(0xFFF2F5F0),
    error = Color(0xFFB3261E), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD5), onErrorContainer = Color(0xFF410E0B),
    outline = Color(0xFF77837D), outlineVariant = Color(0xFFD2D9D0), scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFFFFF), surfaceDim = Color(0xFFDDE3DA),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFE6EAE2),
)

internal val DarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFC8F135), onPrimary = Color(0xFF141A02),
    primaryContainer = Color(0xFFC8F135), onPrimaryContainer = Color(0xFF141A02),
    inversePrimary = Color(0xFF4A6000),
    secondary = Color(0xFFC3CEC8), onSecondary = Color(0xFF1B211F),
    secondaryContainer = Color(0xFF2C3532), onSecondaryContainer = Color(0xFFF2F5F0),
    tertiary = Color(0xFFFFB52E), onTertiary = Color(0xFF231500),
    tertiaryContainer = Color(0xFF6B4B00), onTertiaryContainer = Color(0xFFFFE0A3),
    background = Color(0xFF0C0F0E), onBackground = Color(0xFFF2F5F0),
    surface = Color(0xFF0C0F0E), onSurface = Color(0xFFF2F5F0),
    surfaceVariant = Color(0xFF2C3532), onSurfaceVariant = Color(0xFFAEB9B4),
    surfaceTint = Color(0xFF0C0F0E),
    inverseSurface = Color(0xFFF2F5F0), inverseOnSurface = Color(0xFF161B19),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF6E1A14), onErrorContainer = Color(0xFFFFDAD5),
    outline = Color(0xFF7E8B86), outlineVariant = Color(0xFF2C3532), scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF38423F), surfaceDim = Color(0xFF0C0F0E),
    surfaceContainerLowest = Color(0xFF0C0F0E), surfaceContainerLow = Color(0xFF1B211F),
    surfaceContainer = Color(0xFF1B211F), surfaceContainerHigh = Color(0xFF1B211F),
    surfaceContainerHighest = Color(0xFF2C3532),
)
