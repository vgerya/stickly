package com.stickly.core.data

import com.stickly.core.model.Frequency
import com.stickly.core.model.MonthlyMode
import com.stickly.core.model.Recurrence
import com.stickly.core.model.RecurrenceEnd
import com.stickly.core.model.Season
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber

/**
 * Компактная строка для БД:
 * `rule;f=WEEKLY;i=2;d=1,4;m=2:2;s=9-4;e=until:2026-12-31` или `dates;2026-01-05,2026-02-01`.
 *
 * Значения по умолчанию не пишутся. Незнакомые ключи и битые значения при чтении пропускаются,
 * строка без понятной частоты даёт null (напоминание станет разовым, но не пропадёт).
 */
object RecurrenceCodec {
    fun encode(recurrence: Recurrence): String = when (recurrence) {
        is Recurrence.Dates -> "dates;" + recurrence.dates.sorted().joinToString(",")
        is Recurrence.Rule -> buildString {
            append("rule;f=").append(recurrence.frequency.name)
            if (recurrence.interval != 1) append(";i=").append(recurrence.interval)
            if (recurrence.weekDays.isNotEmpty()) {
                append(";d=").append(recurrence.weekDays.map { it.isoDayNumber }.sorted().joinToString(","))
            }
            (recurrence.monthlyMode as? MonthlyMode.NthWeekday)?.let {
                append(";m=").append(it.ordinal).append(':').append(it.dayOfWeek.isoDayNumber)
            }
            recurrence.season?.let { append(";s=").append(if (it.wholeMonths) "${it.from}-${it.to}" else "${it.from}.${it.fromDay}-${it.to}.${it.toDay}") }
            when (val end = recurrence.end) {
                RecurrenceEnd.Never -> Unit
                is RecurrenceEnd.Until -> append(";e=until:").append(end.date)
                is RecurrenceEnd.Count -> append(";e=count:").append(end.times)
            }
        }
    }

    fun decode(text: String?): Recurrence? {
        val parts = text?.split(';')?.map { it.trim() } ?: return null
        return when (parts.first()) {
            "dates" -> {
                val raw = parts.getOrElse(1) { "" }.split(',').filter { it.isNotBlank() }
                val dates = raw.mapNotNull(::date).toSet()
                if (raw.isNotEmpty() && dates.isEmpty()) null else Recurrence.Dates(dates)
            }
            "rule" -> rule(parts.drop(1).associate { it.substringBefore('=') to it.substringAfter('=', "") })
            else -> null
        }
    }

    private fun rule(fields: Map<String, String>): Recurrence.Rule? {
        val frequency = Frequency.entries.firstOrNull { it.name == fields["f"] } ?: return null
        return Recurrence.Rule(
            frequency = frequency,
            interval = fields["i"]?.toIntOrNull() ?: 1,
            weekDays = fields["d"].orEmpty().split(',').mapNotNull(::weekDay).toSet(),
            monthlyMode = monthlyMode(fields["m"].orEmpty()),
            end = end(fields["e"].orEmpty()),
            season = season(fields["s"].orEmpty()),
        )
    }

    private fun monthlyMode(text: String): MonthlyMode {
        val ordinal = text.substringBefore(':').toIntOrNull()
        val day = weekDay(text.substringAfter(':', ""))
        return if (ordinal == null || day == null) MonthlyMode.DayOfMonth else MonthlyMode.NthWeekday(ordinal, day)
    }

    /** `9-4` — целые месяцы (так пишет 1.3.0), `10.15-4.10` — с числами. */
    private fun season(text: String): Season? {
        val (from, fromDay) = monthDay(text.substringBefore('-')) ?: return null
        val (to, toDay) = monthDay(text.substringAfter('-', "")) ?: return null
        return Season(from, to, fromDay ?: 1, toDay ?: Season.daysIn(to))
    }

    private fun monthDay(text: String): Pair<Int, Int?>? {
        val month = text.substringBefore('.').toIntOrNull()?.takeIf { it in 1..12 } ?: return null
        if ('.' !in text) return month to null
        return month to (text.substringAfter('.').toIntOrNull()?.takeIf { it in 1..Season.daysIn(month) } ?: return null)
    }

    private fun end(text: String): RecurrenceEnd {
        val value = text.substringAfter(':', "")
        return when (text.substringBefore(':')) {
            "until" -> date(value)?.let { RecurrenceEnd.Until(it) }
            "count" -> value.toIntOrNull()?.let { RecurrenceEnd.Count(it) }
            else -> null
        } ?: RecurrenceEnd.Never
    }

    private fun weekDay(text: String): DayOfWeek? =
        text.trim().toIntOrNull()?.let { n -> DayOfWeek.entries.firstOrNull { it.isoDayNumber == n } }

    private fun date(text: String): LocalDate? =
        try { LocalDate.parse(text.trim()) } catch (_: IllegalArgumentException) { null }
}
