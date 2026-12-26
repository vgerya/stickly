package com.stickly.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stickly.res.Res
import com.stickly.res.action_back
import com.stickly.ui.theme.SticklyShapes
import com.stickly.ui.theme.SticklySizes
import com.stickly.ui.theme.SticklyTheme
import org.jetbrains.compose.resources.stringResource

/**
 * Каркас экрана: крупный заголовок сверху сворачивается в строку 56dp при прокрутке [content].
 * [content] обязан применить переданные отступы (contentPadding списка).
 * На низких окнах (<560dp) и при [collapsible] = false заголовок сразу компактный.
 */
@Composable
fun LargeTitleScaffold(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    collapsible: Boolean = true,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    snackbarHostState: SnackbarHostState? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    Scaffold(
        modifier = modifier.nestedScroll(behavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { LargeTitleBar(title, subtitle, collapsible, behavior, onBack, actions) },
        bottomBar = bottomBar,
        floatingActionButton = floatingActionButton,
        snackbarHost = { if (snackbarHostState != null) SticklySnackbarHost(snackbarHostState) },
        content = content,
    )
}

@Composable
private fun LargeTitleBar(
    title: String,
    subtitle: String?,
    collapsible: Boolean,
    behavior: TopAppBarScrollBehavior,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit,
) {
    val density = LocalDensity.current
    val windowHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val large = collapsible && windowHeight >= 560.dp
    val extra = if (large) with(density) { maxOf(116.dp, (if (subtitle != null) 96.sp else 72.sp).toDp()) } else 0.dp
    val extraPx = with(density) { extra.toPx() }
    SideEffect { if (behavior.state.heightOffsetLimit != -extraPx) behavior.state.heightOffsetLimit = -extraPx }
    val offset = behavior.state.heightOffset.coerceIn(-extraPx, 0f)
    val collapsed = if (extraPx == 0f) 1f else -offset / extraPx
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography

    Column(Modifier.fillMaxWidth().background(scheme.background).windowInsetsPadding(WindowInsets.statusBars)) {
        if (large) Box(
            Modifier.fillMaxWidth().height(with(density) { (extraPx + offset).toDp() }).clipToBounds()
                .graphicsLayer { alpha = (1f - collapsed * 1.6f).coerceIn(0f, 1f) }
                .then(if (collapsed > 0.6f) Modifier.clearAndSetSemantics {} else Modifier),
            contentAlignment = Alignment.BottomStart,
        ) {
            Column(Modifier.padding(horizontal = 24.dp)) {
                BasicText(
                    title,
                    Modifier.semantics { heading() },
                    style = type.displaySmall.copy(color = scheme.onBackground),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 20.sp, maxFontSize = type.displaySmall.fontSize, stepSize = 1.sp),
                )
                if (subtitle != null) Text(subtitle, style = type.bodyLarge, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = if (onBack != null) 4.dp else 24.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) IconButton(onBack, Modifier.size(SticklySizes.touch)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(Res.string.action_back), tint = scheme.onBackground)
            }
            val visible = !large || collapsed > 0.6f
            Text(
                title,
                Modifier.weight(1f)
                    .graphicsLayer { alpha = if (large) ((collapsed - 0.6f) / 0.4f).coerceIn(0f, 1f) else 1f }
                    .then(if (visible) Modifier.semantics { heading() } else Modifier.clearAndSetSemantics {}),
                style = type.titleLarge, color = scheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            actions()
        }
    }
}

/** Круглая кнопка-значок 48dp для [LargeTitleScaffold.actions]. */
@Composable
fun HeaderAction(icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick, modifier.size(SticklySizes.touch)) {
        Icon(icon, contentDescription, tint = MaterialTheme.colorScheme.onBackground)
    }
}

/** @param badge число висящих; null или 0 — без значка. */
data class SticklyNavItem(
    val label: String,
    val icon: ImageVector,
    val badge: Int? = null,
    val badgeDescription: String? = null,
)

/** Нижняя навигация: значок и подпись внутри одной «пилюли», выбранная залита. */
@Composable
fun SticklyNavigationBar(items: List<SticklyNavItem>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier.fillMaxWidth().background(scheme.background).windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.widthIn(max = 480.dp).fillMaxWidth().clip(SticklyShapes.pill).background(SticklyTheme.colors.island)
                .padding(4.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val fg = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant
                Row(
                    Modifier.weight(1f).heightIn(min = 52.dp).clip(SticklyShapes.pill)
                        .background(if (selected) scheme.primaryContainer else SticklyTheme.colors.island)
                        .selectable(selected, role = Role.Tab) { onSelect(index) }
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(item.icon, null, Modifier.size(22.dp), tint = fg)
                    Text(item.label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if ((item.badge ?: 0) > 0) CountBadge(item.badge!!, item.badgeDescription)
                }
            }
        }
    }
}

/** Снекбар «Выполнено / Отменить». Показывать с duration = Long. */
@Composable
fun SticklySnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(hostState, modifier) { data -> Snackbar(data, shape = SticklyShapes.island) }
}
