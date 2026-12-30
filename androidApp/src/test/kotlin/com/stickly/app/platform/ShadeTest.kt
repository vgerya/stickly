package com.stickly.app.platform

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.stickly.app.receiver.SystemEventReceiver
import com.stickly.core.engine.SaveFolderResult
import com.stickly.core.model.Folder
import com.stickly.core.model.Frequency
import com.stickly.core.model.Recurrence
import com.stickly.core.model.Reminder
import com.stickly.ui.DeepLink
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDateTime
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApp::class, qualifiers = "ru")
class ShadeTest {
    private val app get() = RuntimeEnvironment.getApplication() as TestApp
    private val manager get() = app.getSystemService(NotificationManager::class.java)
    private val alarms get() = shadowOf(app.getSystemService(AlarmManager::class.java))

    @Before fun allowExact() = ShadowAlarmManager.setCanScheduleExactAlarms(true)

    private fun resync() = runBlocking { app.graph.service.resync() }
    private fun put(vararg r: Reminder) { runBlocking { r.forEach { app.repository.save(it) } }; resync() }
    private fun daily(id: Long) = reminder(id).copy(recurrence = Recurrence.Rule(Frequency.DAILY))
    private fun fireWake() = wakes().single().operation!!.fire()
    private fun shown(): List<StatusBarNotification> = manager.activeNotifications.toList()
    private fun shade(id: Long): Notification? = shown().find { it.tag == "reminder:$id" }?.notification
    private fun advance(d: Duration) { app.clock.now += d }
    private fun PendingIntent.fire() {
        assertTrue(shadowOf(this).isBroadcastIntent)
        deliver(shadowOf(this).savedIntent)
    }

    /** Robolectric не доставляет явные broadcast приёмникам из манифеста: проверяем, что приёмник там есть, и подставляем его. */
    private fun deliver(intent: Intent) {
        val component = intent.component!!
        assertTrue(app.packageManager.getReceiverInfo(component, 0).directBootAware)
        val receiver = Class.forName(component.className).getDeclaredConstructor().newInstance() as BroadcastReceiver
        val filter = IntentFilter(intent.action).apply { intent.data?.let { addDataScheme(it.scheme) } }
        app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        app.sendBroadcast(Intent(intent).setComponent(null))
        ShadowLooper.idleMainLooper()
        app.unregisterReceiver(receiver)
    }
    private fun Notification.button(i: Int) = actions[i].actionIntent
    /** Звенит то, что не заглушено через группу и не помечено «только первый раз». */
    private fun Notification.rings() =
        groupAlertBehavior == Notification.GROUP_ALERT_ALL && flags and Notification.FLAG_ONLY_ALERT_ONCE == 0
    private fun safety() = alarms.scheduledAlarms
        .single { shadowOf(it.operation).savedIntent.action == Intents.SAFETY }
    private fun wakes() = alarms.scheduledAlarms
        .filter { shadowOf(it.operation).savedIntent.action == Intents.WAKE }

    @Test fun `наступившее висит, будущее нет`() {
        put(reminder(1, notes = "молоко\nхлеб"), reminder(2, LocalDateTime(2026, 3, 10, 13, 0)))
        assertEquals(listOf("reminder:1"), shown().map { it.tag })
        val n = shade(1)!!
        assertTrue(n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertTrue(n.flags and Notification.FLAG_AUTO_CANCEL == 0)
        assertNotNull(n.deleteIntent)
        assertEquals(3, n.actions.size)
        assertContains(n.extras.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT).toString(), "молоко\nхлеб")
        assertContains(n.extras.getCharSequence(Notification.EXTRA_TEXT).toString(), "12:00")
        assertTrue(n.rings())
        assertEquals(NotificationManager.IMPORTANCE_HIGH, manager.getNotificationChannel(n.channelId).importance)
    }

    @Test fun `смахнутое возвращается без звука`() {
        put(reminder(1))
        val deleted = shade(1)!!.deleteIntent
        manager.cancel("reminder:1", AndroidReminderPlatform.NOTIFICATION_ID)
        assertNull(shade(1))
        deleted.fire()
        assertFalse(assertNotNull(shade(1)).rings())
    }

    @Test fun `повторная синхронизация ничего не перевыпускает`() {
        put(reminder(1))
        // Перевыпуск был бы бесшумным, поэтому уцелевший «звонкий» флаг доказывает, что его не было.
        resync()
        assertTrue(shade(1)!!.rings())
    }

    @Test fun `Выполнено снимает, а повторное нажатие и устаревшая кнопка безвредны`() {
        put(reminder(1))
        val done = shade(1)!!.button(0)
        done.fire()
        assertNull(shade(1))
        assertNull(app.stored(1)!!.next)
        // Повторяющееся уже перешло на завтра: второе нажатие не должно закрыть и завтрашнее.
        val tomorrow = reminder(1, LocalDateTime(2026, 3, 11, 12, 0))
        runBlocking { app.repository.save(tomorrow) }
        done.fire()
        assertEquals(tomorrow, app.stored(1)!!)
    }

    @Test fun `плюс час прячет и возвращает со звуком`() {
        put(reminder(1))
        shade(1)!!.button(1).fire()
        assertNull(shade(1))
        assertEquals(app.clock.now + 1.hours, app.stored(1)!!.snoozedUntil)
        assertEquals((app.clock.now + 1.hours).toEpochMilliseconds() + 1, wakes().single().triggerAtMs)
        advance(1.hours)
        wakes().single().operation!!.fire()
        assertTrue(assertNotNull(shade(1)).rings())
    }

    @Test fun `Отложить открывает приложение на нужном напоминании`() {
        put(reminder(1), reminder(2))
        val pending = shade(2)!!.button(2)
        assertTrue(shadowOf(pending).isActivityIntent)
        assertEquals(DeepLink.Snooze(2), Intents.deepLink(shadowOf(pending).savedIntent))
        assertEquals(DeepLink.Open(1), Intents.deepLink(shadowOf(shade(1)!!.contentIntent).savedIntent))
    }

    @Test fun `кнопки разных напоминаний не путаются`() {
        val far = 1L + (1L shl 32) // тот же Int, что и у 1
        put(reminder(1), reminder(2), reminder(far))
        assertEquals(3, shown().size)
        val all = listOf(1L, 2L, far).flatMap { id ->
            val n = shade(id)!!
            n.actions.map { it.actionIntent } + n.contentIntent + n.deleteIntent
        }
        assertEquals(all.size, all.toSet().size)
        assertTrue(all.all { it.isImmutable })
        shade(1)!!.button(0).fire()
        assertEquals(setOf("reminder:2", "reminder:$far"), shown().map { it.tag }.toSet())
        assertNotEquals(shade(2)!!.group, shade(far)!!.group)
    }

    @Test fun `после перезагрузки всё возвращается бесшумно`() {
        put(reminder(1), reminder(2))
        for (action in listOf(Intent.ACTION_LOCKED_BOOT_COMPLETED, Intent.ACTION_BOOT_COMPLETED)) {
            manager.cancelAll()
            deliver(Intent(app, SystemEventReceiver::class.java).setAction(action))
            assertEquals(2, shown().size, action)
            assertTrue(shown().none { it.notification.rings() })
        }
    }

    @Test fun `все системные события приходят в приёмник, доступный до разблокировки`() {
        for (action in listOf(
            Intent.ACTION_LOCKED_BOOT_COMPLETED, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )) {
            val found = app.packageManager.queryBroadcastReceivers(Intent(action).setPackage(app.packageName), 0)
            val info = found.single { it.activityInfo.name == SystemEventReceiver::class.java.name }.activityInfo
            assertTrue(info.directBootAware, action)
            assertFalse(info.exported, action)
        }
    }

    @Test fun `один точный будильник на ближайшее`() {
        put(
            reminder(1, LocalDateTime(2026, 3, 10, 15, 0)),
            reminder(2, LocalDateTime(2026, 3, 10, 13, 0)),
            reminder(3, LocalDateTime(2026, 3, 12, 13, 0)),
        )
        assertEquals((app.clock.now + 1.hours).toEpochMilliseconds() + 1, wakes().single().triggerAtMs)
        assertEquals(2, alarms.scheduledAlarms.size) // + страховочный
        runBlocking { (1L..3L).forEach { app.repository.delete(it) } }
        resync()
        assertTrue(wakes().isEmpty())
    }

    @Test fun `без разрешения на точные будильники всё равно проснётся`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        put(reminder(1, LocalDateTime(2026, 3, 10, 13, 0)))
        assertEquals(1, wakes().size)
    }

    @Test fun `очень далёкая дата достигается переходами`() {
        put(reminder(1, LocalDateTime(9999, 12, 31, 23, 59)))
        assertEquals((app.clock.now + 30.days).toEpochMilliseconds() + 1, wakes().single().triggerAtMs)
    }

    @Test fun `пропущенные копятся, новое повторение звенит`() {
        put(daily(1))
        advance(2.days)
        wakes().single().operation!!.fire()
        val n = shade(1)!!
        assertContains(n.extras.getCharSequence(Notification.EXTRA_TEXT).toString(), "пропущено: 2")
        assertTrue(n.rings())
        assertEquals(1, shown().size)
        assertEquals((app.clock.now + 1.days).toEpochMilliseconds() + 1, wakes().single().triggerAtMs)
    }

    @Test fun `больше лимита — 45 и сводка, сводка тоже возвращается`() {
        put(*(1L..60L).map { reminder(it) }.toTypedArray())
        assertEquals(46, shown().size)
        val overflow = shown().single { it.tag == AndroidReminderPlatform.OVERFLOW_TAG }.notification
        assertContains(overflow.extras.getCharSequence(Notification.EXTRA_TITLE).toString(), "15 напоминаний")
        manager.cancel(AndroidReminderPlatform.OVERFLOW_TAG, AndroidReminderPlatform.NOTIFICATION_ID)
        overflow.deleteIntent.fire()
        assertEquals(46, shown().size)
    }

    @Test fun `пока уведомления запрещены, звонок не тратится`() {
        shadowOf(manager).setNotificationsEnabled(false)
        put(reminder(1), reminder(2, LocalDateTime(2026, 3, 10, 13, 0)))
        assertTrue(shown().isEmpty())
        assertEquals(1, wakes().size)
        shadowOf(manager).setNotificationsEnabled(true)
        resync()
        assertTrue(shade(1)!!.rings())
    }

    @Test fun `ошибка базы не роняет приёмник и назначает повтор`() {
        put(reminder(1))
        app.repository.failing = true
        shade(1)!!.deleteIntent.fire()
        assertTrue(safety().triggerAtMs <= System.currentTimeMillis() + 15.minutes.inWholeMilliseconds)
        assertNotNull(shade(1))
    }

    @Test fun `память о звонках лежит в device-protected хранилище`() {
        put(reminder(1))
        val store = RingStore(app).load()
        assertEquals(NOON, store.getValue(1).occurrence)
        val prefs = app.createDeviceProtectedStorageContext().getSharedPreferences("stickly_rings", Context.MODE_PRIVATE)
        assertEquals(1, prefs.all.size)
    }

    @Test fun `пока висит — сверка каждые 15 минут, она бесшумно возвращает пропавшее и ставит следующую`() {
        put(reminder(1), reminder(2))
        repeat(3) {
            assertEquals((app.clock.now + 15.minutes).toEpochMilliseconds(), safety().triggerAtMs)
            assertEquals(AlarmManager.RTC_WAKEUP, safety().type)
            manager.cancel("reminder:1", AndroidReminderPlatform.NOTIFICATION_ID) // пропало без deleteIntent
            advance(15.minutes)
            safety().operation!!.fire()
            assertFalse(assertNotNull(shade(1)).rings())
            assertNotNull(shade(2))
        }
    }

    @Test fun `когда ничего не висит, сверка редкая и не мешает основному будильнику`() {
        put(reminder(1, LocalDateTime(2026, 3, 10, 13, 0)))
        // Срок через час, страховка — сразу после него.
        assertEquals((app.clock.now + 1.hours + 2.minutes).toEpochMilliseconds(), safety().triggerAtMs)
        assertEquals(1, wakes().size)
        assertNotEquals(wakes().single().operation, safety().operation)
        put(reminder(1, LocalDateTime(2026, 3, 15, 13, 0)))
        assertEquals((app.clock.now + 12.hours).toEpochMilliseconds(), safety().triggerAtMs)
    }

    @Test fun `процесс убили посреди обработки — сверка повторится через две минуты и с запасом времени`() {
        put(reminder(1))
        app.retrySoon() // приёмник делает это до любой работы
        assertTrue(safety().triggerAtMs <= System.currentTimeMillis() + 2.minutes.inWholeMilliseconds)
        // Срочному broadcast система даёт 10 секунд вместе с холодным стартом: страховка не должна быть срочной.
        assertEquals(0, shadowOf(safety().operation).savedIntent.flags and Intent.FLAG_RECEIVER_FOREGROUND)
        safety().operation!!.fire()
        assertEquals((app.clock.now + 15.minutes).toEpochMilliseconds(), safety().triggerAtMs)
    }

    @Test fun `сбой базы не снимает висящее ни в одном приёмнике`() {
        put(reminder(1), reminder(2))
        app.repository.failing = true
        safety().operation!!.fire()
        deliver(Intent(app, SystemEventReceiver::class.java).setAction(Intent.ACTION_BOOT_COMPLETED))
        app.resync()
        assertEquals(2, shown().size)
        app.repository.failing = false
        manager.cancelAll()
        safety().operation!!.fire()
        assertEquals(2, shown().size)
    }

    @Test fun `перевод часов назад не снимает висящее, выполнить и отложить по-прежнему можно`() {
        put(reminder(1), reminder(2))
        advance(-(3.days))
        deliver(Intent(app, SystemEventReceiver::class.java).setAction(Intent.ACTION_TIME_CHANGED))
        assertEquals(2, shown().size)
        manager.cancelAll()
        deliver(Intent(app, SystemEventReceiver::class.java).setAction(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(2, shown().size)
        assertTrue(shown().none { it.notification.rings() })
        shade(1)!!.button(0).fire()
        shade(2)!!.button(1).fire()
        assertTrue(shown().isEmpty())
    }

    @Test fun `вернувшееся из отложенного тоже переживает перевод часов, а перенос на будущее снимает`() {
        put(reminder(1))
        shade(1)!!.button(1).fire()
        advance(1.hours)
        resync()
        advance(-(2.hours))
        resync()
        assertNotNull(shade(1))
        put(reminder(1, LocalDateTime(2026, 3, 11, 9, 0)))
        assertNull(shade(1))
    }

    @Test fun `отложенное до понедельника ежедневное повисает на следующий день со звуком`() {
        put(daily(1))
        runBlocking { app.graph.service.snooze(1, app.clock.now + 5.days) }
        assertNull(shade(1))
        advance(1.days)
        fireWake()
        val n = assertNotNull(shade(1))
        assertTrue(n.rings())
        assertContains(n.extras.getCharSequence(Notification.EXTRA_TEXT).toString(), "11 мар")
        assertContains(n.extras.getCharSequence(Notification.EXTRA_TEXT).toString(), "пропущено: 1")
    }

    @Test fun `закреплённое заранее звенит ещё раз в момент события и только один`() {
        put(reminder(1).copy(startDate = NOON.date, next = LocalDateTime(2026, 3, 10, 13, 0), leadMinutes = 60))
        assertTrue(shade(1)!!.rings())
        shade(1)!!.deleteIntent.fire() // бесшумный перевыпуск, чтобы отличить следующий звонок
        assertFalse(shade(1)!!.rings())
        advance(1.hours)
        fireWake()
        assertTrue(shade(1)!!.rings())
        shade(1)!!.deleteIntent.fire()
        assertFalse(shade(1)!!.rings())
    }

    @Test fun `после перевода часов назад одно Выполнено закрывает всё удержанное`() {
        put(daily(1))
        advance(1.days)
        fireWake()
        advance(-(30.hours))
        deliver(Intent(app, SystemEventReceiver::class.java).setAction(Intent.ACTION_TIME_CHANGED))
        assertContains(shade(1)!!.extras.getCharSequence(Notification.EXTRA_TEXT).toString(), "пропущено: 1")
        shade(1)!!.button(0).fire()
        assertNull(shade(1))
        assertEquals(LocalDateTime(2026, 3, 12, 12, 0), app.stored(1)!!.next)
    }

    @Test fun `смахнутое возвращается ещё до обращения к базе`() {
        put(daily(1))
        advance(1.days)
        fireWake()
        val before = shade(1)!!
        val intent = shadowOf(before.deleteIntent).savedIntent
        manager.cancelAll()
        AndroidReminderPlatform.repostDismissed(app, intent)
        val quick = assertNotNull(shade(1))
        assertFalse(quick.rings())
        assertEquals(
            before.extras.getString(ReminderNotifications.EXTRA_KEY), quick.extras.getString(ReminderNotifications.EXTRA_KEY),
        )
        quick.button(0).fire()
        assertNull(shade(1))
        assertEquals(LocalDateTime(2026, 3, 12, 12, 0), app.stored(1)!!.next)
    }

    @Test fun `до приёмников не запускается ничего тяжёлого`() {
        val info = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PROVIDERS or PackageManager.GET_META_DATA)
        val providers = info.providers.orEmpty().associate { it.name.substringAfterLast('.') to it.metaData }
        assertEquals(setOf("AndroidContextProvider", "FileProvider", "InitializationProvider", "SoundProvider"), providers.keys)
        assertEquals(
            setOf("androidx.profileinstaller.ProfileInstallerInitializer"), providers["InitializationProvider"]!!.keySet().toSet(),
        )
    }

    @Test fun `удаление группы и перенос не снимают висящее и не звенят`() {
        put(reminder(1), daily(2))
        val service = app.graph.service
        runBlocking {
            val folder = (service.saveFolder(Folder(name = "Дом")) as SaveFolderResult.Saved).id
            service.moveToFolder(listOf(1, 2), folder)
            assertEquals(2, shown().size)
            val deleted = service.deleteFolder(folder)!!
            assertEquals(setOf("reminder:1", "reminder:2"), shown().map { it.tag }.toSet())
            assertTrue(shown().none { it.notification.rings() })
            service.restoreFolder(deleted)
            assertEquals(setOf("reminder:1", "reminder:2"), shown().map { it.tag }.toSet())
            assertEquals(folder, app.stored(1)!!.folderId)
        }
        shade(1)!!.button(0).fire()
        assertNull(shade(1))
    }
}
