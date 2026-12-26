package com.stickly.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.stickly.core.model.ReminderColor

/**
 * Цвет метки. [container] — «бумага» висящей карточки, [onContainer] — чернила на ней (AA),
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
    /** Головка булавки. */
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

internal val LightSticklyColors = SticklyColors(
    isDark = false,
    island = Color(0xFFFFFFFF),
    inset = Color(0xFFECEDF2),
    pin = Color(0xFFD6187C),
    pinHighlight = Color(0xFFFF9CCB),
    badge = Color(0xFFB00F63),
    onBadge = Color(0xFFFFFFFF),
    labels = mapOf(
        ReminderColor.CORAL to label(0xFFFFC3AE, 0xFF4A1509, 0xFFDD4F2B, 0xFFFFFFFF),
        ReminderColor.AMBER to label(0xFFFFE07A, 0xFF3A2C00, 0xFFB27500, 0xFFFFFFFF),
        ReminderColor.LIME to label(0xFFDCEF8A, 0xFF283000, 0xFF6F8B00, 0xFFFFFFFF),
        ReminderColor.MINT to label(0xFFAEEBCF, 0xFF00351F, 0xFF0B8E5E, 0xFFFFFFFF),
        ReminderColor.SKY to label(0xFFB3E3FB, 0xFF00304A, 0xFF127FBC, 0xFFFFFFFF),
        ReminderColor.INDIGO to label(0xFFC9D2FF, 0xFF111D5C, 0xFF4A5FE0, 0xFFFFFFFF),
        ReminderColor.VIOLET to label(0xFFE5CCFF, 0xFF33105C, 0xFF9250DB, 0xFFFFFFFF),
        ReminderColor.GRAPHITE to label(0xFFD3D7DF, 0xFF1D2128, 0xFF69717E, 0xFFFFFFFF),
    ),
)

internal val DarkSticklyColors = SticklyColors(
    isDark = true,
    island = Color(0xFF1B1C20),
    inset = Color(0xFF2B2D33),
    pin = Color(0xFFFF5FA8),
    pinHighlight = Color(0xFFFFC4DF),
    badge = Color(0xFFFFB0D3),
    onBadge = Color(0xFF4B0028),
    labels = mapOf(
        ReminderColor.CORAL to label(0xFF74301D, 0xFFFFDBD0, 0xFFFF8F6E, 0xFF3A0F03),
        ReminderColor.AMBER to label(0xFF6B4B00, 0xFFFFE58F, 0xFFF5C02E, 0xFF332500),
        ReminderColor.LIME to label(0xFF3C5512, 0xFFE3F49A, 0xFFB9D63A, 0xFF242B00),
        ReminderColor.MINT to label(0xFF0C573B, 0xFFBDF5DB, 0xFF4FD6A0, 0xFF003320),
        ReminderColor.SKY to label(0xFF104E71, 0xFFC8EAFF, 0xFF5CC0F5, 0xFF002B42),
        ReminderColor.INDIGO to label(0xFF313F96, 0xFFDEE3FF, 0xFF93A3FF, 0xFF0D1854),
        ReminderColor.VIOLET to label(0xFF572F87, 0xFFF0DFFF, 0xFFC79BFF, 0xFF310B5B),
        ReminderColor.GRAPHITE to label(0xFF41464F, 0xFFE5E8EE, 0xFFA7AFBC, 0xFF1C2026),
    ),
)

internal val LightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFFC2106E), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFD9E8), onPrimaryContainer = Color(0xFF5C0033),
    inversePrimary = Color(0xFFFF8BC2),
    secondary = Color(0xFF4F535E), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE3E5EC), onSecondaryContainer = Color(0xFF16171B),
    tertiary = Color(0xFF7A5900), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE07A), onTertiaryContainer = Color(0xFF3A2C00),
    background = Color(0xFFF1F2F6), onBackground = Color(0xFF16171B),
    surface = Color(0xFFF1F2F6), onSurface = Color(0xFF16171B),
    surfaceVariant = Color(0xFFE3E5EC), onSurfaceVariant = Color(0xFF585C67),
    surfaceTint = Color(0xFFF1F2F6),
    inverseSurface = Color(0xFF2A2B31), inverseOnSurface = Color(0xFFF4F4F8),
    error = Color(0xFFB3261E), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD5), onErrorContainer = Color(0xFF410E0B),
    outline = Color(0xFF7B7F8A), outlineVariant = Color(0xFFDFE1E8), scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFFFFF), surfaceDim = Color(0xFFDFE1E8),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFECEDF2),
)

internal val DarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFFF7DB8), onPrimary = Color(0xFF4B0028),
    primaryContainer = Color(0xFF6E0A41), onPrimaryContainer = Color(0xFFFFD9E8),
    inversePrimary = Color(0xFFC2106E),
    secondary = Color(0xFFC3C6D1), onSecondary = Color(0xFF2B2D33),
    secondaryContainer = Color(0xFF383A42), onSecondaryContainer = Color(0xFFF1F1F5),
    tertiary = Color(0xFFF5C02E), onTertiary = Color(0xFF332500),
    tertiaryContainer = Color(0xFF6B4B00), onTertiaryContainer = Color(0xFFFFE58F),
    background = Color(0xFF000000), onBackground = Color(0xFFF1F1F5),
    surface = Color(0xFF000000), onSurface = Color(0xFFF1F1F5),
    surfaceVariant = Color(0xFF2B2D33), onSurfaceVariant = Color(0xFFACB0BB),
    surfaceTint = Color(0xFF000000),
    inverseSurface = Color(0xFFE9EAEF), inverseOnSurface = Color(0xFF1B1C20),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF7A1B15), onErrorContainer = Color(0xFFFFDAD5),
    outline = Color(0xFF8B8F9A), outlineVariant = Color(0xFF33353C), scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF383A42), surfaceDim = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000), surfaceContainerLow = Color(0xFF1B1C20),
    surfaceContainer = Color(0xFF1B1C20), surfaceContainerHigh = Color(0xFF1B1C20),
    surfaceContainerHighest = Color(0xFF2B2D33),
)
