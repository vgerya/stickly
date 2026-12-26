package com.stickly.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.stickly.res.Res
import com.stickly.res.app_name
import com.stickly.res.settings_about
import com.stickly.res.settings_fix
import com.stickly.res.settings_how
import com.stickly.res.settings_how_limits
import com.stickly.res.settings_how_samsung
import com.stickly.res.settings_how_text
import com.stickly.res.settings_reliability
import com.stickly.res.settings_title
import com.stickly.res.settings_version
import com.stickly.res.settings_widget
import com.stickly.res.settings_widget_add
import com.stickly.res.settings_widget_text
import com.stickly.ui.ReliabilityIssue
import com.stickly.ui.components.Island
import com.stickly.ui.components.IslandDivider
import com.stickly.ui.components.LargeTitleScaffold
import com.stickly.ui.components.SectionHeader
import com.stickly.ui.components.SettingRow
import com.stickly.ui.screenSidePadding
import com.stickly.ui.theme.SticklySpacing
import org.jetbrains.compose.resources.stringResource

@Composable
fun SettingsScreen(issues: List<ReliabilityIssue>, version: String?, onFix: (ReliabilityIssue) -> Unit, onBack: () -> Unit, onAddWidget: (() -> Unit)? = null) {
    LargeTitleScaffold(stringResource(Res.string.settings_title), onBack = onBack) { inner ->
        Column(
            Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState())
                .padding(start = screenSidePadding(), end = screenSidePadding(), bottom = SticklySpacing.xl),
        ) {
            SectionHeader(stringResource(Res.string.settings_reliability))
            Island {
                ReliabilityIssue.entries.forEachIndexed { index, issue ->
                    if (index > 0) IslandDivider()
                    val texts = issue.texts
                    val broken = issue in issues
                    SettingRow(
                        stringResource(texts.title), icon = texts.icon,
                        value = if (broken) stringResource(Res.string.settings_fix) else null,
                        supportingText = stringResource(if (broken) texts.bad else texts.ok),
                        onClick = if (broken) ({ onFix(issue) }) else null,
                    )
                }
            }
            if (onAddWidget != null) {
                SectionHeader(stringResource(Res.string.settings_widget))
                Island {
                    SettingRow(
                        stringResource(Res.string.settings_widget_add), icon = Icons.Rounded.Widgets,
                        supportingText = stringResource(Res.string.settings_widget_text), onClick = onAddWidget,
                    )
                }
            }
            SectionHeader(stringResource(Res.string.settings_how))
            Island {
                Column(Modifier.padding(SticklySpacing.island), verticalArrangement = Arrangement.spacedBy(SticklySpacing.m)) {
                    listOf(Res.string.settings_how_text, Res.string.settings_how_limits, Res.string.settings_how_samsung).forEach {
                        Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            SectionHeader(stringResource(Res.string.settings_about))
            Island {
                SettingRow(
                    stringResource(Res.string.app_name), icon = Icons.Rounded.PushPin,
                    supportingText = version?.let { stringResource(Res.string.settings_version, it) },
                )
            }
        }
    }
}
