package com.stickly.core.shade

import com.stickly.core.model.Recurrence
import com.stickly.core.model.RecurrenceEnd
import com.stickly.core.model.MonthlyMode
import com.stickly.core.model.Reminder
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** Память о том, для чего уже звенели. Переживает перезагрузку. */
data class RingState(
    /** Отпечаток расписания: отличается — напоминание правили. */
    val schedule: String,
    /** Самое позднее повторение, для которого уже звенели. */
    val occurrence: LocalDateTime,
    /** Последнее «отложено до», после которого уже звенели. */
    val snoozedUntil: Instant?,
    val pinned: Boolean,
    /** Само событие [occurrence] уже наступило: при закреплении заранее в этот момент звеним ещё раз. */
    val eventPassed: Boolean,
    /** Когда напоминание исчезло из базы; память хранится ещё сутки ради «Отменить». */
    val missingSince: Instant? = null,
    /** Когда звенели в последний раз: от этого момента считаем повтор звонка. */
    val rangAt: Instant? = null,
)

data class ShadePost(val item: PinnedItem, val alert: Boolean)

data class ShadePlan(
    val posts: List<ShadePost>,
    /** Сколько не поместилось в лимит системы и ушло в сводку. */
    val overflow: Int,
    val rings: Map<Long, RingState>,
    /** Когда пора звенеть повторно. */
    val nextNag: Instant? = null,
)

/** Чистое решение: что показать, что со звуком, что запомнить. */
object ShadePlanner {
    /** [maxVisible] — сколько отдельных уведомлений позволяет показать система. */
    fun plan(
        reminders: List<Reminder>,
        snapshot: ShadeSnapshot,
        rings: Map<Long, RingState>,
        now: Instant,
        maxVisible: Int,
    ): ShadePlan {
        val pinned = snapshot.pinned.associateBy { it.reminder.id }
        val trusted = rings.filterNot { (id, state) -> pinned[id]?.let { state.isFromFuture(it, now) } ?: false }
        return decide(reminders, snapshot, trusted, now, maxVisible)
    }

    /**
     * Часы временно убегали вперёд, и память осталась «из будущего»: с ней всё до той даты молчало бы.
     * Точность до пояса не нужна, поэтому запас в несколько суток.
     */
    private fun RingState.isFromFuture(item: PinnedItem, now: Instant): Boolean =
        schedule == item.reminder.scheduleKey() && occurrence > item.state.occurrence &&
            occurrence.toInstant(TimeZone.UTC) > now + item.reminder.leadMinutes.minutes + 3.days

    private fun decide(
        reminders: List<Reminder>, snapshot: ShadeSnapshot, rings: Map<Long, RingState>, now: Instant, maxVisible: Int,
    ): ShadePlan {
        val ordered = snapshot.pinned.sortedWith(FreshestFirst)
        val alerts = ordered.associate {
            val state = rings[it.reminder.id]
            it.reminder.id to (shouldAlert(it, state, now) || state != null && state.pinned && (nagAt(it.reminder, state) ?: Instant.DISTANT_FUTURE) <= now)
        }
        val visible = ordered.take(maxVisible)
        val memory = remember(reminders, ordered, rings, now, alerts)
        return ShadePlan(
            posts = visible.map { ShadePost(it, alerts.getValue(it.reminder.id)) },
            overflow = (ordered.size - maxVisible).coerceAtLeast(0),
            rings = memory,
            nextNag = visible.mapNotNull { nagAt(it.reminder, memory[it.reminder.id]) }.minOrNull(),
        )
    }

    private fun nagAt(reminder: Reminder, state: RingState?): Instant? =
        if (reminder.nagMinutes <= 0) null else state?.rangAt?.plus(reminder.nagMinutes.minutes)

    private fun shouldAlert(item: PinnedItem, state: RingState?, now: Instant): Boolean {
        val snoozedUntil = item.reminder.snoozedUntil
        return when {
            state == null -> true
            // Правка висящего бесшумна; правка ждущего, после которой оно закрепилось, — обычное закрепление.
            state.schedule != item.reminder.scheduleKey() -> !state.pinned
            snoozedUntil != null && snoozedUntil != state.snoozedUntil -> true
            item.state.occurrence == state.occurrence ->
                item.reminder.leadMinutes > 0 && !state.eventPassed && now >= item.state.eventAt
            else -> item.state.occurrence > state.occurrence
        }
    }

    private fun remember(
        reminders: List<Reminder>, pinned: List<PinnedItem>, rings: Map<Long, RingState>, now: Instant, alerts: Map<Long, Boolean>,
    ): Map<Long, RingState> {
        val existing = reminders.mapTo(HashSet()) { it.id }
        val pinnedIds = pinned.mapTo(HashSet()) { it.reminder.id }
        val result = HashMap<Long, RingState>()
        for ((id, state) in rings) {
            if (id in pinnedIds) continue
            if (id in existing) {
                result[id] = state.copy(pinned = false, missingSince = null)
            } else {
                val since = state.missingSince ?: now
                if (now - since < 1.days) result[id] = state.copy(missingSince = since)
            }
        }
        for (item in pinned) {
            val key = item.reminder.scheduleKey()
            val old = rings[item.reminder.id]?.takeIf { it.schedule == key }
            result[item.reminder.id] = RingState(
                schedule = key,
                // «Отменить» возвращает более раннее повторение — прогресс не откатываем.
                occurrence = maxOf(item.state.occurrence, old?.occurrence ?: item.state.occurrence),
                snoozedUntil = item.reminder.snoozedUntil ?: old?.snoozedUntil,
                pinned = true,
                eventPassed = now >= item.state.eventAt ||
                    old != null && old.eventPassed && old.occurrence >= item.state.occurrence,
                // Без повтора момент не нужен. Повтор только что включили — отсчёт с этой минуты; часы перевели назад — тоже.
                rangAt = when {
                    item.reminder.nagMinutes <= 0 -> null
                    alerts[item.reminder.id] == true -> now
                    else -> rings[item.reminder.id]?.rangAt?.takeIf { it <= now } ?: now
                },
            )
        }
        return result
    }
}

/** Канонично (порядок множеств не важен) и не зависит от имён классов после R8. */
internal fun Reminder.scheduleKey(): String = buildString {
    append(startDate).append(' ').append(time).append(' ').append(allDay).append(' ').append(leadMinutes).append(' ')
    when (val r = recurrence) {
        null -> append('-')
        is Recurrence.Dates -> append('D').append(r.dates.sorted().joinToString(","))
        is Recurrence.Rule -> {
            append('R').append(r.frequency.name).append(' ').append(r.interval).append(' ')
            append(r.weekDays.map { it.ordinal }.sorted().joinToString(",")).append(' ')
            when (val m = r.monthlyMode) {
                MonthlyMode.DayOfMonth -> append('m')
                is MonthlyMode.NthWeekday -> append('n').append(m.ordinal).append(':').append(m.dayOfWeek.ordinal)
            }
            append(' ')
            when (val e = r.end) {
                RecurrenceEnd.Never -> append('-')
                is RecurrenceEnd.Until -> append('u').append(e.date)
                is RecurrenceEnd.Count -> append('c').append(e.times)
            }
        }
    }
}
