package com.stickly.app.widget

import android.app.AlarmManager
import android.app.NotificationManager
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.View
import android.view.View.MeasureSpec
import android.widget.ListView
import android.widget.TextView
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.stickly.app.R
import com.stickly.app.initComposeResources
import com.stickly.app.platform.AndroidReminderPlatform
import com.stickly.app.platform.Intents
import com.stickly.app.platform.NOON
import com.stickly.app.platform.TestApp
import com.stickly.app.platform.UTC
import com.stickly.app.platform.Widgets
import com.stickly.app.platform.reminder
import com.stickly.core.model.Folder
import com.stickly.core.model.Frequency
import com.stickly.core.model.Recurrence
import com.stickly.core.model.Reminder
import com.stickly.core.model.ReminderColor
import com.stickly.core.widget.widgetContent
import com.stickly.ui.DeepLink
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApp::class, qualifiers = "ru-w412dp-h915dp-420dpi")
class WidgetTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val app get() = RuntimeEnvironment.getApplication() as TestApp
    private val widgets get() = AppWidgetManager.getInstance(app)
    private val now get() = app.clock.now

    @Before fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        initComposeResources()
    }

    private fun put(vararg r: Reminder) = runBlocking { r.forEach { app.repository.save(it) }; app.graph.service.resync() }
    private fun daily(id: Long) = reminder(id).copy(recurrence = Recurrence.Rule(Frequency.DAILY))
    private fun place(): Int = shadowOf(widgets).createWidget(ReminderWidgetProvider::class.java, R.layout.widget_list)

    /** То, что сейчас нарисовал бы лаунчер. */
    private fun shown(id: Int, form: WidgetForm = WidgetForm.LIST): View = runBlocking {
        val content = widgetContent(app.repository.getAll(), app.repository.getFolders(), WidgetChoices(app)[id], now, UTC)
        val host = AppWidgetHostView(app)
        host.addView(WidgetRenderer(app, now, UTC, app.offers.current(app.repository.getAll(), now)).render(id, content, form).apply(app, host))
        host.measure(MeasureSpec.makeMeasureSpec(1000, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(6000, MeasureSpec.EXACTLY))
        host.layout(0, 0, 1000, 6000)
        host
    }

    private fun View.text(id: Int) = findViewById<TextView>(id)?.text?.toString()
    private fun View.rows(): List<View> = findViewById<ListView>(R.id.widget_list).let { l -> (0 until l.childCount).map(l::getChildAt) }
    private fun View.titles() = rows().mapNotNull { it.text(R.id.widget_title) }

    /** Нажать на строку списка так, как это сделает лаунчер, и вернуть Intent, который получит WidgetClickActivity. */
    private fun View.tap(): Intent {
        assertTrue(performClick())
        return assertNotNull(shadowOf(app).nextStartedActivity)
    }

    private fun click(intent: Intent): Intent? {
        val controller = Robolectric.buildActivity(WidgetClickActivity::class.java, intent).create()
        assertTrue(controller.get().isFinishing)
        return shadowOf(app).nextStartedActivity
    }

    /** Доставить последний broadcast приёмнику кнопок. */
    private fun deliver(intent: Intent) {
        assertEquals("com.stickly.app.receiver.ActionReceiver", intent.component!!.className)
        val receiver = com.stickly.app.receiver.ActionReceiver()
        app.registerReceiver(receiver, IntentFilter(intent.action).apply { addDataScheme("stickly") }, Context.RECEIVER_NOT_EXPORTED)
        app.sendBroadcast(Intent(intent).setComponent(null))
        ShadowLooper.idleMainLooper()
        app.unregisterReceiver(receiver)
    }

    @Test fun `висящие сверху, ближайшие ниже, время и пропущенные видны`() {
        app.clock.now += 2.days
        val id = place()
        put(daily(1), reminder(2, LocalDateTime(2026, 3, 12, 18, 0)), reminder(3, LocalDateTime(2026, 3, 13, 9, 0)))
        val view = shown(id)
        assertEquals("Висят: 1", view.text(R.id.widget_heading))
        assertEquals(listOf("Напоминание 1", "Напоминание 2", "Напоминание 3"), view.titles())
        assertEquals("Ближайшие", view.rows()[1].text(R.id.widget_section))
        assertEquals("Сегодня, 12:00", view.rows()[0].text(R.id.widget_time))
        assertEquals("Завтра, 09:00", view.rows()[3].text(R.id.widget_time))
    }

    @Test fun `узкому виджету хватает названий, одной строке — главного`() {
        val id = place()
        put(reminder(1), reminder(2, LocalDateTime(2026, 3, 10, 18, 0)))
        assertNull(shown(id, WidgetForm.LIST_NARROW).rows()[0].text(R.id.widget_time))
        assertEquals("Напоминание 1", shown(id, WidgetForm.SINGLE).text(R.id.widget_title))
        assertEquals("Сегодня, 12:00", shown(id, WidgetForm.SINGLE).text(R.id.widget_time))
        assertEquals(View.GONE, shown(id, WidgetForm.SINGLE_NARROW).findViewById<View>(R.id.widget_time).visibility)
    }

    @Test fun `группа виджета, удалённая группа показывает всё`() {
        val id = place()
        val folder = runBlocking { app.repository.saveFolder(Folder(name = "Дом", color = ReminderColor.MINT)) }
        put(reminder(1).copy(folderId = folder), reminder(2))
        WidgetChoices(app)[id] = folder
        val chosen = shown(id)
        assertEquals("Дом", chosen.text(R.id.widget_heading))
        assertEquals(listOf("Напоминание 1"), chosen.titles())
        val add = Intents.activityIntent(app, DeepLink.New(folder))
        assertEquals(DeepLink.New(folder), Intents.deepLink(add))
        assertNotEquals(Intents.activity(app, DeepLink.New(folder)), Intents.activity(app, DeepLink.New()))

        runBlocking { app.graph.service.deleteFolder(folder) }
        val all = shown(id)
        assertEquals("Висят: 2", all.text(R.id.widget_heading))
        assertEquals(2, all.titles().size)
    }

    @Test fun `много напоминаний — 25 строк и ссылка на остальные`() {
        val id = place()
        put(*(1L..40L).map { reminder(it) }.toTypedArray())
        val view = shown(id)
        assertEquals("Висят: 40", view.text(R.id.widget_heading))
        assertEquals(26, view.findViewById<ListView>(R.id.widget_list).adapter.count)
        val parcel = android.os.Parcel.obtain()
        val long = "Очень длинное название ".repeat(50)
        runBlocking { (1L..40L).forEach { app.repository.save(reminder(it, title = long)) } }
        val content = runBlocking { widgetContent(app.repository.getAll(), emptyList(), null, now, UTC) }
        WidgetRenderer(app, now, UTC).responsive(id, content).writeToParcel(parcel, 0)
        assertTrue(parcel.dataSize() < 400_000, "RemoteViews: ${parcel.dataSize()} байт")
        parcel.recycle()
    }

    @Test fun `строка открывает своё напоминание, галочка выполняет своё`() {
        val id = place()
        put(reminder(1), reminder(2), reminder(3, LocalDateTime(2026, 3, 10, 18, 0)))
        val rows = shown(id).rows()
        val row = { n: Long -> rows.single { it.text(R.id.widget_title) == "Напоминание $n" } }

        // Нажатие на саму строку приходит не ей, а списку.
        val list = row(3).parent as ListView
        list.performItemClick(row(3), list.getPositionForView(row(3)), 0)
        val open = assertNotNull(shadowOf(app).nextStartedActivity)
        assertEquals(WidgetClickActivity::class.java.name, open.component!!.className)
        assertEquals(DeepLink.Open(3), Intents.deepLink(click(open)))

        val done = row(1).findViewById<View>(R.id.widget_done).tap()
        assertNull(click(done))
        deliver(shadowOf(app).broadcastIntents.last { it.action == Intents.WIDGET_DONE })
        assertNull(app.stored(1)!!.next)
        assertNotNull(app.stored(2)!!.next)
        assertEquals(listOf("Напоминание 2", "Напоминание 3"), shown(id).titles() - "Напоминание 1")
    }

    @Test fun `двойная галочка закрывает только показанное, даже если накопились пропущенные`() {
        app.clock.now += 2.days
        val id = place()
        put(daily(1).copy(heldThrough = null))
        val done = shown(id).rows()[0].findViewById<View>(R.id.widget_done).tap()
        repeat(2) {
            click(done)
            deliver(shadowOf(app).broadcastIntents.last { it.action == Intents.WIDGET_DONE && it.component != null })
        }
        assertEquals(LocalDateTime(2026, 3, 13, 12, 0), app.stored(1)!!.next)
    }

    private fun View.undo(): View? = findViewById(R.id.widget_undo)

    /** Галочка первой строки до конца, как из лаунчера. */
    private fun complete(id: Int) {
        click(shown(id).rows()[0].findViewById<View>(R.id.widget_done).tap())
        deliver(shadowOf(app).broadcastIntents.last { it.action == Intents.WIDGET_DONE && it.component != null })
    }
    private fun undoTap(id: Int): Intent = shown(id).rows().firstNotNullOf { it.undo() }.tap()
    private fun undo(tap: Intent) {
        assertNull(click(tap))
        deliver(shadowOf(app).broadcastIntents.last { it.action == Intents.WIDGET_UNDO && it.component != null })
    }

    @Test fun `после галочки на том же месте предложение отменить, через 10 секунд оно исчезает`() {
        val id = place()
        put(reminder(1), reminder(2), reminder(3))
        complete(id) // верхнее — третье
        val rows = shown(id).rows()
        assertNotNull(rows[0].undo())
        assertEquals(listOf("Напоминание 3", "Напоминание 2", "Напоминание 1"), shown(id).titles())
        assertEquals("Висят: 2", shown(id).text(R.id.widget_heading))
        assertNotNull(shown(id, WidgetForm.LIST_NARROW).rows()[0].undo())

        assertEquals((now + 10.seconds).toEpochMilliseconds() + 1, wakes().single().triggerAtMs)
        app.clock.now += 10.seconds
        runBlocking { app.graph.service.resync() }
        assertEquals(listOf("Напоминание 2", "Напоминание 1"), shown(id).titles())
        assertEquals(LocalDateTime(2026, 3, 11, 0, 0).toInstant(UTC).toEpochMilliseconds() + 1, wakes().single().triggerAtMs)
    }

    @Test fun `отмена возвращает напоминание с накопившимся в шторку без звука, повтор безвреден`() {
        app.clock.now += 2.days
        val id = place()
        put(daily(1))
        val before = app.stored(1)
        val shade = app.getSystemService(NotificationManager::class.java)
        complete(id)
        assertTrue(shade.activeNotifications.isEmpty())
        app.clock.now += 3.seconds
        val tap = undoTap(id)
        repeat(2) { undo(tap) }
        assertEquals(before, app.stored(1))
        assertTrue(runBlocking { app.graph.service.history.first() }.isEmpty())
        assertEquals(android.app.Notification.GROUP_ALERT_SUMMARY, shade.activeNotifications.single().notification.groupAlertBehavior)
        assertTrue(shown(id).rows().none { it.undo() != null })
    }

    @Test fun `второй удар по месту галочки не отменяет выполнение`() {
        val id = place()
        put(reminder(1))
        complete(id)
        app.clock.now += 200.milliseconds
        undo(undoTap(id))
        assertNull(app.stored(1)!!.next)
        assertNotNull(shown(id).rows()[0].undo())
    }

    @Test fun `процесс убит — строка исчезает при обновлении, а нажатая раньше отмена всё равно работает`() {
        val id = place()
        put(reminder(1))
        complete(id)
        app.clock.now += 5.seconds
        val tap = undoTap(id)
        app.offers.remove(1) // память процесса пропала
        assertTrue(shown(id).findViewById<ListView>(R.id.widget_list).visibility == View.GONE)
        undo(tap)
        assertEquals(NOON, app.stored(1)!!.next)
    }

    @Test fun `удалённое и уже возвращённое отменить не предлагают`() {
        val id = place()
        put(reminder(1), reminder(2))
        complete(id)
        runBlocking { app.graph.service.undo(app.graph.service.history.first().single()) }
        assertTrue(shown(id).rows().none { it.undo() != null })
        complete(id)
        runBlocking { app.graph.service.delete(2) }
        assertTrue(shown(id).rows().none { it.undo() != null })
    }

    @Test fun `одна строка тоже предлагает отменить`() {
        val id = place()
        put(reminder(1))
        complete(id)
        val view = shown(id, WidgetForm.SINGLE)
        assertEquals("Напоминание 1", view.text(R.id.widget_title))
        assertEquals("Выполнено", view.text(R.id.widget_time))
        assertEquals("Отменить выполнение: Напоминание 1", view.findViewById<View>(R.id.widget_done).contentDescription)
    }

    @Test fun `все размеры разом получает только лаунчер, который хранит строки сам`() {
        assertEquals(listOf(false, false, false, true, true, true), listOf(26, 30, 31, 32, 33, 36).map(::launcherPicksForm))
    }

    @Test fun `до Android 12L строки подбираются под размер`() {
        assertEquals(WidgetForm.LIST_NARROW, WidgetForm.of(160f, 190f))
        assertEquals(WidgetForm.LIST, WidgetForm.of(350f, 190f))
        assertEquals(WidgetForm.SINGLE_NARROW, WidgetForm.of(160f, 70f))
        assertEquals(WidgetForm.SINGLE, WidgetForm.of(350f, 70f))
    }

    @Test fun `шаблон строк изменяемый, но с явным закрытым компонентом`() {
        val template = Intents.widgetRow(app)
        assertFalse(template.isImmutable)
        val component = shadowOf(template).savedIntent.component!!
        assertFalse(app.packageManager.getActivityInfo(component, 0).exported)
        assertNull(shadowOf(template).savedIntent.action)
    }

    @Test fun `сбой виджета не мешает ни шторке, ни будильнику`() {
        class Broken(val at: String) : Widgets {
            override fun exist() = if (at == "exist") error("сломан") else true
            override fun staleAt(now: Instant, zone: TimeZone) = if (at == "stale") error("сломан") else now + 1.hours
            override suspend fun update(reminders: List<Reminder>, now: Instant, zone: TimeZone) = error("сломан")
        }
        val shade = app.getSystemService(NotificationManager::class.java)
        for (at in listOf("exist", "stale", "update")) {
            shade.cancelAll()
            val platform = AndroidReminderPlatform(app, app.clock, { UTC }, Dispatchers.Unconfined, Broken(at))
            runBlocking { platform.sync(listOf(reminder(1).copy(heldThrough = NOON), reminder(2, LocalDateTime(2026, 3, 10, 13, 0)))) }
            assertEquals(1, shade.activeNotifications.size, at)
            assertEquals(1, wakes().size, at)
        }
    }

    private fun wakes() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms
        .filter { shadowOf(it.operation).savedIntent.action == Intents.WAKE }

    @Test fun `полночь будит только ради виджета`() {
        put(reminder(1, LocalDateTime(2026, 3, 20, 9, 0)))
        assertEquals(LocalDateTime(2026, 3, 20, 9, 0).toInstant(UTC).toEpochMilliseconds() + 1, wakes().single().triggerAtMs)
        place()
        runBlocking { app.graph.service.resync() }
        assertEquals(LocalDateTime(2026, 3, 11, 0, 0).toInstant(UTC).toEpochMilliseconds() + 1, wakes().single().triggerAtMs)
    }

    @Test fun `выбор группы чистится и переезжает вместе с id`() {
        val choices = WidgetChoices(app)
        choices[1] = 10; choices[2] = 20
        ReminderWidgetProvider().onRestored(app, intArrayOf(1, 2), intArrayOf(2, 3))
        assertEquals(listOf(null, 10L, 20L), listOf(choices[1], choices[2], choices[3]))
        ReminderWidgetProvider().onDeleted(app, intArrayOf(2, 3))
        assertEquals(listOf<Long?>(null, null), listOf(choices[2], choices[3]))
    }

    @Test fun `настройка отвергает чужой id`() {
        val c = Robolectric.buildActivity(
            WidgetConfigActivity::class.java, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 777),
        ).create()
        assertTrue(c.get().isFinishing)
        assertEquals(android.app.Activity.RESULT_CANCELED, shadowOf(c.get()).resultCode)
    }

    @Test fun `настройка запоминает выбор и подтверждает его лаунчеру`() {
        val id = 5
        shadowOf(widgets).addBoundWidget(
            id, AppWidgetProviderInfo().apply { provider = ComponentName(app, ReminderWidgetProvider::class.java) },
        )
        val folder = runBlocking { app.repository.saveFolder(Folder(name = "Дом")) }
        val scenario = androidx.test.core.app.ActivityScenario.launchActivityForResult<WidgetConfigActivity>(
            Intent(app, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id),
        )
        compose.onNodeWithText("Дом").performClick()
        compose.waitForIdle()
        assertEquals(folder, WidgetChoices(app)[id])
        assertEquals(android.app.Activity.RESULT_OK, scenario.result.resultCode)
        assertEquals(id, scenario.result.resultData.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
    }

    private fun placed(folderId: Long, widgetId: Int) {
        val callback = Intents.widgetPinned(app, folderId)
        assertFalse(callback.isImmutable)
        val intent = Intent(shadowOf(callback).savedIntent).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        assertFalse(app.packageManager.getReceiverInfo(intent.component!!, 0).exported)
        WidgetPinnedReceiver().onReceive(app, intent)
        ShadowLooper.idleMainLooper()
    }

    @Test fun `виджет, добавленный из группы, сразу показывает её`() {
        val folder = runBlocking { app.repository.saveFolder(Folder(name = "Дом")) }
        put(reminder(1).copy(folderId = folder), reminder(2))
        shadowOf(widgets).addBoundWidget(
            5, AppWidgetProviderInfo().apply { provider = ComponentName(app, ReminderWidgetProvider::class.java) },
        )
        placed(folder, 5)
        assertEquals(folder, WidgetChoices(app)[5])
        assertEquals("Дом", shown(5).text(R.id.widget_heading))
        assertEquals(listOf("Напоминание 1"), shown(5).titles())
        assertNotEquals(Intents.widgetPinned(app, 1), Intents.widgetPinned(app, 2))
    }

    @Test fun `чужой или пропавший id группу не получает`() {
        shadowOf(widgets).addBoundWidget(6, AppWidgetProviderInfo().apply { provider = ComponentName("com.other", "Widget") })
        placed(1, 6)
        placed(1, 777)
        placed(1, AppWidgetManager.INVALID_APPWIDGET_ID)
        assertEquals(listOf<Long?>(null, null, null), listOf(6, 777, AppWidgetManager.INVALID_APPWIDGET_ID).map { WidgetChoices(app)[it] })
    }

    @Test fun `образец показывает содержимое группы, пустая группа — обычный образец`() {
        val folder = Folder(1, "Дом")
        val r = reminder(1, title = "Полить цветы").copy(folderId = 1)
        val renderer = WidgetRenderer(app, now, UTC)
        val host = AppWidgetHostView(app)
        val view = assertNotNull(renderer.preview(widgetContent(listOf(r, reminder(2)), listOf(folder), 1, now, UTC))).apply(app, host)
        assertEquals("Дом", view.text(R.id.widget_heading))
        assertEquals("Полить цветы", view.text(R.id.widget_title))
        assertEquals(1, view.findViewById<android.view.ViewGroup>(R.id.widget_preview_rows).childCount)
        assertNull(renderer.preview(widgetContent(emptyList(), listOf(folder), 1, now, UTC)))
    }
}
