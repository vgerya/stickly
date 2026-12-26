package com.stickly.app

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import com.stickly.app.platform.Intents
import com.stickly.app.platform.TestApp
import com.stickly.app.platform.reminder
import com.stickly.ui.DeepLink
import com.stickly.ui.ReliabilityIssue
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApp::class, qualifiers = "ru")
class MainActivityTest {
    private val app get() = RuntimeEnvironment.getApplication() as TestApp

    @Before fun resources() = initComposeResources()

    /** Только create: на видимом экране интерфейс сразу обработает ссылку, и проверять будет нечего. */
    private fun launch(link: DeepLink?, state: Bundle? = null) =
        Robolectric.buildActivity(MainActivity::class.java, Intents.activityIntent(app, link)).create(state ?: Bundle.EMPTY)

    private fun controller(link: DeepLink?) =
        Robolectric.buildActivity(MainActivity::class.java, Intents.activityIntent(app, link))

    @Test fun `ссылка из intent и из onNewIntent`() {
        val c = controller(DeepLink.Snooze(7)).create()
        assertEquals(DeepLink.Snooze(7), c.get().deepLink)
        c.get().consumeDeepLink()
        c.newIntent(Intents.activityIntent(app, DeepLink.Open(8)))
        assertEquals(DeepLink.Open(8), c.get().deepLink)
    }

    @Test fun `обработанная ссылка не срабатывает после пересоздания, необработанная сохраняется`() {
        val c = controller(DeepLink.New()).create()
        val pending = Bundle().also { c.saveInstanceState(it) }
        assertEquals(DeepLink.New(), launch(DeepLink.New(), pending).get().deepLink)
        c.get().consumeDeepLink()
        val handled = Bundle().also { c.saveInstanceState(it) }
        assertNull(launch(DeepLink.New(), handled).get().deepLink)
    }

    @Test fun `открытие приложения возвращает напоминания в шторку`() {
        kotlinx.coroutines.runBlocking { app.repository.save(reminder(1)) }
        controller(null).setup()
        assertEquals(1, app.getSystemService(NotificationManager::class.java).activeNotifications.size)
    }

    @Test fun `системный запрос не закрывает собой объяснение, его вызывает кнопка`() {
        val activity = controller(null).setup().get()
        assertNull(shadowOf(activity).lastRequestedPermission)
        assertTrue(activity.requestNotifications())
        assertEquals(
            listOf(Manifest.permission.POST_NOTIFICATIONS),
            shadowOf(activity).lastRequestedPermission?.requestedPermissions?.toList(),
        )
    }

    @Test fun `проблемы надёжности находятся и ведут в настройки`() {
        val bridge = AndroidPlatformBridge(app) { false }
        assertFalse(ReliabilityIssue.BATTERY_RESTRICTED in bridge.reliabilityIssues())

        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        ShadowBuild.setManufacturer("samsung")
        val issues = bridge.reliabilityIssues()
        assertTrue(ReliabilityIssue.NOTIFICATIONS_DISABLED in issues)
        assertTrue(ReliabilityIssue.BATTERY_RESTRICTED in issues)

        bridge.fix(ReliabilityIssue.BATTERY_RESTRICTED)
        assertEquals(
            Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, shadowOf(app).nextStartedActivity.action,
        )
        bridge.fix(ReliabilityIssue.NOTIFICATIONS_DISABLED)
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, shadowOf(app).nextStartedActivity.action)

        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, true)
        assertFalse(ReliabilityIssue.BATTERY_RESTRICTED in bridge.reliabilityIssues())
    }

    @Test fun `выключенный канал — тоже проблема, чинится в настройках канала`() {
        val bridge = AndroidPlatformBridge(app) { false }
        assertFalse(ReliabilityIssue.NOTIFICATIONS_DISABLED in bridge.reliabilityIssues())
        app.getSystemService(NotificationManager::class.java)
            .getNotificationChannel("reminders").importance = NotificationManager.IMPORTANCE_NONE
        assertTrue(ReliabilityIssue.NOTIFICATIONS_DISABLED in bridge.reliabilityIssues())
        bridge.fix(ReliabilityIssue.NOTIFICATIONS_DISABLED)
        val opened = shadowOf(app).nextStartedActivity
        assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, opened.action)
        assertEquals("reminders", opened.getStringExtra(Settings.EXTRA_CHANNEL_ID))
    }

    @Test fun `если экрана настроек нет, открывается страница приложения`() {
        shadowOf(app).checkActivities(true)
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        val filter = android.content.IntentFilter(details.action).apply {
            addDataScheme("package"); addCategory(Intent.CATEGORY_DEFAULT)
        }
        val component = android.content.ComponentName("com.android.settings", "Details")
        shadowOf(app.packageManager).addActivityIfNotPresent(component)
        shadowOf(app.packageManager).addIntentFilterForActivity(component, filter)
        AndroidPlatformBridge(app) { false }.fix(ReliabilityIssue.BATTERY_RESTRICTED)
        assertEquals(details.action, shadowOf(app).nextStartedActivity.action)
    }
}
