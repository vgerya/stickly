package com.stickly.ui.groups

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stickly.core.model.ReminderColor
import com.stickly.res.Res
import com.stickly.res.groups_active
import com.stickly.res.groups_count
import com.stickly.res.groups_create
import com.stickly.res.groups_done
import com.stickly.res.groups_empty_text
import com.stickly.res.groups_empty_title
import com.stickly.res.groups_hanging
import com.stickly.res.groups_is_empty
import com.stickly.res.groups_new
import com.stickly.res.groups_next_spoken
import com.stickly.res.groups_no_next
import com.stickly.res.groups_none
import com.stickly.res.groups_others
import com.stickly.res.groups_title
import com.stickly.res.list_pinned_count
import com.stickly.ui.components.EmptyState
import com.stickly.ui.components.LargeTitleScaffold
import com.stickly.ui.components.NoteBadge
import com.stickly.ui.components.SticklyFab
import com.stickly.ui.format.occurrenceText
import com.stickly.ui.list.GroupItem
import com.stickly.ui.list.ReminderListState
import com.stickly.ui.screenSidePadding
import com.stickly.ui.theme.SticklyShapes
import com.stickly.ui.theme.SticklySpacing
import com.stickly.ui.theme.SticklyTheme
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Вкладка «Группы»: когда следующее напоминание в каждой и что в ней есть. */
@Composable
fun GroupsScreen(state: ReminderListState?, onOpen: (Long?) -> Unit, onNew: () -> Unit, modifier: Modifier = Modifier) {
    val hasFolders = !state?.folders.isNullOrEmpty()
    LargeTitleScaffold(
        title = stringResource(Res.string.groups_title),
        modifier = modifier,
        subtitle = if (state == null || !hasFolders) "" else pluralStringResource(Res.plurals.groups_count, state.folders.size, state.folders.size),
        floatingActionButton = { if (hasFolders) SticklyFab(stringResource(Res.string.groups_new), onNew) },
    ) { inner ->
        if (state == null) return@LargeTitleScaffold
        val side = screenSidePadding()
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = side, end = side, bottom = SticklySpacing.listBottom),
            verticalArrangement = Arrangement.spacedBy(SticklySpacing.s),
        ) {
            if (!hasFolders) item(key = "empty") {
                EmptyState(
                    stringResource(Res.string.groups_empty_title), stringResource(Res.string.groups_empty_text),
                    Modifier.padding(vertical = SticklySpacing.m), actionText = stringResource(Res.string.groups_create), onAction = onNew,
                )
            }
            items(state.groups, key = { it.folder?.id ?: 0L }) { group ->
                GroupCard(group, state.today, { onOpen(group.folder?.id) }, Modifier.animateItem())
            }
        }
    }
}

@Composable
private fun GroupCard(group: GroupItem, today: LocalDate, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val folder = group.folder
    Row(
        modifier.fillMaxWidth().clip(SticklyShapes.island).background(SticklyTheme.colors.island)
            .clickable(role = Role.Button, onClick = onClick).heightIn(min = 72.dp)
            .padding(start = 18.dp, end = 20.dp, top = 14.dp, bottom = 14.dp),
    ) {
        NoteBadge(folder?.color ?: ReminderColor.GRAPHITE, if (folder == null) Icons.Rounded.Inbox else Icons.Rounded.Folder, size = 44.dp, muted = folder == null)
        Spacer(Modifier.width(SticklySpacing.l))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(folder?.name ?: stringResource(Res.string.groups_none), style = type.titleMedium, color = scheme.onSurface)
                if (group.pinned > 0) PinnedBadge(group.pinned)
            }
            // Не больше четырёх строк. При крупном шрифте ближайшему нужны две — тогда уступает «Ещё».
            val roomy = LocalDensity.current.fontScale < 1.3f
            if (group.hanging.isNotEmpty()) TitlesLine(Res.string.groups_hanging, group.hanging, scheme.onSurface, type.bodyMedium)
            NextLine(group, today, roomy)
            if (group.others.isNotEmpty() && (roomy || group.hanging.isEmpty())) {
                TitlesLine(Res.string.groups_others, group.others, scheme.onSurfaceVariant, type.bodySmall)
            }
        }
        // Всё выполнено — об этом говорит строка, а «0» рядом только сбивал бы.
        if (group.active == 0 && group.done > 0) return@Row
        Spacer(Modifier.width(SticklySpacing.m))
        val spoken = pluralStringResource(Res.plurals.groups_active, group.active, group.active)
        Text(
            group.active.toString(), Modifier.semantics { contentDescription = spoken },
            style = type.titleLarge, color = if (group.active > 0) scheme.primary else scheme.onSurfaceVariant,
        )
    }
}

/** «Висит: Выпить витамины, Купить корм» одной строкой. */
@Composable
private fun TitlesLine(label: StringResource, titles: List<String>, color: Color, style: TextStyle) {
    // Строка всё равно обрежется: длинную группу целиком не склеиваем.
    Text(stringResource(label, titles.take(6).joinToString(", ")), style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** «Завтра, 09:00  Выпить витамины»: время первым и целиком. [oneLine] = false — название на своей строке, если не помещается. */
@Composable
private fun NextLine(group: GroupItem, today: LocalDate, oneLine: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyMedium
    val title = group.nextTitle
    val at = group.nextAt
    if (title == null || at == null) {
        val text = when {
            group.active > 0 -> stringResource(Res.string.groups_no_next)
            group.done > 0 -> stringResource(Res.string.groups_done, group.done)
            else -> stringResource(Res.string.groups_is_empty)
        }
        Text(text, style = style, color = scheme.onSurfaceVariant)
        return
    }
    val time = occurrenceText(at, today, group.nextAllDay)
    val spoken = stringResource(Res.string.groups_next_spoken, time, title)
    val modifier = Modifier.clearAndSetSemantics { contentDescription = spoken }
    val content = @Composable {
        Text(time, style = style.copy(fontWeight = FontWeight.SemiBold), color = scheme.primary)
        Text(title, style = style, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (oneLine) Row(modifier, horizontalArrangement = Arrangement.spacedBy(SticklySpacing.s)) { content() }
    else FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(SticklySpacing.s)) { content() }
}

/** Булавка и число висящих; названия — строкой ниже. */
@Composable
private fun PinnedBadge(count: Int) {
    val colors = SticklyTheme.colors
    val spoken = pluralStringResource(Res.plurals.list_pinned_count, count, count)
    Row(
        Modifier.clip(SticklyShapes.pill).background(colors.badge).padding(start = 6.dp, end = 8.dp, top = 2.dp, bottom = 2.dp)
            .clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.PushPin, null, Modifier.size(14.dp), tint = colors.onBadge)
        Spacer(Modifier.width(3.dp))
        Text(count.toString(), style = MaterialTheme.typography.labelMedium, color = colors.onBadge)
    }
}
