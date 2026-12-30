package com.stickly.core

import com.stickly.core.data.RecurrenceCodec
import com.stickly.core.model.Frequency
import com.stickly.core.model.MonthlyMode
import com.stickly.core.model.Recurrence
import com.stickly.core.model.Recurrence.Rule
import com.stickly.core.model.RecurrenceEnd
import com.stickly.core.model.Season
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

class RecurrenceCodecTest {
    @Test fun roundTrip() {
        val modes = listOf(MonthlyMode.DayOfMonth, MonthlyMode.NthWeekday(2, DayOfWeek.TUESDAY), MonthlyMode.NthWeekday(-1, DayOfWeek.SUNDAY))
        val ends = listOf(RecurrenceEnd.Never, RecurrenceEnd.Until(LocalDate(2026, 12, 31)), RecurrenceEnd.Count(7))
        val days = listOf(emptySet(), setOf(DayOfWeek.FRIDAY, DayOfWeek.MONDAY), DayOfWeek.entries.toSet())
        for (f in Frequency.entries) for (i in listOf(1, 3)) for (d in days) for (m in modes) for (e in ends) {
            val rule = Rule(f, i, d, m, e)
            for (s in listOf(null, Season(9, 4), Season(3, 3), Season(10, 4, 15, 10), Season(2, 2, 20, 20))) rule.copy(season = s).let { assertEquals(it, RecurrenceCodec.decode(RecurrenceCodec.encode(it))) }
        }
        for (dates in listOf(emptySet(), setOf(LocalDate(2026, 2, 28)), setOf(LocalDate(2027, 1, 1), LocalDate(2026, 5, 9)))) {
            assertEquals(Recurrence.Dates(dates), RecurrenceCodec.decode(RecurrenceCodec.encode(Recurrence.Dates(dates))))
        }
    }

    @Test fun storedFormatIsStable() = assertEquals(
        "rule;f=MONTHLY;i=2;m=2:2;e=until:2026-12-31",
        RecurrenceCodec.encode(Rule(Frequency.MONTHLY, 2, monthlyMode = MonthlyMode.NthWeekday(2, DayOfWeek.TUESDAY), end = RecurrenceEnd.Until(LocalDate(2026, 12, 31)))),
    )

    @Test fun season() {
        val rule = Rule(Frequency.MONTHLY, season = Season(9, 4))
        assertEquals("rule;f=MONTHLY;s=9-4", RecurrenceCodec.encode(rule))
        assertEquals("rule;f=MONTHLY;s=10.15-4.10", RecurrenceCodec.encode(Rule(Frequency.MONTHLY, season = Season(10, 4, 15, 10))))
        for (bad in listOf("", "9", "0-4", "9-13", "x-4", "-", "9.31-4", "9.-4", "9.0-4.1", "2.30-3")) assertEquals(Rule(Frequency.MONTHLY), RecurrenceCodec.decode("rule;f=MONTHLY;s=$bad"), bad)
    }

    @Test fun garbage() {
        listOf(null, "", ";", "rule", "rule;f=HOURLY", "dates;xx,yy", "привет").forEach { assertNull(RecurrenceCodec.decode(it), "$it") }
        assertEquals(Rule(Frequency.DAILY), RecurrenceCodec.decode("rule;f=DAILY;i=x;d=9,,q;m=2;e=until:2026-13-40;zzz;new=1"))
        assertEquals(Recurrence.Dates(setOf(LocalDate(2026, 1, 1))), RecurrenceCodec.decode("dates;2026-01-01,oops"))
        val random = Random(1)
        val alphabet = "rule;f=DAILYWK,:-dates0123456789"
        repeat(5000) { RecurrenceCodec.decode("rule;f=DAILY;" + String(CharArray(random.nextInt(30)) { alphabet.random(random) })) }
    }
}
