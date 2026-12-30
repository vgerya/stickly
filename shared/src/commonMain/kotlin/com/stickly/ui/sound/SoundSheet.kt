package com.stickly.ui.sound

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stickly.core.model.BuiltInSound
import com.stickly.core.model.ReminderSound
import com.stickly.res.Res
import com.stickly.res.sound_bell
import com.stickly.res.sound_bird
import com.stickly.res.sound_crystal
import com.stickly.res.sound_custom
import com.stickly.res.sound_default
import com.stickly.res.sound_drop
import com.stickly.res.sound_failed
import com.stickly.res.sound_gong
import com.stickly.res.sound_harp
import com.stickly.res.sound_knock
import com.stickly.res.sound_marimba
import com.stickly.res.sound_muted
import com.stickly.res.sound_phone
import com.stickly.res.sound_pick_file
import com.stickly.res.sound_from_group
import com.stickly.res.sound_own_title
import com.stickly.res.sound_pick_phone
import com.stickly.res.sound_pick_phone_text
import com.stickly.res.sound_signal
import com.stickly.res.sound_silent
import com.stickly.res.sound_title
import com.stickly.ui.components.IslandDivider
import com.stickly.ui.components.SettingRow
import com.stickly.ui.components.SticklyBottomSheet
import com.stickly.ui.theme.SticklySpacing
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

enum class SoundSource { PHONE, FILES }

sealed interface SoundPick {
    data class Picked(val sound: ReminderSound) : SoundPick
    data object Cancelled : SoundPick
    data object Failed : SoundPick
}

/** Звуки телефона: прослушать, выбрать мелодию, запомнить общий звук. */
interface SoundServices {
    val default: StateFlow<ReminderSound>
    fun setDefault(sound: ReminderSound)

    /** Телефон в беззвучном режиме: прослушать не выйдет. */
    val muted: Boolean
    fun play(sound: ReminderSound)
    fun stop()
    /** [current] будет отмечен в списке телефона. */
    suspend fun pick(source: SoundSource, current: ReminderSound): SoundPick
}

@Composable
fun soundName(sound: ReminderSound): String = when (sound) {
    ReminderSound.Phone -> stringResource(Res.string.sound_phone)
    ReminderSound.Silent -> stringResource(Res.string.sound_silent)
    is ReminderSound.Custom -> sound.title.ifBlank { stringResource(Res.string.sound_custom) }
    is ReminderSound.BuiltIn -> stringResource(
        when (sound.sound) {
            BuiltInSound.BELL -> Res.string.sound_bell
            BuiltInSound.CRYSTAL -> Res.string.sound_crystal
            BuiltInSound.MARIMBA -> Res.string.sound_marimba
            BuiltInSound.HARP -> Res.string.sound_harp
            BuiltInSound.DROP -> Res.string.sound_drop
            BuiltInSound.BIRD -> Res.string.sound_bird
            BuiltInSound.KNOCK -> Res.string.sound_knock
            BuiltInSound.GONG -> Res.string.sound_gong
            BuiltInSound.SIGNAL -> Res.string.sound_signal
        },
    )
}

/** Что прозвучит, если своего звука нет: у напоминания — звук группы [group], у группы — общий. */
data class InheritedSound(val sound: ReminderSound, val group: String? = null)

/** Тап и выбирает, и проигрывает, поэтому лист не закрывается сам. [inherited] добавляет строку «Как у группы / в настройках» (null). */
@Composable
fun SoundSheet(
    selected: ReminderSound?, sounds: SoundServices, inherited: InheritedSound?, onSelect: (ReminderSound?) -> Unit, onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val select by rememberUpdatedState(onSelect)
    var failed by remember { mutableStateOf(false) }
    DisposableEffect(sounds) { onDispose { sounds.stop() } }

    fun choose(sound: ReminderSound?) {
        failed = false
        select(sound)
        (sound ?: inherited?.sound)?.let(sounds::play)
    }
    fun pick(source: SoundSource) {
        sounds.stop()
        scope.launch {
            when (val result = sounds.pick(source, selected ?: inherited?.sound ?: ReminderSound.Phone)) {
                is SoundPick.Picked -> choose(result.sound)
                SoundPick.Failed -> failed = true
                SoundPick.Cancelled -> Unit
            }
        }
    }
    SticklyBottomSheet(
        stringResource(Res.string.sound_title), onDismiss,
        subtitle = if (sounds.muted) stringResource(Res.string.sound_muted) else null,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = SticklySpacing.xl)) {
            if (failed) Text(
                stringResource(Res.string.sound_failed),
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
            )
            Column(Modifier.selectableGroup()) {
                if (inherited != null) SoundRow(
                    if (inherited.group == null) stringResource(Res.string.sound_default, soundName(inherited.sound))
                    else stringResource(Res.string.sound_from_group, inherited.group, soundName(inherited.sound)),
                    selected == null,
                ) { choose(null) }
                listOf(ReminderSound.Phone, ReminderSound.Silent).forEach { SoundRow(soundName(it), it == selected) { choose(it) } }
                (selected as? ReminderSound.Custom)?.let { SoundRow(soundName(it), true) { choose(it) } }
            }
            SettingRow(
                stringResource(Res.string.sound_pick_phone), icon = Icons.Rounded.Smartphone,
                supportingText = stringResource(Res.string.sound_pick_phone_text), onClick = { pick(SoundSource.PHONE) },
            )
            IslandDivider()
            Text(
                stringResource(Res.string.sound_own_title), Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(Modifier.selectableGroup()) {
                BuiltInSound.entries.map(ReminderSound::BuiltIn).forEach { SoundRow(soundName(it), it == selected) { choose(it) } }
            }
            IslandDivider()
            SettingRow(stringResource(Res.string.sound_pick_file), icon = Icons.Rounded.FolderOpen, onClick = { pick(SoundSource.FILES) })
        }
    }
}

@Composable
private fun SoundRow(name: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).heightIn(min = 52.dp)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            name, Modifier.weight(1f), color = if (selected) scheme.primary else scheme.onSurface,
            style = if (selected) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
        )
        Box(Modifier.size(24.dp)) { if (selected) Icon(Icons.Rounded.Check, null, tint = scheme.primary) }
    }
}
