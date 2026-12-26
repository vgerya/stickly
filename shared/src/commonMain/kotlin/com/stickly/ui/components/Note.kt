package com.stickly.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.stickly.core.model.ReminderColor
import com.stickly.ui.theme.SticklyTheme

/** Рисует листок с загнутым нижним правым углом. */
internal fun DrawScope.drawNote(paper: Color, fold: Color, topLeft: Offset = Offset.Zero, noteSize: Size = size) {
    val f = noteSize.minDimension * 0.30f
    val r = CornerRadius(noteSize.minDimension * 0.24f)
    val right = topLeft.x + noteSize.width
    val bottom = topLeft.y + noteSize.height
    val body = Path().apply { addRoundRect(RoundRect(Rect(topLeft, noteSize), r)) }
    val cut = Path().apply {
        moveTo(right, bottom - f); lineTo(right, bottom); lineTo(right - f, bottom); close()
    }
    drawPath(Path.combine(PathOperation.Difference, body, cut), paper)
    drawPath(
        Path().apply {
            moveTo(right, bottom - f)
            lineTo(right - f * 0.72f, bottom - f)
            quadraticTo(right - f, bottom - f, right - f, bottom - f * 0.72f)
            lineTo(right - f, bottom)
            close()
        },
        fold,
    )
}

/** Мини-листок цвета метки со значком состояния: ведущий элемент обычных карточек. */
@Composable
fun NoteBadge(
    color: ReminderColor,
    icon: ImageVector?,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    muted: Boolean = false,
) {
    val label = SticklyTheme.colors.label(color)
    val paper = if (muted) SticklyTheme.colors.inset else label.container
    Box(modifier.size(size).drawBehind { drawNote(paper, label.accent) }, contentAlignment = Alignment.Center) {
        if (icon != null) Icon(icon, null, Modifier.size(size * 0.5f), tint = if (muted) label.accent else label.onContainer)
    }
}

/** Головка булавки. Только у висящих напоминаний и в пустых состояниях. */
@Composable
fun PinHead(modifier: Modifier = Modifier, size: Dp = 22.dp) {
    val colors = SticklyTheme.colors
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2
        drawCircle(Color.Black.copy(alpha = 0.20f), r * 0.86f, center + Offset(r * 0.10f, r * 0.24f))
        drawCircle(colors.pin, r * 0.86f, center)
        drawCircle(colors.pinHighlight, r * 0.24f, center + Offset(-r * 0.28f, -r * 0.30f))
    }
}
