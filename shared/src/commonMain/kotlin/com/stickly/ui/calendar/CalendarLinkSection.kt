package com.stickly.ui.calendar

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.stickly.res.Res
import com.stickly.res.calendar_link_connect
import com.stickly.res.calendar_link_denied
import com.stickly.res.calendar_link_off
import com.stickly.res.calendar_link_off_text
import com.stickly.res.calendar_link_text
import com.stickly.res.calendar_link_title
import com.stickly.res.calendar_link_voice
import com.stickly.ui.components.Island
import com.stickly.ui.components.IslandDivider
import com.stickly.ui.components.SectionHeader
import com.stickly.ui.components.SettingRow
import com.stickly.ui.theme.SticklySpacing
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Раздел настроек: подключить календарь телефона и выбрать, какие из него брать. */
@Composable
internal fun CalendarLinkSection(calendar: CalendarServices) {
    val link by calendar.link.collectAsState()
    val scope = rememberCoroutineScope()
    var denied by remember { mutableStateOf(false) }
    SectionHeader(stringResource(Res.string.calendar_link_title))
    Island {
        if (!link.connected) {
            SettingRow(
                stringResource(Res.string.calendar_link_connect), icon = Icons.Rounded.CalendarMonth,
                supportingText = stringResource(if (denied) Res.string.calendar_link_denied else Res.string.calendar_link_text),
                onClick = { scope.launch { denied = !calendar.connect() } },
            )
            return@Island
        }
        link.calendars.forEach { c ->
            SettingRow(
                c.name, icon = Icons.Rounded.CalendarMonth, supportingText = c.account.takeIf { it != c.name },
                checked = c.selected, onCheckedChange = { calendar.select(c.id, it) },
            )
            IslandDivider()
        }
        SettingRow(
            stringResource(Res.string.calendar_link_off), icon = Icons.Rounded.LinkOff,
            supportingText = stringResource(Res.string.calendar_link_off_text), onClick = calendar::disconnect,
        )
    }
    Text(
        stringResource(Res.string.calendar_link_voice), Modifier.padding(horizontal = SticklySpacing.m, vertical = SticklySpacing.s),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
