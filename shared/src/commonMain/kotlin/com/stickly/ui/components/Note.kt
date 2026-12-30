package com.stickly.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.stickly.core.model.ReminderColor
import com.stickly.ui.theme.SticklyTheme

/** Плитка цвета метки со значком: группы и пустые состояния. */
@Composable
fun NoteBadge(color: ReminderColor, icon: ImageVector?, modifier: Modifier = Modifier, size: Dp = 40.dp, muted: Boolean = false) {
    val label = SticklyTheme.colors.label(color)
    Box(
        modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(if (muted) SticklyTheme.colors.inset else label.container),
        contentAlignment = Alignment.Center,
    ) { if (icon != null) Icon(icon, null, Modifier.size(size * 0.5f), tint = if (muted) label.accent else label.onContainer) }
}
