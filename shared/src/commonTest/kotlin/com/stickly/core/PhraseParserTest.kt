package com.stickly.core

import com.stickly.core.phrase.PhraseParser
import com.stickly.core.phrase.PhraseRepeat
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDateTime

class PhraseParserTest {
    private val wrong = mutableListOf<String>()
    @AfterTest fun all() = assertEquals("", wrong.joinToString("\n"))

    /** Четверг. */
    private val now = LocalDateTime(2026, 12, 31, 14, 20)

    private fun check(text: String, title: String, at: String, repeat: PhraseRepeat? = null, interval: Int = 1, days: Set<DayOfWeek> = emptySet()) {
        val p = PhraseParser.parse(text, now)
        val expected = "$title | $at | $repeat | $interval | $days"
        val actual = p?.run { "${this.title} | ${date}T$time | ${this.repeat} | ${this.interval} | $weekDays" }
        if (expected != actual) wrong += "$text\n  $expected\n  $actual"
    }

    @Test fun russian() {
        check("Завтра в 9 оплатить интернет", "Оплатить интернет", "2027-01-01T09:00")
        check("напомни мне завтра в 9 утра оплатить интернет", "Оплатить интернет", "2027-01-01T09:00")
        check("Оплатить интернет завтра в 18:30", "Оплатить интернет", "2027-01-01T18:30")
        check("позвонить маме в 7 вечера", "Позвонить маме", "2026-12-31T19:00")
        check("позвонить маме в 9", "Позвонить маме", "2027-01-01T09:00")
        check("через 20 минут выключить духовку", "Выключить духовку", "2026-12-31T14:40")
        check("через час проверить пирог", "Проверить пирог", "2026-12-31T15:20")
        check("через полчаса выйти", "Выйти", "2026-12-31T14:50")
        check("через неделю забрать очки", "Забрать очки", "2027-01-07T09:00")
        check("через 2 недели в 12:00 стоматолог", "Стоматолог", "2027-01-14T12:00")
        check("в пятницу в 10 сдать отчёт", "Сдать отчёт", "2027-01-01T10:00")
        check("в следующую пятницу сдать отчёт", "Сдать отчёт", "2027-01-08T09:00")
        check("послезавтра вечером полить цветы", "Полить цветы", "2027-01-02T19:00")
        check("завтра вечером в 8 кино", "Кино", "2027-01-01T20:00")
        check("5 января поздравить Аню", "Поздравить Аню", "2027-01-05T09:00")
        check("Стоматолог 15.02 в 14:30", "Стоматолог", "2027-02-15T14:30")
        check("в девять вечера лекарство", "Лекарство", "2026-12-31T21:00")
        check("создай напоминание сегодня в 18 купить хлеб", "Купить хлеб", "2026-12-31T18:00")
    }

    @Test fun repeats() {
        check("каждый день в 9 пить витамины", "Пить витамины", "2027-01-01T09:00", PhraseRepeat.DAILY)
        check("щодня о 21:00 ліки", "Ліки", "2026-12-31T21:00", PhraseRepeat.DAILY)
        check("каждый понедельник в 10 планёрка", "Планёрка", "2027-01-04T10:00", PhraseRepeat.WEEKLY, days = setOf(DayOfWeek.MONDAY))
        check("по вторникам и четвергам в 18 спорт", "Спорт", "2026-12-31T18:00", PhraseRepeat.WEEKLY, days = setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY))
        check("щопонеділка о 10 нарада", "Нарада", "2027-01-04T10:00", PhraseRepeat.WEEKLY, days = setOf(DayOfWeek.MONDAY))
        check("every 2 weeks clean the filter", "Clean the filter", "2027-01-01T09:00", PhraseRepeat.WEEKLY, 2)
        check("каждый месяц 25 числа передать показания", "Передать показания", "2027-01-25T09:00", PhraseRepeat.MONTHLY)
        check("в будни в 7:30 зарядка", "Зарядка", "2027-01-01T07:30", PhraseRepeat.WEEKLY, days = DayOfWeek.entries.take(5).toSet())
        check("every monday and friday at 6 pm gym", "Gym", "2027-01-01T18:00", PhraseRepeat.WEEKLY, days = setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY))
    }

    @Test fun ukrainian() {
        check("Завтра о 9 сплатити інтернет", "Сплатити інтернет", "2027-01-01T09:00")
        check("нагадай мені завтра о дев'ятій ранку сплатити інтернет", "Сплатити інтернет", "2027-01-01T09:00")
        check("нагадай у п’ятницю о 18:30 забрати посилку", "Забрати посилку", "2027-01-01T18:30")
        check("через 2 години вимкнути насос", "Вимкнути насос", "2026-12-31T16:20")
        check("за 15 хвилин вийти", "Вийти", "2026-12-31T14:35")
        check("післязавтра ввечері полити квіти", "Полити квіти", "2027-01-02T19:00")
        check("14 січня привітати маму", "Привітати маму", "2027-01-14T09:00")
        check("додай нагадування завтра вранці купити хліб", "Купити хліб", "2027-01-01T09:00")
        check("у неділю о 12 обід у батьків", "Обід у батьків", "2027-01-03T12:00")
    }

    @Test fun english() {
        check("remind me to pay the bill tomorrow at 9", "Pay the bill", "2027-01-01T09:00")
        check("Call mom at 7 pm", "Call mom", "2026-12-31T19:00")
        check("in 20 minutes turn off the oven", "Turn off the oven", "2026-12-31T14:40")
        check("dentist on Jan 5 at 14:30", "Dentist", "2027-01-05T14:30")
        check("next friday submit report", "Submit report", "2027-01-08T09:00")
        check("take pills tonight", "Take pills", "2026-12-31T19:00")
        check("day after tomorrow in the morning water plants", "Water plants", "2027-01-02T09:00")
    }

    /** Лучше не понять, чем испортить название. */
    @Test fun leavesOrdinaryTitlesAlone() {
        for (text in listOf("Купить 2 молока", "Позвонить в банк", "Windows 11", "Купить хлеб", "Полити квіти", "Оплатить 350 грн", "Call the bank", "May the force", "", "   ")) {
            assertNull(PhraseParser.parse(text, now), text)
        }
        assertEquals("Купить хлеб", PhraseParser.stripCommand("Напомни купить хлеб"))
        assertEquals("Buy milk", PhraseParser.stripCommand("Remind me to Buy milk"))
    }
}
