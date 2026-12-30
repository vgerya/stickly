package com.stickly.ui.editor

import com.stickly.core.model.Folder
import com.stickly.core.model.Frequency
import com.stickly.core.model.GeoPoint
import com.stickly.core.model.MonthlyMode
import com.stickly.core.model.Place
import com.stickly.core.model.Recurrence
import com.stickly.core.model.Recurrence.Rule
import com.stickly.core.model.RecurrenceEnd
import com.stickly.core.model.Reminder
import com.stickly.core.engine.ReminderEngine
import com.stickly.core.model.BuiltInSound
import com.stickly.core.model.ReminderColor
import com.stickly.core.model.ReminderSound
import com.stickly.core.model.Season
import com.stickly.core.recurrence.OccurrenceCalculator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.DayOfWeek.FRIDAY
import kotlinx.datetime.DayOfWeek.MONDAY
import kotlinx.datetime.DayOfWeek.SATURDAY
import kotlinx.datetime.DayOfWeek.THURSDAY
import kotlinx.datetime.DayOfWeek.TUESDAY
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class EditorStateTest {
    private val zone = TimeZone.of("Europe/Moscow")
    private fun at(s: String) = LocalDateTime.parse(s).toInstant(zone)
    private fun d(s: String) = LocalDate.parse(s)
    private fun t(s: String) = LocalTime.parse(s)
    private val now = at("2026-12-26T14:35")
    private fun new(at: String = "2026-12-26T14:35", date: String? = null) = EditorState.new(at(at), zone, date?.let(::d))
    private fun on(date: String) = EditorState(title = "т", date = d(date), time = t("09:00"))
    private fun EditorState.rule() = recurrence as Rule

    private fun assertStart(expected: String, s: EditorState) = assertEquals(expected, "${s.date}T${s.time}")

    @Test fun defaultTimeIsNextWholeHourAtLeast15MinutesAhead() {
        assertStart("2026-12-26T15:00", new())
        assertStart("2026-12-26T15:00", new("2026-12-26T14:45"))
        assertStart("2026-12-26T16:00", new("2026-12-26T14:46"))
        assertStart("2026-12-26T23:00", new("2026-12-26T22:45"))
        assertStart("2026-12-27T09:00", new("2026-12-26T22:46"))
        assertStart("2026-12-27T09:00", new("2026-12-26T23:50"))
    }

    /** Показания тепла: каждый месяц 25-го с сентября по апрель, год за годом. */
    @Test fun heatingSeason() {
        val form = on("2026-12-25").copy(repeat = RepeatKind.MONTHLY, seasonal = true, season = Season(9, 4))
        assertEquals(Rule(Frequency.MONTHLY, season = Season(9, 4)), form.rule())
        assertTrue(form.canSave)
        val dates = OccurrenceCalculator.occurrences(form.date, form.recurrence).take(9).map { it.toString() }.toList()
        assertEquals(
            listOf("2026-12-25", "2027-01-25", "2027-02-25", "2027-03-25", "2027-04-25", "2027-09-25", "2027-10-25", "2027-11-25", "2027-12-25"), dates,
        )
        // Выполнили апрельское — следующее в сентябре, летом ничего не висит.
        val april = form.preview(null, at("2027-04-25T08:00"), zone)
        val done = ReminderEngine.complete(april, at("2027-04-25T09:05"), zone).reminder
        assertEquals(LocalDateTime.parse("2027-09-25T09:00"), done.next)
        assertFalse(ReminderEngine.isPinned(done, at("2027-08-31T12:00"), zone))
    }

    @Test fun seasonStartingLater() {
        val form = on("2026-06-10").copy(repeat = RepeatKind.MONTHLY, seasonal = true, season = Season(9, 4))
        assertEquals(d("2026-09-10"), form.firstOccurrence)
        assertEquals(form, EditorState.decode(form.encode()))
        assertEquals(form.recurrence, EditorState.from(form.toReminder(null, now)).recurrence)
        assertEquals(Season(6, 11), on("2026-06-10").seasonMonths)
        assertEquals(Season(9, 2), on("2026-09-10").seasonMonths)
        assertNull(form.copy(repeat = RepeatKind.YEARLY).rule().season)
        assertNull(form.copy(seasonal = false).rule().season)
    }

    @Test fun soundSurvivesEditing() {
        val form = on("2026-10-12").copy(sound = ReminderSound.BuiltIn(BuiltInSound.DROP))
        assertEquals(form, EditorState.decode(form.encode()))
        assertEquals(form.sound, EditorState.from(form.toReminder(null, now)).sound)
        assertTrue(form.differsFrom(form.copy(sound = null)))
        assertNull(EditorState.decode(form.encode().take(27))?.sound)
    }

    @Test fun seasonWithExactDates() {
        val form = on("2026-10-12").copy(repeat = RepeatKind.MONTHLY, seasonal = true, season = Season(10, 4, 15, 12))
        val dates = OccurrenceCalculator.occurrences(form.date, form.recurrence).take(7).map { it.toString() }.toList()
        assertEquals(listOf("2026-11-12", "2026-12-12", "2027-01-12", "2027-02-12", "2027-03-12", "2027-04-12", "2027-11-12"), dates)
        assertEquals(form, EditorState.decode(form.encode()))
        // 12-е число не попадает в промежуток с 15 по 30 октября никогда.
        assertTrue(form.copy(season = Season(10, 10, 15, 30)).seasonEmpty)
        // По 29 февраля — в обычный год по 28-е.
        val daily = on("2027-02-27").copy(repeat = RepeatKind.DAILY, seasonal = true, season = Season(2, 2))
        assertEquals(listOf("2027-02-27", "2027-02-28", "2028-02-01"), OccurrenceCalculator.occurrences(daily.date, daily.recurrence).take(3).map { it.toString() }.toList())
    }

    @Test fun seasonThatNeverHappensCannotBeSaved() {
        val form = on("2026-06-10").copy(repeat = RepeatKind.MONTHLY, interval = 6, seasonal = true, season = Season(1, 4))
        assertTrue(form.seasonEmpty)
        assertFalse(form.canSave)
        assertNull(OccurrenceCalculator.firstOnOrAfter(form.date, form.recurrence, form.date))
        assertNull(OccurrenceCalculator.lastOnOrBefore(form.date, form.recurrence, d("2030-01-01")))
        assertTrue(form.copy(season = Season(9, 4)).canSave) // декабрь подходит
        assertTrue(form.copy(repeat = RepeatKind.DAILY, interval = 99, season = Season(2, 2)).canSave)
    }

    @Test fun defaultTimeForDayFromCalendar() {
        assertStart("2026-12-29T09:00", new(date = "2026-12-29"))
        assertStart("2026-12-26T15:00", new(date = "2026-12-26"))
    }

    @Test fun quickTimes() {
        assertStart("2026-12-26T14:35", new().withQuick(QuickTime.NOW, now, zone))
        assertStart("2026-12-26T15:35", new().withQuick(QuickTime.IN_HOUR, now, zone))
        assertStart("2026-12-27T00:10", new().withQuick(QuickTime.IN_HOUR, at("2026-12-26T23:10"), zone))
        assertStart("2026-12-26T19:00", new().withQuick(QuickTime.EVENING, now, zone))
        assertStart("2026-12-27T09:00", new().withQuick(QuickTime.TOMORROW_MORNING, now, zone))
        assertFalse(QuickTime.EVENING in EditorState.quickOptions(LocalDateTime.parse("2026-12-26T19:00")))
        assertTrue(QuickTime.EVENING in EditorState.quickOptions(LocalDateTime.parse("2026-12-26T18:59")))
    }

    @Test fun manualEditClearsQuickChip() {
        val s = new().withQuick(QuickTime.EVENING, now, zone)
        assertNull(s.withTime(t("19:05")).quick)
        assertNull(s.withDate(d("2026-12-30")).quick)
        assertEquals(QuickTime.EVENING, s.withTime(s.time).quick)
    }

    @Test fun quickTimeAddsToChosenDates() {
        val s = on("2026-12-30").withRepeat(RepeatKind.DATES).toggleDate(d("2027-01-05")).withQuick(QuickTime.TOMORROW_MORNING, now, zone)
        assertEquals(setOf(d("2026-12-27"), d("2026-12-30"), d("2027-01-05")), s.dates)
        assertEquals(d("2026-12-27"), s.date)
    }

    @Test fun weekDaysFollowDateUntilTouched() {
        val s = on("2026-12-29").withRepeat(RepeatKind.WEEKLY)
        assertEquals(setOf(TUESDAY), s.rule().weekDays)
        assertEquals(setOf(FRIDAY), s.withDate(d("2027-01-01")).rule().weekDays)
        val custom = s.toggleWeekDay(THURSDAY)
        assertEquals(setOf(TUESDAY, THURSDAY), custom.withDate(d("2027-01-01")).rule().weekDays)
    }

    @Test fun lastWeekDayAndLastDateStay() {
        val s = on("2026-12-29")
        assertEquals(setOf(TUESDAY), s.toggleWeekDay(TUESDAY).weekDays)
        val dates = s.withRepeat(RepeatKind.DATES)
        assertEquals(setOf(d("2026-12-29")), dates.toggleDate(d("2026-12-29")).dates)
    }

    @Test fun chosenDatesMoveStart() {
        var s = on("2026-12-29").withRepeat(RepeatKind.DATES).toggleDate(d("2026-12-27")).toggleDate(d("2027-01-03"))
        assertEquals(d("2026-12-27"), s.date)
        s = s.toggleDate(d("2026-12-27"))
        assertEquals(d("2026-12-29"), s.date)
        assertEquals(Recurrence.Dates(setOf(d("2026-12-29"), d("2027-01-03"))), s.recurrence)
    }

    @Test fun monthlyOptionsDependOnDate() {
        fun modes(date: String) = on(date).monthlyOptions.map { it.second }
        assertEquals(listOf(MonthlyMode.DayOfMonth, MonthlyMode.NthWeekday(4, TUESDAY)), modes("2026-12-22"))
        assertEquals(listOf(MonthlyMode.DayOfMonth, MonthlyMode.NthWeekday(4, SATURDAY), MonthlyMode.NthWeekday(-1, SATURDAY)), modes("2026-12-26"))
        assertEquals(listOf(MonthlyMode.DayOfMonth, MonthlyMode.NthWeekday(-1, THURSDAY)), modes("2026-12-31"))
        assertEquals(listOf(MonthlyMode.DayOfMonth, MonthlyMode.NthWeekday(1, FRIDAY)), modes("2027-01-01"))
    }

    @Test fun monthlyChoiceSurvivesDateChange() {
        val nth = on("2026-12-08").withRepeat(RepeatKind.MONTHLY).copy(monthly = MonthlyChoice.NTH_WEEKDAY)
        assertEquals(MonthlyMode.NthWeekday(2, TUESDAY), nth.rule().monthlyMode)
        assertEquals(MonthlyMode.NthWeekday(-1, THURSDAY), nth.withDate(d("2026-12-31")).rule().monthlyMode)
        assertEquals(MonthlyMode.NthWeekday(3, FRIDAY), nth.withDate(d("2026-12-31")).withDate(d("2026-12-18")).rule().monthlyMode)
        val last = nth.withDate(d("2026-12-31")).copy(monthly = MonthlyChoice.LAST_WEEKDAY)
        assertEquals(MonthlyMode.NthWeekday(2, TUESDAY), last.withDate(d("2026-12-08")).rule().monthlyMode)
    }

    @Test fun untilIsNeverBeforeFirstOccurrence() {
        // Вторник, а выбран только понедельник: первое повторение 4 января.
        val s = on("2026-12-29").withRepeat(RepeatKind.WEEKLY).toggleWeekDay(MONDAY).toggleWeekDay(TUESDAY).copy(end = EndKind.UNTIL)
        assertEquals(d("2027-01-04"), s.firstOccurrence)
        assertEquals(RecurrenceEnd.Until(d("2027-01-04")), s.withUntil(d("2026-12-30")).rule().end)
        // Дату начала сдвинули за уже выбранный конец.
        val moved = s.withUntil(d("2027-01-10")).withDate(d("2027-03-02"))
        assertEquals(RecurrenceEnd.Until(moved.firstOccurrence), moved.rule().end)
    }

    @Test fun hiddenSettingsDoNotLeakIntoReminder() {
        val s = on("2026-12-29").withRepeat(RepeatKind.WEEKLY).toggleWeekDay(FRIDAY).copy(leadMinutes = 30)
        assertEquals(Rule(Frequency.DAILY), s.withRepeat(RepeatKind.DAILY).recurrence)
        assertEquals(setOf(TUESDAY, FRIDAY), s.withRepeat(RepeatKind.DAILY).withRepeat(RepeatKind.WEEKLY).rule().weekDays)
        assertEquals(30, s.toReminder(null, now).leadMinutes)
        assertEquals(0, s.copy(allDay = true).toReminder(null, now).leadMinutes)
        assertNull(s.withRepeat(RepeatKind.NONE).recurrence)
    }

    @Test fun titleRules() {
        assertFalse(on("2026-12-29").withTitle("  ").canSave)
        assertEquals("а б", on("2026-12-29").withTitle(" а\nб ").toReminder(null, now).title)
        assertEquals(200, on("2026-12-29").withTitle("я".repeat(300)).title.length)
        assertEquals(199, on("2026-12-29").withTitle("я".repeat(199) + "😀").title.length)
    }

    @Test fun roundTripKeepsReminder() {
        val base = Reminder(
            id = 7, title = "Зал", notes = "Форма", color = ReminderColor.SKY, startDate = d("2026-12-08"), time = t("18:30"),
            leadMinutes = 45, next = LocalDateTime.parse("2026-12-29T18:30"), createdAt = at("2026-12-01T10:00"),
        )
        listOf(
            null,
            Rule(Frequency.WEEKLY, 2), // старая запись: день недели подразумевается
            Rule(Frequency.WEEKLY, 1, setOf(MONDAY, FRIDAY), end = RecurrenceEnd.Until(d("2027-05-01"))),
            Rule(Frequency.MONTHLY, monthlyMode = MonthlyMode.NthWeekday(2, TUESDAY), end = RecurrenceEnd.Count(12)),
            Rule(Frequency.YEARLY),
            Recurrence.Dates(setOf(d("2026-12-08"), d("2027-02-01"))),
        ).forEach { r ->
            val original = base.copy(recurrence = r)
            assertEquals(original, EditorState.from(original).toReminder(original, now))
        }
    }

    @Test fun changesAreComparedByMeaning() {
        val s = new()
        assertFalse(s.withRepeat(RepeatKind.WEEKLY).withRepeat(RepeatKind.NONE).differsFrom(s))
        assertFalse(s.withTitle("  ").differsFrom(s))
        assertTrue(s.withTitle("Хлеб").differsFrom(s))
        assertTrue(s.withRepeat(RepeatKind.DAILY).differsFrom(s))
    }

    @Test fun draftSurvivesEncoding() {
        val s = on("2026-12-29").withTitle("а, б;|\"").withNotes("1\n2").withRepeat(RepeatKind.DATES).toggleDate(d("2027-01-05"))
            .copy(quick = QuickTime.NOW, end = EndKind.UNTIL, until = d("2027-02-01"), color = ReminderColor.MINT, allDay = true, leadMinutes = 60, count = 3, interval = 4, folderId = 9, colorChosen = true, place = Place("Офис", "ул., 1", GeoPoint(-1.5, 2.25)))
        assertEquals(s, EditorState.decode(s.encode()))
        assertEquals(new(), EditorState.decode(new().encode()))
        assertNull(EditorState.decode(listOf("мусор")))
        assertNull(EditorState.decode(s.encode().toMutableList().also { it[3] = "вчера" }))
    }

    @Test fun colorFollowsFolderUntilChosen() {
        val home = Folder(5, "Дом", ReminderColor.MINT)
        val work = Folder(6, "Работа", ReminderColor.SKY)
        val s = new().withFolder(home)
        assertEquals(ReminderColor.MINT, s.color)
        assertEquals(ReminderColor.SKY, s.withFolder(work).color)
        assertEquals(ReminderColor.CORAL, s.withFolder(null).color)
        val chosen = new().withColor(ReminderColor.AMBER).withFolder(home)
        assertEquals(ReminderColor.AMBER, chosen.color)
        assertEquals(5L, chosen.toReminder(null, now).folderId)
        // У сохранённого напоминания цвет уже чей-то выбор.
        val saved = s.withTitle("т").toReminder(null, now)
        assertEquals(ReminderColor.MINT, EditorState.from(saved).withFolder(work).color)
    }

    @Test fun draftFromVersion10StillOpens() {
        val s = on("2026-12-29").withTitle("Старый").withRepeat(RepeatKind.WEEKLY).copy(color = ReminderColor.LIME)
        val old = EditorState.decode(s.encode().take(16))!!
        assertEquals("Старый", old.title)
        assertNull(old.folderId)
        assertNull(old.place)
        assertNull(EditorState.decode(s.encode().take(18))!!.place) // 1.1
        assertEquals(ReminderColor.LIME, old.withFolder(Folder(5, "Дом", ReminderColor.MINT)).color)
    }

    @Test fun previewShowsFirstOccurrence() {
        val s = on("2026-12-29").withRepeat(RepeatKind.WEEKLY).toggleWeekDay(MONDAY).toggleWeekDay(TUESDAY)
        assertEquals("2027-01-04T09:00", s.preview(null, now, zone).next.toString())
        assertEquals("2026-12-20T09:00", on("2026-12-20").preview(null, now, zone).next.toString())
    }
}
