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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.lerp
import androidx.compose.ui.text.style.TextAlign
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
 * Каркас экрана: крупный заголовок на одной линии со значками, под ним подпись; при прокрутке [content] сворачивается в 56dp.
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
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val extra = when {
        !large -> 0.dp
        subtitle != null -> with(density) { type.bodyLarge.lineHeight.toDp() } + 12.dp
        else -> 12.dp
    }
    val extraPx = with(density) { extra.toPx() }
    SideEffect { if (behavior.state.heightOffsetLimit != -extraPx) behavior.state.heightOffsetLimit = -extraPx }
    val offset = behavior.state.heightOffset.coerceIn(-extraPx, 0f)
    val collapsed = if (extraPx == 0f) 1f else -offset / extraPx
    val start = if (onBack != null) 52.dp else 24.dp

    Column(Modifier.fillMaxWidth().background(scheme.background).windowInsetsPadding(WindowInsets.statusBars)) {
        // Заголовок и значки всегда на одной линии; при прокрутке он только уменьшается.
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = if (onBack != null) 4.dp else 24.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) IconButton(onBack, Modifier.size(SticklySizes.touch)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(Res.string.action_back), tint = scheme.onBackground)
            }
            val style = if (large) lerp(type.headlineLarge, type.titleLarge, collapsed) else type.titleLarge
            BasicText(
                title, Modifier.weight(1f).semantics { heading() }, style = style.copy(color = scheme.onBackground),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
            )
            actions()
        }
        if (large) Box(Modifier.fillMaxWidth().height(with(density) { (extraPx + offset).toDp() }).clipToBounds()) {
            if (subtitle != null && collapsed < 0.6f) Text(
                subtitle, Modifier.padding(start = start, end = 24.dp).graphicsLayer { alpha = (1f - collapsed * 1.6f).coerceIn(0f, 1f) },
                style = type.bodyLarge, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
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

/** Нижняя навигация: значок над подписью, выбранная вкладка залита. */
@Composable
fun SticklyNavigationBar(items: List<SticklyNavItem>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier.fillMaxWidth().background(scheme.background).windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.widthIn(max = 480.dp).fillMaxWidth().clip(SticklyShapes.island).background(SticklyTheme.colors.island)
                .padding(4.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val fg = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant
                // Три вкладки помещаются и на 360dp с крупным шрифтом: значок над подписью, подпись ужимается сама.
                Column(
                    Modifier.weight(1f).heightIn(min = 56.dp).clip(SticklyShapes.fab)
                        .background(if (selected) scheme.primaryContainer else SticklyTheme.colors.island)
                        .selectable(selected, role = Role.Tab) { onSelect(index) }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box {
                        Icon(item.icon, null, Modifier.padding(horizontal = 16.dp).size(24.dp), tint = fg)
                        if ((item.badge ?: 0) > 0) Box(Modifier.align(Alignment.TopCenter).offset(x = 18.dp, y = (-3).dp)) { CountBadge(item.badge!!, item.badgeDescription) }
                    }
                    val style = MaterialTheme.typography.labelMedium
                    BasicText(
                        item.label, style = style.copy(color = fg, textAlign = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
                    )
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
