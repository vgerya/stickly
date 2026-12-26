package com.stickly.app.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stickly.app.R
import com.stickly.app.SticklyApplication
import com.stickly.core.model.Folder
import com.stickly.core.model.ReminderColor
import com.stickly.ui.components.Island
import com.stickly.ui.components.IslandDivider
import com.stickly.ui.components.NoteBadge
import com.stickly.ui.components.PinHead
import com.stickly.ui.theme.SticklySizes
import com.stickly.ui.theme.SticklySpacing
import com.stickly.ui.theme.SticklyTheme

/** Выбор группы для виджета. Одно нажатие — выбрано и закрыто. */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        // Вышли без выбора: новый виджет лаунчер не поставит, существующий останется прежним.
        setResult(RESULT_CANCELED, result)
        if (!HomeWidgets.isOurs(this, id)) {
            finish()
            return
        }
        val app = application as SticklyApplication
        val choices = WidgetChoices(this)
        val current = choices[id]
        setContent {
            val folders by app.graph.service.folders.collectAsState(null)
            SticklyTheme {
                WidgetConfigScreen(folders, current) { folderId ->
                    choices[id] = folderId
                    app.resync()
                    setResult(RESULT_OK, result)
                    finish()
                }
            }
        }
    }
}

/** [folders] == null — ещё читаются. */
@Composable
fun WidgetConfigScreen(folders: List<Folder>?, current: Long?, onChoose: (Long?) -> Unit) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState()).safeDrawingPadding()
                .padding(horizontal = SticklySpacing.screen, vertical = SticklySpacing.xl),
            verticalArrangement = Arrangement.spacedBy(SticklySpacing.l),
        ) {
            Column(Modifier.padding(horizontal = SticklySpacing.m), Arrangement.spacedBy(SticklySpacing.s)) {
                Text(
                    stringResource(R.string.widget_config_title), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.displaySmall,
                )
                Text(
                    stringResource(R.string.widget_config_text),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (folders != null) {
                val selected = folders.firstOrNull { it.id == current }?.id
                Island(Modifier.selectableGroup()) {
                    Choice(stringResource(R.string.widget_config_all), null, selected == null) { onChoose(null) }
                    folders.forEach { folder ->
                        IslandDivider()
                        Choice(folder.name, folder.color, selected == folder.id) { onChoose(folder.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Choice(name: String, color: ReminderColor?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = SticklySizes.row).padding(horizontal = SticklySpacing.island, vertical = SticklySpacing.m),
        Arrangement.spacedBy(SticklySpacing.l), Alignment.CenterVertically,
    ) {
        Box(Modifier.widthIn(min = 28.dp), Alignment.Center) {
            if (color == null) PinHead() else NoteBadge(color, null, size = 28.dp)
        }
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        RadioButton(selected, onClick = null)
    }
}
