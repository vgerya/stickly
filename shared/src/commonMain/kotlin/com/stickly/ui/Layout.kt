package com.stickly.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.stickly.ui.theme.SticklySpacing

private val MaxContentWidth = 600.dp

/** Боковой отступ содержимого: на широком окне держит колонку 600dp по центру. */
@Composable
internal fun screenSidePadding(): Dp {
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    return maxOf(SticklySpacing.screen, (width - MaxContentWidth) / 2)
}
