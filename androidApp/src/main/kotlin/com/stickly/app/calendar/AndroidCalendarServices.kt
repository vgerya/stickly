package com.stickly.app.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.util.Log
import androidx.core.content.edit
import com.stickly.app.platform.ActivityGate
import com.stickly.core.calendar.CalendarEvent
import com.stickly.core.calendar.CalendarPlanner
import com.stickly.core.engine.ReminderService
import com.stickly.core.model.Reminder
import com.stickly.ui.calendar.CalendarLink
import com.stickly.ui.calendar.CalendarServices
import com.stickly.ui.calendar.PhoneCalendar
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** Чтение календаря телефона. Сами в него не пишем: событие из напоминания сохраняет пользователь. */
class AndroidCalendarServices(
    private val context: Context, private val gate: ActivityGate, private val scope: CoroutineScope,
    private val service: () -> ReminderService, private val clock: Clock = Clock.System,
) : CalendarServices {
    private val prefs by lazy { context.getSharedPreferences("stickly_calendar", Context.MODE_PRIVATE) }
    private val state = MutableStateFlow(CalendarLink())
    private val mutex = Mutex()

    override val link: StateFlow<CalendarLink> get() = state

    /** null — не подключали; пустой набор — подключено, но всё выключено. */
    private var chosen: Set<Long>?
        get() = prefs.getStringSet("calendars", null)?.mapNotNullTo(HashSet()) { it.toLongOrNull() }
        set(value) = prefs.edit(commit = true) { if (value == null) remove("calendars") else putStringSet("calendars", value.mapTo(HashSet()) { it.toString() }) }

    private fun allowed() = gate.granted(Manifest.permission.READ_CALENDAR)

    override suspend fun connect(): Boolean {
        if (!gate.ask(Manifest.permission.READ_CALENDAR)) return false
        if (chosen == null) chosen = withContext(Dispatchers.IO) {
            val all = calendars(emptySet())
            // Свой основной календарь; праздники и подписки пользователь включит сам.
            all.filter { it.second }.ifEmpty { all.take(1) }.mapTo(HashSet()) { it.first.id }
        }
        sync()
        return true
    }

    override fun disconnect() {
        chosen = null
        CalendarJob.cancel(context)
        scope.launch {
            quietly { mutex.withLock { service().syncCalendar(emptyList()); service().forgetSkippedEvents() } }
            refresh()
        }
    }

    override fun select(calendarId: Long, on: Boolean) {
        val current = chosen ?: return
        chosen = if (on) current + calendarId else current - calendarId
        scope.launch { sync() }
    }

    /** Забрать изменения. Не подключено или доступ отозвали — ничего не трогает. */
    suspend fun sync() {
        val ids = chosen
        if (ids != null && allowed()) {
            quietly {
                mutex.withLock {
                    // null — календарь не ответил: пустой ответ стёр бы всё, что из него пришло.
                    val events = withContext(Dispatchers.IO) { events(ids) }
                    if (events != null) service().syncCalendar(events)
                }
            }
            CalendarJob.schedule(context)
        }
        refresh()
    }

    private suspend fun refresh() = withContext(Dispatchers.IO) {
        val ids = chosen
        state.value = if (ids == null || !allowed()) CalendarLink() else CalendarLink(true, calendars(ids).map { it.first })
    }

    private suspend fun quietly(block: suspend () -> Unit) {
        try { block() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { Log.e("Stickly", "Календарь не сверен", e) }
    }

    /** Календарь и признак «свой основной». */
    private fun calendars(ids: Set<Long>): List<Pair<PhoneCalendar, Boolean>> = runCatching {
        context.contentResolver.query(
            Calendars.CONTENT_URI,
            arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.CALENDAR_COLOR, Calendars.IS_PRIMARY, Calendars.OWNER_ACCOUNT),
            null, null, null,
        )?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val account = c.getString(2).orEmpty()
                    add(PhoneCalendar(id, c.getString(1).orEmpty().ifEmpty { account }, account, c.getInt(3), id in ids) to (c.getInt(4) == 1 || c.getString(5) == account))
                }
            }.sortedWith(compareBy({ it.first.account }, { !it.second }, { it.first.name.lowercase() }))
        }.orEmpty()
    }.onFailure { Log.w("Stickly", "Список календарей не прочитан", it) }.getOrDefault(emptyList())

    private fun events(ids: Set<Long>): List<CalendarEvent>? {
        if (ids.isEmpty()) return emptyList()
        val zone = TimeZone.currentSystemDefault()
        val now = clock.now()
        val from = now.toLocalDateTime(zone).date.atStartOfDayIn(zone)
        val uri = Instances.CONTENT_URI.buildUpon().also {
            // Сутки запаса: событие на весь день хранится по UTC.
            ContentUris.appendId(it, (from - 1.days).toEpochMilliseconds())
            ContentUris.appendId(it, (now + CalendarPlanner.WINDOW).toEpochMilliseconds())
        }.build()
        val columns = arrayOf(
            Instances.EVENT_ID, Instances.TITLE, Instances.DESCRIPTION, Instances.EVENT_LOCATION, Instances.BEGIN, Instances.END,
            Instances.ALL_DAY, Instances.RRULE, Instances.STATUS, Instances.SELF_ATTENDEE_STATUS, Instances.HAS_ALARM, Instances.RDATE,
        )
        val leads = HashMap<Long, Int>()
        return context.contentResolver.query(uri, columns, "${Instances.CALENDAR_ID} IN (${ids.joinToString(",")})", null, Instances.BEGIN)?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    // Отменённое и то, от чего отказались, напоминать не о чем.
                    if (c.getInt(8) == Events.STATUS_CANCELED && !c.isNull(8) || c.getInt(9) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                    val id = c.getLong(0)
                    val allDay = c.getInt(6) == 1
                    val begin = Instant.fromEpochMilliseconds(c.getLong(4))
                    val end = Instant.fromEpochMilliseconds(c.getLong(5))
                    // Событие на весь день записано полуночью UTC, а не местной.
                    val start = if (allDay) begin.toLocalDateTime(TimeZone.UTC).date.atTime(LocalTime(0, 0)) else begin.toLocalDateTime(zone)
                    val finish = if (allDay) end.toLocalDateTime(TimeZone.UTC).toInstant(zone) else end
                    if (finish <= from) continue
                    add(
                        CalendarEvent(
                            id = id, title = c.getString(1).orEmpty(), notes = plain(c.getString(2).orEmpty()), location = c.getString(3).orEmpty(),
                            start = start, end = finish, allDay = allDay, repeating = !c.getString(7).isNullOrEmpty() || !c.getString(11).isNullOrEmpty(),
                            leadMinutes = if (c.getInt(10) == 1 && !allDay) leads.getOrPut(id) { lead(id) } else 0,
                        ),
                    )
                }
            }
        }
    }

    /** Самое позднее напоминание события: повесить ближе к делу. Больше суток — не «заранее», а другой день. */
    private fun lead(eventId: Long): Int = runCatching {
        CalendarContract.Reminders.query(context.contentResolver, eventId, arrayOf(CalendarContract.Reminders.MINUTES)).use { c ->
            buildList { while (c.moveToNext()) add(c.getInt(0)) }.filter { it in 0..24 * 60 }.minOrNull()
        }
    }.getOrNull() ?: 0

    /** Google хранит описание с разметкой. */
    private fun plain(html: String) =
        if ('<' !in html) html else android.text.Html.fromHtml(html, android.text.Html.FROM_HTML_MODE_COMPACT).toString()

    override fun export(reminder: Reminder): Boolean {
        val zone = TimeZone.currentSystemDefault()
        val at = reminder.next ?: reminder.startDate.atTime(reminder.time)
        val begin = if (reminder.allDay) at.date.atStartOfDayIn(TimeZone.UTC) else at.toInstant(zone)
        val intent = Intent(Intent.ACTION_INSERT, Events.CONTENT_URI)
            .putExtra(Events.TITLE, reminder.title)
            .putExtra(Events.DESCRIPTION, reminder.notes)
            .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, reminder.allDay)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin.toEpochMilliseconds())
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, begin.toEpochMilliseconds() + if (reminder.allDay) DAY_MS else HOUR_MS / 2)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        reminder.place?.let { intent.putExtra(Events.EVENT_LOCATION, listOf(it.name, it.address).filter(String::isNotEmpty).joinToString(", ")) }
        return try { context.startActivity(intent); true } catch (_: RuntimeException) { false }
    }

    private companion object { const val HOUR_MS = 3_600_000L; const val DAY_MS = 24 * HOUR_MS }
}
