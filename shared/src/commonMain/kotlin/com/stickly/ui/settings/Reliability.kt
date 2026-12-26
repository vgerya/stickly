package com.stickly.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.stickly.res.Res
import com.stickly.res.issue_alarms
import com.stickly.res.issue_alarms_bad
import com.stickly.res.issue_alarms_fix
import com.stickly.res.issue_alarms_ok
import com.stickly.res.issue_battery
import com.stickly.res.issue_battery_bad
import com.stickly.res.issue_battery_fix
import com.stickly.res.issue_battery_ok
import com.stickly.res.issue_notifications
import com.stickly.res.issue_notifications_bad
import com.stickly.res.issue_notifications_fix
import com.stickly.res.issue_notifications_ok
import com.stickly.ui.ReliabilityIssue
import com.stickly.ui.components.NoticeCard
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal class ReliabilityTexts(
    val title: StringResource, val ok: StringResource, val bad: StringResource, val fix: StringResource, val icon: ImageVector,
)

internal val ReliabilityIssue.texts: ReliabilityTexts
    get() = when (this) {
        ReliabilityIssue.NOTIFICATIONS_DISABLED -> ReliabilityTexts(
            Res.string.issue_notifications, Res.string.issue_notifications_ok, Res.string.issue_notifications_bad,
            Res.string.issue_notifications_fix, Icons.Rounded.Notifications,
        )
        ReliabilityIssue.EXACT_ALARMS_DISABLED -> ReliabilityTexts(
            Res.string.issue_alarms, Res.string.issue_alarms_ok, Res.string.issue_alarms_bad,
            Res.string.issue_alarms_fix, Icons.Rounded.Alarm,
        )
        ReliabilityIssue.BATTERY_RESTRICTED -> ReliabilityTexts(
            Res.string.issue_battery, Res.string.issue_battery_ok, Res.string.issue_battery_bad,
            Res.string.issue_battery_fix, Icons.Rounded.BatteryAlert,
        )
    }

/** Предупреждение в списке. Скрыть нельзя: без этого напоминания могут потеряться. */
@Composable
fun ReliabilityNotice(issue: ReliabilityIssue, onFix: () -> Unit, modifier: Modifier = Modifier) {
    val texts = issue.texts
    NoticeCard(stringResource(texts.title), stringResource(texts.bad), stringResource(texts.fix), onFix, modifier, texts.icon)
}
