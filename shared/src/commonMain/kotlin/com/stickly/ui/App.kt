package com.stickly.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.stickly.core.engine.ReminderService

/** Что UI просит у платформы. Реализация — в androidApp / iosApp. */
interface PlatformBridge {
    /** Проблемы, мешающие напоминаниям висеть (разрешения, батарея). Пусто — всё хорошо. */
    fun reliabilityIssues(): List<ReliabilityIssue>
    fun fix(issue: ReliabilityIssue)
}
enum class ReliabilityIssue { NOTIFICATIONS_DISABLED, EXACT_ALARMS_DISABLED, BATTERY_RESTRICTED }

/** Куда открыть приложение извне (тап по уведомлению, ярлык). */
sealed interface DeepLink {
    data class Open(val reminderId: Long) : DeepLink
    data class Snooze(val reminderId: Long) : DeepLink
    data object New : DeepLink
}

@Composable
fun SticklyApp(
    service: ReminderService,
    bridge: PlatformBridge,
    deepLink: DeepLink? = null,
    onDeepLinkHandled: () -> Unit = {},
) { Text("Stickly") }
