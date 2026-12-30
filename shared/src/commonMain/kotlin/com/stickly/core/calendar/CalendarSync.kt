package com.stickly.core.calendar

import com.stickly.core.model.Place
import com.stickly.core.model.Reminder
import com.stickly.core.model.ReminderColor
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** Одно событие (или одно повторение) из календаря телефона. */
data class CalendarEvent(
    val id: Long,
    val title: String,
    val notes: String = "",
    val location: String = "",
    /** Местные дата и время начала; у события на весь день время не важно. */
    val start: LocalDateTime,
    val end: Instant,
    val allDay: Boolean = false,
    val repeating: Boolean = false,
    /** За сколько минут предупредить: первое напоминание самого события. */
    val leadMinutes: Int = 0,
)

/**
 * Связь напоминания с событием: «cal:12» или «cal:12:2027-01-05» у повторяющегося, затем «#» и отпечаток того,
 * что пришло из календаря. По отпечатку видно, что поменялось в самом событии, а правки в Stickly не затираются.
 */
object EventOrigin {
    fun key(event: CalendarEvent) = "cal:${event.id}" + if (event.repeating) ":${event.start.date}" else ""
    fun keyOf(reminder: Reminder): String? = reminder.origin?.substringBefore('#')

    fun of(event: CalendarEvent): String = key(event) + "#" + with(event) {
        // Своя свёртка: hashCode строки одинаков на всех платформах, а класса — нет.
        listOf(title, notes, location, start.toString(), allDay.toString(), leadMinutes.toString()).joinToString("\u0000").hashCode().toString(36)
    }
}

data class CalendarPlan(val save: List<Reminder>, val drop: List<Long>)

/** Чистое решение, что создать, поправить и убрать. Висящее само никогда не снимается. */
object CalendarPlanner {
    val WINDOW = 60.days
    private val MORNING = LocalTime(9, 0)

    fun plan(events: List<CalendarEvent>, reminders: List<Reminder>, skipped: Set<String>, now: Instant, zone: TimeZone): CalendarPlan {
        val known = reminders.mapNotNull { r -> EventOrigin.keyOf(r)?.let { it to r } }.toMap()
        // То, что уже есть в Stickly само по себе (например, отправлено отсюда в календарь), второй раз не нужно.
        val own = reminders.filter { it.origin == null }.mapTo(HashSet()) { it.title.trim().lowercase() to it.startDate }
        val wanted = events.filter { it.title.isNotBlank() }.sortedBy { it.start }.groupBy { it.id }.values.mapNotNull { list ->
            // У повторяющегося — только ближайшее незакрытое: иначе ежедневная планёрка заняла бы весь список.
            list.firstOrNull { e ->
                val key = EventOrigin.key(e)
                val r = known[key]
                key !in skipped && if (r != null) r.next != null || !e.repeating
                else e.end > now && (e.title.trim().lowercase() to e.start.date) !in own
            }
        }
        val save = wanted.mapNotNull { e ->
            val old = known[EventOrigin.key(e)]
            val origin = EventOrigin.of(e)
            when {
                old == null -> e.toReminder(Reminder(title = "", color = ReminderColor.SKY, startDate = e.start.date, time = MORNING, createdAt = now), origin)
                old.origin != origin -> e.toReminder(old, origin)
                else -> null
            }
        }
        val alive = events.mapTo(HashSet()) { EventOrigin.key(it) }
        val today = now.toLocalDateTime(zone).date
        val drop = known.filter { (key, r) ->
            val next = r.next
            key !in alive && next != null && r.heldThrough == null && r.snoozedUntil == null &&
                next.date >= today && next.toInstant(zone) > now && next.toInstant(zone) < now + WINDOW - 1.days
        }.map { it.value.id }
        return CalendarPlan(save, drop)
    }

    private fun CalendarEvent.toReminder(base: Reminder, origin: String) = base.copy(
        title = title.trim().replace('\n', ' ').take(200),
        notes = notes.trim().take(2000),
        startDate = start.date,
        time = if (allDay) MORNING else start.time,
        allDay = allDay,
        leadMinutes = if (allDay) 0 else leadMinutes,
        recurrence = null,
        place = if (location.isBlank()) base.place else if (base.place?.name == location.trim()) base.place else Place(location.trim()),
        origin = origin,
    )
}
