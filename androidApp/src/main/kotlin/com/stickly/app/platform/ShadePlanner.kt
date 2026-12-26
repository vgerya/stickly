package com.stickly.app.platform

import com.stickly.core.model.Recurrence
import com.stickly.core.model.RecurrenceEnd
import com.stickly.core.model.MonthlyMode
import com.stickly.core.model.Reminder
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime

/** Память о том, для чего уже звенели. Переживает перезагрузку. */
data class RingState(
    /** Отпечаток расписания: отличается — напоминание правили. */
    val schedule: String,
    /** Самое позднее повторение, для которого уже звенели. */
    val occurrence: LocalDateTime,
    /** Последнее «отложено до», после которого уже звенели. */
    val snoozedUntil: Instant?,
    val pinned: Boolean,
    /** Когда напоминание исчезло из базы; память хранится ещё сутки ради «Отменить». */
    val missingSince: Instant? = null,
)

data class ShadePost(val item: PinnedItem, val alert: Boolean)

data class ShadePlan(
    val posts: List<ShadePost>,
    /** Сколько не поместилось в лимит системы и ушло в сводку. */
    val overflow: Int,
    val rings: Map<Long, RingState>,
)

/** Чистое решение: что показать, что со звуком, что запомнить. */
object ShadePlanner {
    /** Android не даёт приложению держать больше 50 уведомлений; запас — на сводку и гонки. */
    const val MAX_VISIBLE = 45

    fun plan(
        reminders: List<Reminder>,
        snapshot: ShadeSnapshot,
        rings: Map<Long, RingState>,
        now: Instant,
    ): ShadePlan {
        val ordered = snapshot.pinned.sortedWith(
            compareByDescending<PinnedItem> { it.pinnedAt }.thenByDescending { it.reminder.id },
        )
        val alerts = ordered.associate { it.reminder.id to shouldAlert(it, rings[it.reminder.id]) }
        return ShadePlan(
            posts = ordered.take(MAX_VISIBLE).map { ShadePost(it, alerts.getValue(it.reminder.id)) },
            overflow = (ordered.size - MAX_VISIBLE).coerceAtLeast(0),
            rings = remember(reminders, ordered, rings, now),
        )
    }

    /**
     * Что уже висело и не закрыто: для этого повторения звенели, расписание не правили и заново не откладывали.
     * Выполнение сдвигает next за запомненное повторение, поэтому сюда не попадает.
     */
    fun held(reminders: List<Reminder>, rings: Map<Long, RingState>): Map<Long, LocalDateTime> = buildMap {
        for (r in reminders) {
            val next = r.next ?: continue
            val state = rings[r.id] ?: continue
            val snoozedAnew = r.snoozedUntil != null && r.snoozedUntil != state.snoozedUntil
            if (!snoozedAnew && next <= state.occurrence && state.schedule == r.scheduleKey()) {
                put(r.id, state.occurrence)
            }
        }
    }

    private fun shouldAlert(item: PinnedItem, state: RingState?): Boolean {
        val snoozedUntil = item.reminder.snoozedUntil
        return when {
            state == null -> true
            // Правка висящего бесшумна; правка ждущего, после которой оно закрепилось, — обычное закрепление.
            state.schedule != item.reminder.scheduleKey() -> !state.pinned
            snoozedUntil != null && snoozedUntil != state.snoozedUntil -> true
            else -> item.occurrence > state.occurrence
        }
    }

    private fun remember(
        reminders: List<Reminder>, pinned: List<PinnedItem>, rings: Map<Long, RingState>, now: Instant,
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
                occurrence = maxOf(item.occurrence, old?.occurrence ?: item.occurrence),
                snoozedUntil = item.reminder.snoozedUntil ?: old?.snoozedUntil,
                pinned = true,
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
