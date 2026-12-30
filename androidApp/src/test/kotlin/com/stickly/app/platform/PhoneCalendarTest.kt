package com.stickly.app.platform

import android.Manifest
import android.app.job.JobScheduler
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import com.stickly.app.calendar.AndroidCalendarServices
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Отвечает на те же запросы и в тех же колонках, что и системный календарь. */
class FakeCalendarProvider : ContentProvider() {
    companion object {
        var events = emptyList<Map<String, Any?>>()
        var broken = false
    }
    private val calendars = listOf(
        mapOf(Calendars._ID to 1L, Calendars.CALENDAR_DISPLAY_NAME to "Мой", Calendars.ACCOUNT_NAME to "a@gmail.com", Calendars.CALENDAR_COLOR to 1, Calendars.IS_PRIMARY to 1, Calendars.OWNER_ACCOUNT to "a@gmail.com"),
        mapOf(Calendars._ID to 2L, Calendars.CALENDAR_DISPLAY_NAME to "Праздники", Calendars.ACCOUNT_NAME to "a@gmail.com", Calendars.CALENDAR_COLOR to 2, Calendars.IS_PRIMARY to 0, Calendars.OWNER_ACCOUNT to "holidays"),
    )
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor? {
        val rows = when (uri.pathSegments.first()) {
            "calendars" -> calendars
            "instances" -> if (broken) return null else events.filter { "${it[Instances.CALENDAR_ID]}" in selection!!.substringAfter('(').substringBefore(')').split(',') }
            "reminders" -> listOf(mapOf("minutes" to 30), mapOf("minutes" to 10))
            else -> error("$uri")
        }
        return MatrixCursor(projection!!).apply { rows.forEach { row -> addRow(projection.map { row[it] }) } }
    }
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApp::class)
class PhoneCalendarTest {
    private val app = RuntimeEnvironment.getApplication() as TestApp
    private val zone = TimeZone.currentSystemDefault()
    private val tomorrow = (app.clock.now() + 1.days).toLocalDateTime(zone).date
    private val gate = ActivityGate(app)
    private val calendar by lazy { AndroidCalendarServices(app, gate, app.scope, { app.graph.service }, app.clock) }

    private fun event(id: Long, title: String, begin: Instant, calendarId: Long = 1, vararg more: Pair<String, Any?>) = mapOf(
        Instances.EVENT_ID to id, Instances.TITLE to title, Instances.CALENDAR_ID to calendarId, Instances.BEGIN to begin.toEpochMilliseconds(),
        Instances.END to (begin + 1.hours).toEpochMilliseconds(), Instances.ALL_DAY to 0, Instances.HAS_ALARM to 0, *more,
    )
    private fun titles() = runBlocking { app.repository.getAll() }.filter { it.next != null }.map { it.title }.sorted()

    @Before fun calendarOnPhone() {
        Robolectric.setupContentProvider(FakeCalendarProvider::class.java, "com.android.calendar")
        FakeCalendarProvider.broken = false
        FakeCalendarProvider.events = emptyList()
    }

    @Test fun `события становятся напоминаниями`() = runBlocking<Unit> {
        assertFalse(calendar.connect()) // без разрешения и экрана
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)
        val nine = tomorrow.atStartOfDayIn(zone) + 9.hours
        FakeCalendarProvider.events = listOf(
            event(1, "Оплатить интернет", nine, more = arrayOf(Instances.HAS_ALARM to 1, Instances.DESCRIPTION to "<b>Счёт</b> 42", Instances.EVENT_LOCATION to "Банк")),
            event(2, "Отпуск", tomorrow.atStartOfDayIn(TimeZone.UTC), more = arrayOf(Instances.ALL_DAY to 1, Instances.END to (tomorrow.atStartOfDayIn(TimeZone.UTC) + 1.days).toEpochMilliseconds())),
            event(3, "Отказался", nine, more = arrayOf(Instances.SELF_ATTENDEE_STATUS to 2)),
            event(4, "Отменено", nine, more = arrayOf(Instances.STATUS to Events.STATUS_CANCELED)),
            event(5, "День моряка", nine, calendarId = 2),
        )
        assertTrue(calendar.connect())
        assertEquals(listOf("Оплатить интернет", "Отпуск"), titles())
        val all = app.repository.getAll()
        val pay = all.single { it.title == "Оплатить интернет" }
        assertEquals(tomorrow to LocalTime(9, 0), pay.next!!.date to pay.next!!.time)
        assertEquals(listOf<Any?>(10, "Счёт 42", "Банк"), listOf(pay.leadMinutes, pay.notes, pay.place?.name))
        // Полночь UTC — это та же дата, а не вчерашняя.
        all.single { it.title == "Отпуск" }.let { assertEquals(tomorrow, it.startDate); assertTrue(it.allDay) }
        assertEquals(listOf(true, false), calendar.link.value.calendars.map { it.selected })
        assertEquals(2, app.getSystemService(JobScheduler::class.java).allPendingJobs.size)

        // Календарь не ответил — ничего не пропало.
        FakeCalendarProvider.broken = true
        calendar.sync()
        assertEquals(2, titles().size)
        FakeCalendarProvider.broken = false
        FakeCalendarProvider.events = FakeCalendarProvider.events.drop(1)
        calendar.sync()
        assertEquals(listOf("Отпуск"), titles())
    }

    @Test fun `напоминание открывается в календаре готовым событием`() {
        assertTrue(calendar.export(reminder(1)))
        val intent = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_INSERT, intent.action)
        assertEquals(reminder(1).title, intent.getStringExtra(Events.TITLE))
    }
}
