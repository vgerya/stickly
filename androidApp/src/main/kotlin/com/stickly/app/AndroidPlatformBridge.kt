package com.stickly.app

import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import com.stickly.app.place.AndroidPlaceServices
import com.stickly.app.platform.ReminderNotifications
import com.stickly.app.platform.WakeScheduler
import com.stickly.app.widget.HomeWidgets
import com.stickly.ui.PlatformBridge
import com.stickly.ui.ReliabilityIssue
import com.stickly.ui.place.PlaceServices
import com.stickly.ui.calendar.CalendarServices
import com.stickly.ui.photo.PhotoServices
import com.stickly.ui.sound.SoundServices
import com.stickly.ui.voice.VoiceServices

/**
 * [requestNotifications] показывает системный запрос разрешения и возвращает true,
 * либо возвращает false, если система его больше не покажет.
 */
class AndroidPlatformBridge(
    private val context: Context,
    private val requestNotifications: () -> Boolean,
) : PlatformBridge {
    private val notifications = ReminderNotifications(context)
    private val wakes = WakeScheduler(context)

    override val appVersion: String?
        get() = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()

    override val canAddWidget: Boolean get() = HomeWidgets.canPin(context)
    override fun addWidget(folderId: Long?) = (context.applicationContext as SticklyApplication).addWidget(folderId)

    override val canChooseLanguage: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    override fun chooseLanguage() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) open(listOf(Intent(Settings.ACTION_APP_LOCALE_SETTINGS, packageUri)))
    }

    override val places: PlaceServices by lazy {
        AndroidPlaceServices(context, app.locationPermission, watch = app.placeWatch, gate = app.gate)
    }

    override val sounds: SoundServices get() = (context.applicationContext as SticklyApplication).sounds

    private val app get() = context.applicationContext as SticklyApplication
    override val photos: PhotoServices get() = app.photos
    override val voice: VoiceServices get() = app.voice
    override val calendar: CalendarServices get() = app.calendar

    override fun reliabilityIssues(): List<ReliabilityIssue> = buildList {
        if (!notifications.canPost()) add(ReliabilityIssue.NOTIFICATIONS_DISABLED)
        if (!wakes.canBeExact()) add(ReliabilityIssue.EXACT_ALARMS_DISABLED)
        if (batteryRestricted()) add(ReliabilityIssue.BATTERY_RESTRICTED)
    }

    override fun fix(issue: ReliabilityIssue) {
        when (issue) {
            ReliabilityIssue.NOTIFICATIONS_DISABLED -> if (!requestNotifications()) open(notificationSettings())
            ReliabilityIssue.EXACT_ALARMS_DISABLED -> open(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    listOf(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri))
                } else {
                    emptyList()
                },
            )
            // Жёсткий запрет фоновой работы снимается только на странице приложения.
            ReliabilityIssue.BATTERY_RESTRICTED -> open(
                if (hardRestricted()) emptyList()
                else listOf(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)),
            )
        }
    }

    private fun notificationSettings(): List<Intent> {
        val app = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        val channel = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, ReminderNotifications.CHANNEL)
        return if (notifications.appEnabled()) listOf(channel, app) else listOf(app)
    }

    /**
     * Обычная «оптимизация» будильникам не мешает, поэтому на чистом Android о ней молчим.
     * Оболочки из [AGGRESSIVE] усыпляют оптимизируемые приложения целиком — там это реальная угроза.
     */
    private fun batteryRestricted(): Boolean = hardRestricted() ||
        Build.MANUFACTURER.lowercase() in AGGRESSIVE &&
        !context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    private fun hardRestricted(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        if (context.getSystemService(ActivityManager::class.java).isBackgroundRestricted) return true
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            context.getSystemService(UsageStatsManager::class.java).appStandbyBucket >=
            UsageStatsManager.STANDBY_BUCKET_RESTRICTED
    }

    private val packageUri: Uri get() = Uri.fromParts("package", context.packageName, null)

    /** Первый экран, который есть на этом устройстве; в конце — страница приложения и общие настройки. */
    private fun open(candidates: List<Intent>) {
        val all = candidates + Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri) +
            Intent(Settings.ACTION_SETTINGS)
        val opened = all.any { intent ->
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (e: RuntimeException) { // ActivityNotFoundException или SecurityException у части прошивок
                Log.w("Stickly", "Нет экрана настроек ${intent.action}", e)
                false
            }
        }
        if (!opened) Log.e("Stickly", "Не открылся ни один экран настроек")
    }

    private companion object {
        val AGGRESSIVE = setOf(
            "samsung", "xiaomi", "redmi", "poco", "huawei", "honor", "oppo", "realme", "oneplus", "vivo", "meizu",
            "tecno", "infinix", "itel", "asus",
        )
    }
}
