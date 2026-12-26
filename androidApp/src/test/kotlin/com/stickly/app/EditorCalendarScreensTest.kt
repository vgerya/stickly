package com.stickly.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.stickly.core.engine.ReminderService
import com.stickly.core.model.Completion
import com.stickly.core.model.DeletedReminder
import com.stickly.core.model.Frequency
import com.stickly.core.model.MonthlyMode
import com.stickly.core.model.Recurrence
import com.stickly.core.model.RecurrenceEnd
import com.stickly.core.model.Reminder
import com.stickly.core.model.ReminderColor
import com.stickly.ui.calendar.CalendarScreen
import com.stickly.ui.editor.EditorScreen
import com.stickly.ui.theme.SticklyTheme
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-w412dp-h915dp-420dpi")
class EditorCalendarScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val zone = TimeZone.of("Europe/Moscow")
    private fun ldt(s: String) = LocalDateTime.parse(s)
    private fun at(s: String) = ldt(s).toInstant(zone)
    private var now = at("2026-12-26T14:35")
    private val clock = object : Clock { override fun now(): Instant = now }

    private val messages = mutableListOf<String>()
    private val completed = mutableListOf<Completion>()
    private val deleted = mutableListOf<DeletedReminder>()
    private val opened = mutableListOf<String>()
    private val restored = mutableListOf<Completion>()
    private var closed = 0

    private lateinit var repo: FakeReminderRepository
    private lateinit var faulty: FaultyRepository
    private lateinit var service: ReminderService

    @Before fun setUp() {
        initComposeResources()
        use(emptyList())
    }

    private fun use(reminders: List<Reminder>, history: List<Completion> = emptyList()) {
        repo = FakeReminderRepository(reminders, history)
        faulty = FaultyRepository(repo)
        service = ReminderService(faulty, {}, clock) { zone }
    }

    private fun reminder(
        id: Long, title: String, start: String, color: ReminderColor = ReminderColor.CORAL, recurrence: Recurrence? = null,
        next: String? = start, notes: String = "", allDay: Boolean = false, lead: Int = 0, snoozed: String? = null,
    ) = Reminder(
        id = id, title = title, notes = notes, color = color, startDate = ldt(start).date, time = ldt(start).time, allDay = allDay,
        leadMinutes = lead, recurrence = recurrence, next = next?.let(::ldt), snoozedUntil = snoozed?.let(::at), createdAt = now - 60.days,
    )

    private fun sample() = use(
        listOf(
            reminder(1, "Выпить витамины", "2026-12-01T09:00", recurrence = Recurrence.Rule(Frequency.DAILY), next = "2026-12-24T09:00"),
            reminder(2, "Купить корм Барсику", "2026-12-26T14:30", ReminderColor.AMBER, notes = "Сухой, большая пачка"),
            reminder(3, "Созвон с дизайнером", "2026-12-01T18:00", ReminderColor.INDIGO, next = "2026-12-29T18:00",
                recurrence = Recurrence.Rule(Frequency.WEEKLY, weekDays = setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY))),
            reminder(4, "Оплатить интернет", "2026-12-26T10:00", ReminderColor.MINT, snoozed = "2026-12-26T19:00"),
            reminder(5, "День рождения мамы", "2026-12-29T09:00", ReminderColor.VIOLET, allDay = true, recurrence = Recurrence.Rule(Frequency.YEARLY)),
            reminder(6, "Полить цветы", "2026-12-26T08:00", ReminderColor.LIME, next = null),
            reminder(7, "Поезд в Казань", "2026-12-26T15:10", ReminderColor.SKY, lead = 60),
        ),
        listOf(
            Completion(50, 6, ldt("2026-12-26T08:00"), at("2026-12-26T08:12")),
            Completion(51, 1, ldt("2026-12-23T09:00"), at("2026-12-23T09:30")),
            Completion(52, 1, ldt("2026-12-22T09:00"), at("2026-12-22T21:00"), skipped = true),
        ),
    )

    @Composable
    private fun Editor(id: Long? = null, date: LocalDate? = null, folder: Long? = null) = EditorScreen(
        service, id, date, { closed++ }, { messages += it }, { opened += "snooze $it" }, { completed += it }, { deleted += it },
        service::saveFolder, folder,
    )

    @Composable
    private fun Calendar() = CalendarScreen(
        service, PaddingValues(bottom = 76.dp), { opened += "open $it" }, { opened += "snooze $it" },
        { id, occurrence -> opened += "done $id $occurrence" }, { opened += "actions $it" }, { opened += "new $it" }, { restored += it },
    )

    private fun show(dark: Boolean = false, fontScale: Float = 1f, content: @Composable () -> Unit) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) { SticklyTheme(dark, content) }
        }
        rule.waitForIdle()
    }

    private fun shot(name: String) {
        settle()
        rule.onRoot().captureRoboImage("build/shots/editor/$name.png")
    }

    /** Дождаться и раскрытия строки, и прокрутки к ней: паузу между ними waitForIdle не видит. */
    private fun settle() = repeat(2) { rule.waitForIdle(); rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle() }

    private fun text(value: String): SemanticsNodeInteraction = rule.onNodeWithText(value)
    private fun tap(value: String) { text(value).performScrollTo().performClick(); settle() }
    private fun press(description: String) { rule.onNodeWithContentDescription(description).performClick(); settle() }
    private fun typeName(value: String) { rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput(value); settle() }
    private fun all() = runBlocking { repo.getAll() }

    // --- Снимки: редактор ---

    @Test fun shotNew() { show { Editor() }; shot("new_light") }
    @Test fun shotFilled() { show { Editor() }; typeName("Забрать посылку на почте"); press("Небесный"); tap("Вечером"); shot("filled_light") }
    @Test fun shotNewDark() { show(dark = true) { Editor() }; typeName("Забрать посылку на почте"); tap("Вечером"); shot("new_dark") }
    @Test fun shotDate() { show { Editor() }; typeName("Стоматолог"); tap("Дата"); shot("date_light") }
    @Test fun shotTime() { show { Editor() }; typeName("Стоматолог"); tap("Время"); shot("time_light") }
    @Test fun shotTimeDark() { show(dark = true) { Editor() }; typeName("Стоматолог"); tap("Время"); shot("time_dark") }

    private fun openRepeat(kind: String) { typeName("Тренировка"); tap("Повтор"); tap(kind) }
    @Test fun shotWeek() { show { Editor() }; openRepeat("Неделя"); press("вторник"); press("Увеличить"); shot("repeat_week_light") }
    @Test fun shotWeekDark() { show(dark = true) { Editor() }; openRepeat("Неделя"); press("вторник"); shot("repeat_week_dark") }
    @Test fun shotMonth() { show { Editor() }; openRepeat("Месяц"); tap("Последняя суббота"); tap("Число раз"); shot("repeat_month_light") }
    @Test fun shotUntil() { show { Editor() }; openRepeat("День"); tap("До даты"); shot("repeat_until_light") }
    @Test fun shotDates() {
        show { Editor() }; openRepeat("Выбранные даты"); press("29 декабря, вторник"); press("3 января, воскресенье"); shot("repeat_dates_light")
    }
    @Test fun shotMonthChooser() { show { Editor() }; typeName("Отпуск"); tap("Дата"); tap("Декабрь 2026"); shot("month_chooser_light") }
    @Test fun shotEdit() { sample(); show { Editor(1) }; shot("edit_pinned_light"); tap("История"); shot("edit_history_light") }
    @Test fun shotLeave() {
        sample(); show(dark = true) { Editor(3) }; typeName("Новый "); press("Назад")
        captureScreenRoboImage("build/shots/editor/leave_dark.png")
    }
    @Test fun shotBigFont() { show(fontScale = 1.5f) { Editor() }; openRepeat("Неделя"); shot("repeat_week_font150") }
    @Test fun shotBigFontTop() { show(fontScale = 1.5f) { Editor() }; typeName("Забрать посылку на почте"); shot("new_font150") }
    @Config(qualifiers = "ru-w360dp-h640dp-320dpi")
    @Test fun shotNarrow() { show { Editor() }; typeName("Стоматолог"); shot("new_360"); tap("Дата"); shot("date_360") }
    @Config(qualifiers = "ru-w360dp-h740dp-320dpi")
    @Test fun shotNarrowRepeat() { show(dark = true) { Editor() }; openRepeat("Неделя"); shot("repeat_week_360_dark") }

    // --- Снимки: календарь ---

    @Config(qualifiers = "ru-w412dp-h1400dp-420dpi")
    @Test fun shotCalendarTall() { sample(); show { Calendar() }; shot("calendar_day_tall_light") }
    @Test fun shotCalendarDay() { sample(); show { Calendar() }; press("29 декабря, вторник, 3 напоминания"); shot("calendar_day_light") }
    @Test fun shotCalendarDark() { sample(); show(dark = true) { Calendar() }; shot("calendar_day_dark") }
    @Test fun shotCalendarMonth() { sample(); show { Calendar() }; press("Показать месяц целиком"); shot("calendar_month_light") }
    @Test fun shotCalendarMonthDark() { sample(); show(dark = true) { Calendar() }; press("Показать месяц целиком"); shot("calendar_month_dark") }
    @Test fun shotCalendarEmpty() { show { Calendar() }; shot("calendar_empty_light") }
    @Test fun shotCalendarBigFont() { sample(); show(fontScale = 1.5f) { Calendar() }; shot("calendar_font150") }
    @Config(qualifiers = "ru-w360dp-h640dp-320dpi")
    @Test fun shotCalendarNarrow() { sample(); show { Calendar() }; shot("calendar_360") }
    @Config(qualifiers = "ru-w840dp-h900dp-240dpi")
    @Test fun shotCalendarWide() { sample(); show { Calendar() }; shot("calendar_wide") }
    @Test fun shotGoToMonth() {
        show { Calendar() }; press("Следующий месяц"); text("Январь 2027").performClick(); settle()
        captureScreenRoboImage("build/shots/editor/calendar_go_to_month.png")
    }

    // --- Поведение: редактор ---

    @Test fun createWeeklyByTapping() {
        show { Editor() }
        rule.onAllNodes(hasSetTextAction()).onFirst().assertIsFocused()
        text("Сохранить").assertIsNotEnabled()
        typeName("Йога")
        press("Мятный")
        tap("Дата")
        press("29 декабря, вторник")
        tap("Время")
        rule.onNodeWithContentDescription("Часы").performSemanticsAction(SemanticsActions.SetProgress) { it(18f) }
        rule.onNodeWithContentDescription("Минуты").performSemanticsAction(SemanticsActions.SetProgress) { it(30f) }
        tap("Повесить заранее")
        tap("30 минут")
        tap("Повтор")
        tap("Неделя")
        rule.onNodeWithContentDescription("четверг").performScrollTo().performClick()
        press("Увеличить")
        tap("Число раз")
        text("Каждые 2 недели: вт, чт, всего 10 раз").assertExists()
        text("Сохранить").performClick()
        settle()

        val saved = all().single()
        assertEquals("Йога", saved.title)
        assertEquals(ReminderColor.MINT, saved.color)
        assertEquals(LocalDate(2026, 12, 29), saved.startDate)
        assertEquals(LocalTime(18, 30), saved.time)
        assertEquals(30, saved.leadMinutes)
        assertEquals(
            Recurrence.Rule(Frequency.WEEKLY, 2, setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY), end = RecurrenceEnd.Count(10)), saved.recurrence,
        )
        assertEquals(ldt("2026-12-29T18:30"), saved.next)
        assertEquals(listOf("Повиснет 29 декабря в 18:00"), messages)
        assertEquals(1, closed)
    }

    @Test fun doubleTapSavesOnce() {
        show { Editor() }
        typeName("Хлеб")
        rule.mainClock.autoAdvance = false
        val save = text("Сохранить")
        rule.runOnUiThread {
            val click = save.fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
            click(); click()
        }
        rule.mainClock.autoAdvance = true
        settle()
        assertEquals(1, all().size)
        assertEquals(1, closed)
        assertEquals(listOf("Повиснет сегодня в 15:00"), messages)
    }

    @Test fun rotationDuringSaveKeepsResult() {
        val gate = CompletableDeferred<Unit>()
        val tester = StateRestorationTester(rule)
        tester.setContent { SticklyTheme(false) { Editor() } }
        typeName("Хлеб")
        faulty.gate = gate
        text("Сохранить").performClick()
        tester.emulateSavedInstanceStateRestore()
        text("Сохранить").assertIsNotEnabled()
        gate.complete(Unit); settle()
        assertEquals(1, closed)
        assertEquals("Хлеб", all().single().title)
    }

    @Test fun savingAgainUpdatesTheSameReminder() {
        show { Editor() } // экран в тесте не закрывается, как если бы «закрыть» потерялось
        typeName("Хлеб")
        text("Сохранить").performClick(); settle()
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("Хлеб и молоко")
        text("Сохранить").performClick(); settle()
        assertEquals("Хлеб и молоко", all().single().title)
    }

    @Test fun failedSaveKeepsDraft() {
        show { Editor() }
        typeName("Хлеб")
        faulty.broken = true
        text("Сохранить").performClick(); settle()
        assertEquals(listOf("Не получилось. Попробуйте ещё раз"), messages)
        assertEquals(0, closed)
        faulty.broken = false
        text("Сохранить").performClick(); settle()
        assertEquals(1, all().size)
    }

    @Test fun restoreFromHistory() {
        sample()
        runBlocking { service.complete(1) }
        show { Editor(1) }
        tap("История")
        text("Вернуть").performScrollTo().performClick(); settle()
        assertEquals(ldt("2026-12-24T09:00"), all().first { it.id == 1L }.next)
        assertEquals(listOf("Уже висит"), messages)
        assertEquals(0, closed)
        text("Отложить").assertIsDisplayed()
    }

    private fun digits(field: String) = rule.onNode(hasContentDescription(field) and hasSetTextAction())
    private fun type(field: String, value: String) { digits(field).performTextReplacement(value); settle() }

    @Test fun typeTimeWithDigits() {
        show { Editor() }
        typeName("Стоматолог"); tap("Время")
        rule.onNodeWithContentDescription("Часы").performTouchInput { click(center) }
        settle()
        digits("Часы").assertIsFocused()
        shot("time_typing_light")
        type("Часы", "24"); type("Часы", "18")
        digits("Минуты").assertIsFocused()
        type("Минуты", "60"); type("Минуты", "47")
        digits("Минуты").assertDoesNotExist() // дописали — снова колесо
        text("18:47").assertExists()
        tap(":30")
        text("Сохранить").performClick(); settle()
        assertEquals(LocalTime(18, 30), all().single().time)
    }

    @Test fun singleHourDigitMovesToMinutes() {
        show { Editor() }
        tap("Время")
        rule.onNodeWithContentDescription("Часы").performTouchInput { click(center) }
        settle()
        type("Часы", "7")
        digits("Минуты").assertIsFocused()
        text("07:00").assertExists()
    }

    @Test fun customLead() {
        show { Editor() }
        typeName("Поезд"); tap("Повесить заранее"); tap("Другое")
        type("За сколько", "3")
        tap("Часы")
        shot("lead_custom_light")
        text("3 часа").assertExists()
        text("Сохранить").performClick(); settle()
        assertEquals(180, all().single().leadMinutes)
    }

    @Test fun nowChipPinsImmediately() {
        show { Editor() }
        typeName("Выключить утюг")
        tap("Сейчас")
        text("Повиснет сразу после сохранения").assertExists()
        text("Сохранить").performClick(); settle()
        assertEquals(ldt("2026-12-26T14:35"), all().single().next)
        assertEquals(listOf("Уже висит"), messages)
    }

    @Test fun passedTimeIsExplainedButAllowed() {
        show { Editor(date = LocalDate(2026, 12, 25)) }
        typeName("Отчёт")
        text("Это время уже прошло — напоминание повиснет сразу").assertExists()
        text("Сохранить").assertIsEnabled()
    }

    @Test fun monthlyLastWeekday() {
        show { Editor() }
        openRepeat("Месяц"); tap("Последняя суббота")
        text("Сохранить").performClick(); settle()
        assertEquals(Recurrence.Rule(Frequency.MONTHLY, monthlyMode = MonthlyMode.NthWeekday(-1, DayOfWeek.SATURDAY)), all().single().recurrence)
    }

    @Test fun chosenDates() {
        show { Editor() }
        openRepeat("Выбранные даты")
        press("29 декабря, вторник"); press("31 декабря, четверг"); press("26 декабря, суббота, сегодня")
        text("Выбрано: 2").assertExists()
        text("Задаётся в повторе").assertExists()
        rule.onNodeWithContentDescription("25 декабря, пятница").assertIsNotEnabled()
        text("Сохранить").performClick(); settle()
        val saved = all().single()
        assertEquals(LocalDate(2026, 12, 29), saved.startDate)
        assertEquals(Recurrence.Dates(setOf(LocalDate(2026, 12, 29), LocalDate(2026, 12, 31))), saved.recurrence)
    }

    @Test fun untilCannotBeBeforeFirstOccurrence() {
        show { Editor(date = LocalDate(2026, 12, 29)) }
        openRepeat("День"); tap("До даты")
        press("Предыдущий месяц")
        rule.onNodeWithContentDescription("28 декабря, понедельник").assertIsNotEnabled()
        press("30 декабря, среда")
        text("Каждый день, до 30 декабря").assertExists()
    }

    @Test fun editTitleKeepsProgressAndSnooze() {
        sample()
        show { Editor(4) }
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("Оплатить интернет и телефон")
        text("Сохранить").performClick(); settle()
        val saved = all().first { it.id == 4L }
        assertEquals("Оплатить интернет и телефон", saved.title)
        assertEquals(at("2026-12-26T19:00"), saved.snoozedUntil)
        assertEquals(listOf("Повиснет сегодня в 19:00"), messages)
        assertEquals(7, all().size)
    }

    @Test fun unsavedChangesDialog() {
        sample()
        show { Editor(3) }
        press("Назад")
        assertEquals(1, closed) // без изменений — сразу
        typeName("А")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        assertEquals(1, closed)
        text("Сохранить изменения?").assertIsDisplayed()
        text("Остаться").performClick(); settle()
        text("Сохранить изменения?").assertDoesNotExist()
        text("Отмена").performClick(); settle()
        text("Не сохранять").performClick(); settle()
        assertEquals(2, closed)
        assertEquals("Созвон с дизайнером", all().first { it.id == 3L }.title)
    }

    @Test fun dialogSaves() {
        sample()
        show { Editor(3) }
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("Созвон")
        press("Назад")
        rule.onAllNodesWithText("Сохранить")[1].performClick(); settle()
        assertEquals("Созвон", all().first { it.id == 3L }.title)
        assertEquals(1, closed)
    }

    @Test fun unnamedDraftCannotBeSavedFromDialog() {
        show { Editor() }
        tap("Вечером"); press("Назад")
        text("Выйти без сохранения?").assertIsDisplayed()
        text("Не сохранять").performClick(); settle()
        assertEquals(1, closed)
        assertTrue(all().isEmpty())
    }

    @Test fun pinnedActions() {
        sample()
        show { Editor(1) }
        text("Отложить").performClick(); settle()
        assertEquals(listOf("snooze 1"), opened)
        text("Выполнено").performClick(); settle()
        assertEquals(ldt("2026-12-26T09:00"), completed.single().occurrence)
        assertEquals(ldt("2026-12-27T09:00"), all().first { it.id == 1L }.next)
        assertEquals(1, closed)
    }

    @Test fun deleteReturnsSnapshot() {
        sample()
        show { Editor(1) }
        press("Удалить")
        assertEquals(2, deleted.single().history.size)
        assertEquals(1, closed)
        assertNull(all().find { it.id == 1L })
    }

    @Test fun draftSurvivesRecreation() {
        val tester = StateRestorationTester(rule)
        tester.setContent { SticklyTheme(false) { Editor() } }
        typeName("Черновик"); tap("Завтра утром"); tap("Повтор"); tap("Неделя")
        tester.emulateSavedInstanceStateRestore()
        settle()
        text("Черновик").assertExists()
        text("Каждую неделю: вс").assertExists()
        press("Назад")
        text("Сохранить изменения?").assertIsDisplayed()
    }

    // --- Поведение: календарь ---

    @Test fun tapDayShowsItsReminders() {
        sample()
        show { Calendar() }
        text("Купить корм Барсику").assertExists()
        press("29 декабря, вторник, 3 напоминания")
        text("29 декабря, вторник").assertExists()
        text("День рождения мамы").assertExists()
        text("Купить корм Барсику").assertDoesNotExist()
        press("Новое напоминание")
        assertEquals(listOf("new 2026-12-29"), opened)
    }

    @Test fun neighbourDaySwitchesMonth() {
        show { Calendar() }
        press("2 января, суббота, нет напоминаний")
        text("Январь 2027").assertExists()
        text("2 января, суббота").assertExists()
        text("Сегодня").performClick(); settle()
        text("Декабрь 2026").assertExists()
        text("26 декабря, суббота").assertExists()
    }

    @Test fun swipeSelectsFirstDayOrToday() {
        show { Calendar() }
        rule.onNodeWithContentDescription("16 декабря, среда, нет напоминаний").performTouchInput { swipeLeft(startX = 200f, endX = -700f) }
        settle()
        text("1 января, пятница").assertExists()
        press("Предыдущий месяц")
        text("26 декабря, суббота").assertExists()
    }

    @Test fun monthViewReturnsToDay() {
        sample()
        show { Calendar() }
        press("Показать месяц целиком")
        text("26 декабря, суббота").assertDoesNotExist()
        rule.onNodeWithContentDescription("29 декабря, вторник, 3 напоминания").performScrollTo().performClick(); settle()
        text("29 декабря, вторник").assertExists()
        rule.onNodeWithContentDescription("29 декабря, вторник, 3 напоминания").assertIsSelected()
    }

    @Test fun goToMonth() {
        show { Calendar() }
        text("Декабрь 2026").performClick(); settle()
        press("Следующий год")
        text("Март").performClick(); settle()
        text("Март 2027").assertExists()
        text("1 марта, понедельник").assertExists()
    }

    @Test fun cardActions() {
        use(listOf(reminder(2, "Корм", "2026-12-26T14:30")))
        show { Calendar() }
        text("Корм").performScrollTo().performTouchInput { longClick() }
        text("Корм").performClick()
        text("Отложить").performScrollTo().performClick()
        text("Выполнено").performScrollTo().performClick(); settle()
        assertEquals(listOf("actions 2", "open 2", "snooze 2", "done 2 2026-12-26T14:30"), opened)
    }

    @Test fun onlyLatestClosingCanBeRestored() {
        sample()
        show { Calendar() }
        press("22 декабря, вторник, 1 напоминание")
        text("Пропущено").assertExists()
        text("Вернуть").assertDoesNotExist()
        press("23 декабря, среда, 1 напоминание")
        text("Вернуть").performScrollTo().performClick(); settle()
        assertEquals(51L, restored.single().id)
    }

    @Test fun lastCardScrollsAboveFab() {
        sample()
        show { Calendar() }
        rule.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Декабрь 2026"))).performScrollToNode(hasText("Оплатить интернет"))
        repeat(3) { rule.onRoot().performTouchInput { swipeUp() } }
        settle()
        val card = text("Оплатить интернет").fetchSemanticsNode().boundsInRoot
        val fab = rule.onNodeWithContentDescription("Новое напоминание").fetchSemanticsNode().boundsInRoot
        assertTrue(card.bottom <= fab.top, "$card $fab")
        shot("calendar_scrolled_end")
    }
}
