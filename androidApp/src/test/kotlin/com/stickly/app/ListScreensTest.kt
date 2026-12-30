package com.stickly.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.semantics.SemanticsActions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.stickly.core.data.ReminderRepository
import com.stickly.core.data.StorageRecovery
import com.stickly.core.engine.ReminderService
import com.stickly.core.model.Completion
import com.stickly.core.model.Frequency
import com.stickly.core.model.Recurrence
import com.stickly.core.model.Reminder
import com.stickly.core.model.ReminderColor
import com.stickly.ui.DeepLink
import com.stickly.ui.PlatformBridge
import com.stickly.ui.ReliabilityIssue
import com.stickly.ui.SticklyApp
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val Zone = TimeZone.of("Europe/Moscow")
private val Now = LocalDateTime(2026, 12, 26, 14, 35).toInstant(Zone)
private val Today = LocalDate(2026, 12, 26)

private class TestClock(var time: Instant = Now) : Clock {
    override fun now() = time
}

private class TestBridge(var issues: List<ReliabilityIssue> = emptyList()) : PlatformBridge {
    val fixed = mutableListOf<ReliabilityIssue>()
    override fun reliabilityIssues() = issues
    override fun fix(issue: ReliabilityIssue) { fixed += issue }
    override val appVersion = "1.0.0"
}

private fun reminder(
    id: Long, title: String, date: LocalDate, hour: Int, minute: Int = 0, color: ReminderColor = ReminderColor.CORAL,
    notes: String = "", recurrence: Recurrence? = null, allDay: Boolean = false, snoozedUntil: Instant? = null, done: Boolean = false,
) = Reminder(
    id = id, title = title, notes = notes, color = color, startDate = date, time = LocalTime(hour, minute), allDay = allDay,
    recurrence = recurrence, next = if (done) null else date.atTime(hour, minute), snoozedUntil = snoozedUntil, createdAt = Now - 48.hours,
)

private const val FAILED = "Не получилось. Попробуйте ещё раз"
private val Daily = Recurrence.Rule(Frequency.DAILY)

private fun sample() = FakeReminderRepository(
    listOf(
        reminder(1, "Выпить витамины", LocalDate(2026, 12, 23), 9, color = ReminderColor.CORAL, recurrence = Daily),
        reminder(2, "Купить корм Барсику", Today, 14, 30, ReminderColor.AMBER, "Сухой, большая пачка. Магазин у метро закрывается в девять"),
        reminder(3, "Созвон с дизайнером", Today, 18, color = ReminderColor.INDIGO,
            recurrence = Recurrence.Rule(Frequency.WEEKLY, weekDays = setOf(DayOfWeek.TUESDAY, DayOfWeek.SATURDAY))),
        reminder(4, "Оплатить интернет", Today, 10, color = ReminderColor.MINT, snoozedUntil = LocalDateTime(2026, 12, 26, 19, 0).toInstant(Zone)),
        reminder(5, "Поздравить маму", LocalDate(2026, 12, 27), 9, color = ReminderColor.VIOLET, allDay = true, recurrence = Recurrence.Rule(Frequency.YEARLY)),
        reminder(6, "Ёлка: убрать игрушки и отнести на переработку до закрытия пункта", LocalDate(2027, 1, 14), 12, color = ReminderColor.LIME),
        reminder(7, "Полить цветы", LocalDate(2026, 12, 25), 8, color = ReminderColor.SKY, done = true),
        reminder(8, "Забрать посылку", LocalDate(2026, 12, 24), 17, color = ReminderColor.GRAPHITE, done = true),
    ),
    listOf(
        Completion(101, 7, LocalDateTime(2026, 12, 25, 8, 0), LocalDateTime(2026, 12, 26, 8, 12).toInstant(Zone)),
        Completion(102, 8, LocalDateTime(2026, 12, 24, 17, 0), LocalDateTime(2026, 12, 24, 17, 40).toInstant(Zone)),
    ),
)

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-w412dp-h915dp-420dpi")
class ListScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val clock = TestClock()
    private val bridge = TestBridge()
    private var link by mutableStateOf<DeepLink?>(null)
    private lateinit var repo: FakeReminderRepository
    private lateinit var faulty: FaultyRepository

    @Before fun resources() = initComposeResources()

    private fun start(data: FakeReminderRepository = sample(), fontScale: Float = 1f) {
        repo = data
        faulty = FaultyRepository(data)
        val service = ReminderService(faulty, { }, clock, { Zone })
        runBlocking { service.resync() } // как при запуске приложения
        // Системная настройка, а не LocalDensity: нижний лист — отдельное окно и берёт масштаб из неё.
        if (fontScale != 1f) {
            RuntimeEnvironment.setFontScale(fontScale)
            rule.activityRule.scenario.recreate()
        }
        rule.setContent { SticklyApp(service, bridge, link, { link = null }) }
        rule.waitForIdle()
    }

    private fun await(text: String, count: Int = 1) =
        rule.waitUntil(10_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().size == count }

    private fun shot(name: String) {
        rule.waitForIdle()
        captureScreenRoboImage("build/shots/list/$name.png")
    }

    private fun stored(id: Long) = runBlocking { repo.get(id) }

    // --- Снимки ---

    @Test fun listLight() { start(); await("Выпить витамины"); shot("list_light") }
    @Config(qualifiers = "+night")
    @Test fun listDark() { start(); await("Выпить витамины"); shot("list_dark") }
    @Test fun listBigFont() { start(fontScale = 1.5f); await("Выпить витамины"); shot("list_light_font150") }
    @Config(qualifiers = "ru-w915dp-h412dp-land-420dpi")
    @Test fun listLandscape() { start(); await("Выпить витамины"); shot("list_light_land") }
    @Config(qualifiers = "ru-w412dp-h1900dp-420dpi")
    @Test fun listWhole() {
        bridge.issues = listOf(ReliabilityIssue.BATTERY_RESTRICTED)
        start(); await("Выполненные")
        rule.onNodeWithText("Выполненные").performClick()
        await("Полить цветы")
        shot("list_light_whole")
    }
    @Test fun emptyLight() { start(FakeReminderRepository()); await("Пока ничего не висит"); shot("empty_light") }
    @Config(qualifiers = "+night")
    @Test fun emptyDark() { start(FakeReminderRepository()); await("Пока ничего не висит"); shot("empty_dark") }
    @Test fun allDone() {
        start(FakeReminderRepository(listOf(reminder(7, "Полить цветы", Today, 8, done = true))))
        await("Всё сделано"); shot("all_done_light")
    }
    @Test fun snoozeLight() { start(); link = DeepLink.Snooze(1); await("30 минут"); shot("snooze_light") }
    @Config(qualifiers = "+night")
    @Test fun snoozeDark() { start(); link = DeepLink.Snooze(1); await("30 минут"); shot("snooze_dark") }
    @Test fun snoozeBigFont() { start(fontScale = 1.5f); link = DeepLink.Snooze(1); await("30 минут"); shot("snooze_light_font150") }
    @Test fun snoozeCustom() {
        start(); link = DeepLink.Snooze(2); await("Другое время")
        rule.onNodeWithText("Другое время").performClick()
        await("Дата"); shot("snooze_custom_time_light")
        rule.onNodeWithText("Дата").performClick()
        await("Декабрь 2026"); shot("snooze_custom_date_light")
    }
    @Test fun actionsLight() { start(); openActions("Выпить витамины"); shot("actions_light") }
    @Config(qualifiers = "+night")
    @Test fun actionsDark() { start(); openActions("Выпить витамины"); shot("actions_dark") }
    @Test fun settingsLight() { start(); rule.onNodeWithContentDescription("Настройки").performClick(); await("Работа в фоне"); shot("settings_ok_light") }
    @Config(qualifiers = "+night")
    @Test fun settingsProblemsDark() {
        bridge.issues = ReliabilityIssue.entries.drop(1)
        start(); rule.onNodeWithContentDescription("Настройки").performClick(); await("Исправить", 2); shot("settings_problems_dark")
    }
    @Test fun settingsProblemsBigFont() {
        bridge.issues = ReliabilityIssue.entries.drop(1)
        start(fontScale = 1.5f); rule.onNodeWithContentDescription("Настройки").performClick(); await("Исправить", 2); shot("settings_problems_light_font150")
    }
    @Test fun onboardingLight() { bridge.issues = ReliabilityIssue.entries; start(); shot("onboarding_light") }
    @Config(qualifiers = "+night")
    @Test fun onboardingDark() { bridge.issues = ReliabilityIssue.entries; start(); shot("onboarding_dark") }
    @Test fun onboardingBigFont() { bridge.issues = ReliabilityIssue.entries; start(fontScale = 1.5f); shot("onboarding_light_font150") }

    // --- Поведение ---

    private fun openActions(title: String) {
        await(title)
        rule.onNodeWithText(title).performTouchInput { longClick() }
        await("Изменить")
    }

    @Test fun doneThenUndoReturnsCardAndSurvivesTabSwitch() {
        start(); await("2 висят")
        rule.onAllNodesWithText("Выполнено").onFirst().performClick()
        await("1 висит")
        // Повторяющееся не исчезло: следующее — завтра.
        assertEquals(LocalDateTime(2026, 12, 27, 9, 0), stored(1)?.next)
        await("Отменить")
        shot("snackbar_light")
        rule.onNodeWithText("Календарь").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Отменить").assertIsDisplayed().performClick()
        rule.waitUntil(5_000) { stored(1)?.next == LocalDateTime(2026, 12, 23, 9, 0) }
        rule.onNodeWithText("Список").performClick()
        await("2 висят")
        rule.onNodeWithText("Выпить витамины").assertIsDisplayed()
        await("Отменить", 0)
    }

    @Test fun twoDoneInARowAreUndoneTogether() {
        start(); await("2 висят")
        repeat(2) {
            rule.onAllNodesWithText("Выполнено").onFirst().performClick()
            await(if (it == 0) "1 висит" else "Ничего не висит")
        }
        await("Выполнено: 2")
        rule.onNodeWithText("Отменить (2)").performClick()
        await("2 висят")
    }

    @Test fun undoCoversDifferentActions() {
        start(); await("2 висят")
        val before = listOf(stored(1), stored(2))
        openActions("Выпить витамины")
        rule.onNodeWithText("Удалить").performClick()
        await("Напоминание удалено")
        rule.onNodeWithText("Выполнено").performClick()
        await("Удалено: 1, выполнено: 1")
        shot("snackbar_two_light")
        rule.onNodeWithText("Отменить (2)").performClick()
        await("2 висят")
        assertEquals(before, listOf(stored(1), stored(2)))
    }

    @Test fun undoComesBackAfterSnoozeMessage() {
        start(); await("2 висят"); val before = stored(1)
        openActions("Выпить витамины")
        rule.onNodeWithText("Удалить").performClick()
        await("Напоминание удалено")
        rule.onNodeWithText("Отложить").performClick()
        await("1 час")
        rule.onNodeWithText("1 час").performClick()
        await("Отложено до 15:35", 2)
        await("Напоминание удалено")
        rule.onNodeWithText("Отменить").performClick()
        await("Выпить витамины")
        assertEquals(before, stored(1))
    }

    @Test fun failuresAreReportedNotCrashing() {
        start(); await("2 висят"); val before = stored(1)
        faulty.broken = true
        rule.onAllNodesWithText("Выполнено").onFirst().performClick()
        await(FAILED); await(FAILED, 0)
        rule.onAllNodesWithText("Отложить").onFirst().performClick()
        await("1 час")
        rule.onNodeWithText("1 час").performClick()
        await(FAILED); await(FAILED, 0)
        openActions("Выпить витамины")
        rule.onNodeWithText("Удалить").performClick()
        await(FAILED)
        assertEquals(before, stored(1))
    }

    @Test fun failedUndoCanBeRepeated() {
        start(); await("2 висят")
        rule.onAllNodesWithText("Выполнено").onFirst().performClick()
        await("Отменить")
        faulty.broken = true
        rule.onNodeWithText("Отменить").performClick()
        await(FAILED)
        faulty.broken = false
        await("Отменить")
        rule.onNodeWithText("Отменить").performClick()
        await("2 висят")
    }

    /** Поворот: композиция создаётся заново, ViewModel и сохранённое состояние остаются. */
    @Test fun undoSurvivesRotation() {
        repo = sample()
        val service = ReminderService(repo, { }, clock, { Zone })
        val tester = StateRestorationTester(rule)
        tester.setContent { SticklyApp(service, bridge) }
        await("2 висят")
        rule.onAllNodesWithText("Выполнено").onFirst().performClick()
        await("Отменить")
        tester.emulateSavedInstanceStateRestore()
        await("Отменить")
        rule.onNodeWithText("Отменить").performClick()
        await("2 висят")
    }

    @Test fun snoozePresetMovesCardToToday() {
        start(); await("2 висят")
        rule.onAllNodesWithText("Отложить").onFirst().performClick()
        await("1 час")
        rule.onNodeWithText("1 час").performClick()
        await("1 висит")
        assertEquals(Now + 1.hours, stored(1)?.snoozedUntil)
        assertEquals(LocalDateTime(2026, 12, 23, 9, 0), stored(1)?.next)
        // Снекбар и карточка.
        await("Отложено до 15:35", 2)
        await("30 минут", 0)
    }

    /** Ежедневное нельзя заглушить до понедельника: завтрашнее повторение вернёт листок, и снекбар говорит об этом. */
    @Test fun snoozeMessageShowsActualTime() {
        start(); link = DeepLink.Snooze(1)
        await("В понедельник")
        rule.onNodeWithText("В понедельник").performClick()
        await("Отложено до завтра, 09:00", 2)
    }

    @Test fun snoozeCustomTimeRejectsPast() {
        start(); link = DeepLink.Snooze(2); await("Другое время")
        rule.onNodeWithText("Другое время").performClick()
        rule.onNodeWithText("15:35").assertIsDisplayed()
        val confirm = { rule.onNode(hasText("Отложить") and hasAnySibling(hasText("Назад"))) }
        confirm().assertIsEnabled()
        rule.onNodeWithContentDescription("Часы").performSemanticsAction(SemanticsActions.SetProgress) { it(10f) }
        rule.onNodeWithText("Выберите время в будущем").assertIsDisplayed()
        confirm().assertIsNotEnabled()
        rule.onNodeWithContentDescription("Часы").performSemanticsAction(SemanticsActions.SetProgress) { it(20f) }
        confirm().performClick()
        rule.waitUntil(5_000) { stored(2)?.snoozedUntil == LocalDateTime(2026, 12, 26, 20, 35).toInstant(Zone) }
    }

    @Test fun deleteThenUndoRestoresEverything() {
        start(); val before = stored(1)
        openActions("Выпить витамины")
        rule.onNodeWithText("Удалить").performClick()
        await("Напоминание удалено")
        await("Выпить витамины", 0)
        assertNull(stored(1))
        rule.onNodeWithText("Отменить").performClick()
        await("Выпить витамины")
        assertEquals(before, stored(1))
    }

    @Test fun skipClosesOccurrenceWithUndo() {
        start(); openActions("Выпить витамины")
        rule.onNodeWithText("Пропустить это повторение").performClick()
        await("Повторение пропущено")
        assertEquals(LocalDateTime(2026, 12, 27, 9, 0), stored(1)?.next)
    }

    @Test fun oneTimeReminderHasNoSkip() {
        start(); openActions("Купить корм Барсику")
        rule.onAllNodesWithText("Пропустить это повторение").assertCountEquals(0)
    }

    @Test fun restoreFromDoneSection() {
        start(); await("Выпить витамины")
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Выполненные"))
        rule.onNodeWithText("Выполненные").performClick()
        // До упора вниз: иначе кнопку закрывает FAB.
        rule.onNode(hasScrollToNodeAction()).performTouchInput { swipeUp() }
        rule.onAllNodesWithText("Вернуть").onFirst().performClick()
        rule.waitUntil(5_000) { stored(7)?.next == LocalDateTime(2026, 12, 25, 8, 0) }
    }

    @Test fun searchFindsByTitleAndNote() {
        start(); await("Выпить витамины")
        rule.onNodeWithContentDescription("Поиск").performClick()
        rule.onNode(hasSetTextAction()).performTextInput("МЕТРО")
        await("Выпить витамины", 0)
        rule.onNodeWithText("Купить корм Барсику").assertIsDisplayed()
        shot("search_light")
        rule.onNodeWithContentDescription("Очистить").performClick()
        rule.onNode(hasSetTextAction()).performTextInput("елка")
        await("Купить корм Барсику", 0)
        rule.onNode(hasText("Ёлка", substring = true)).assertIsDisplayed()
        rule.onNode(hasSetTextAction()).performTextInput("ъъ")
        await("Ничего не нашлось")
        shot("search_nothing_light")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        await("Выпить витамины")
    }

    @Test fun deepLinkSnoozeOpensSheet() {
        start(); link = DeepLink.Snooze(2)
        await("Другое время")
        assertNull(link)
        // Сдвигать нечего: повтора нет.
        rule.onNodeWithText("Купить корм Барсику\nСледующее повторение повиснет вовремя").assertDoesNotExist()
    }

    @Test fun deepLinkToDeletedReminderExplains() {
        start(); link = DeepLink.Open(999)
        await("Напоминание уже удалено")
        await("2 висят")
    }

    @Test fun cardGetsPinnedByItselfWhenTimeComes() {
        val soon = FakeReminderRepository(listOf(reminder(1, "Скоро", Today, 14, 36)))
        clock.time = LocalDateTime(2026, 12, 26, 14, 35, 59).toInstant(Zone)
        start(soon)
        await("Ничего не висит")
        clock.time = clock.time + 1.seconds
        await("1 висит")
        rule.onNodeWithText("Выполнено").assertIsDisplayed()
    }

    @Test fun midnightMovesTomorrowToToday() {
        clock.time = LocalDateTime(2026, 12, 26, 23, 59, 59).toInstant(Zone)
        start(FakeReminderRepository(listOf(reminder(1, "Утро", LocalDate(2026, 12, 27), 9))))
        await("Завтра")
        clock.time = clock.time + 1.seconds
        await("Завтра", 0)
        rule.onNodeWithText("27 декабря, воскресенье").assertIsDisplayed()
    }

    @Test fun onboardingLaterLeadsToListWithNotice() {
        bridge.issues = ReliabilityIssue.entries
        start()
        rule.onNodeWithText("Включить уведомления").performClick()
        assertEquals(listOf(ReliabilityIssue.NOTIFICATIONS_DISABLED), bridge.fixed)
        rule.onNodeWithText("Позже").performClick()
        await("Выключены: напоминания не смогут висеть в шторке")
        rule.onNodeWithText("Включить").performClick()
        assertEquals(2, bridge.fixed.size)
    }

    @Test fun damagedStorageIsExplainedOnce() {
        val flow = MutableStateFlow<StorageRecovery?>(StorageRecovery.RESTORED)
        val data = sample()
        val source = object : ReminderRepository by data {
            override val recovery = flow
            override suspend fun acknowledgeRecovery() { flow.value = null }
        }
        rule.setContent { SticklyApp(ReminderService(source, { }, clock, { Zone }), bridge) }
        await("Данные были повреждены")
        shot("recovery_light")
        rule.onNodeWithText("Понятно").performClick()
        await("Данные были повреждены", 0)
    }

    @Test fun backFromCalendarReturnsToList() {
        start(); await("2 висят")
        rule.onNodeWithText("Календарь").performClick()
        rule.waitForIdle()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        await("2 висят")
    }

    // --- Вместе с редактором и календарём ---

    @Test fun createFromListShowsCardAndMessage() {
        start(FakeReminderRepository()); await("Пока ничего не висит")
        rule.onNodeWithContentDescription("Новое напоминание").performClick()
        rule.waitForIdle()
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Позвонить врачу")
        rule.onNodeWithText("Сохранить").performClick()
        await("Позвонить врачу")
        rule.onNodeWithText("Повиснет", substring = true).assertIsDisplayed()
    }

    @Test fun snoozeFromEditorClosesIt() {
        start(); link = DeepLink.Open(2)
        await("Сохранить")
        rule.onNodeWithText("Отложить").performClick()
        await("30 минут")
        rule.onNodeWithText("30 минут").performClick()
        await("Сохранить", 0)
        await("1 висит")
        assertEquals(Now + 30.minutes, stored(2)?.snoozedUntil)
    }

    @Test fun snoozeFromNotificationKeepsDraft() {
        start(); link = DeepLink.New()
        await("Сохранить")
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Черновик")
        link = DeepLink.Snooze(2)
        await("30 минут")
        rule.onNodeWithText("30 минут").performClick()
        await("30 минут", 0)
        rule.onNodeWithText("Черновик").assertIsDisplayed()
    }

    @Test fun deleteFromEditorCanBeUndone() {
        start(); val before = stored(2)
        link = DeepLink.Open(2); await("Сохранить")
        rule.onNodeWithContentDescription("Удалить").performClick()
        await("Напоминание удалено")
        rule.onNodeWithText("Отменить").performClick()
        await("Купить корм Барсику")
        assertEquals(before, stored(2))
    }

    @Test fun calendarTabInShell() {
        start(); await("2 висят")
        rule.onNodeWithText("Календарь").performClick()
        await("Декабрь 2026"); shot("calendar_in_shell_light")
        rule.onNodeWithContentDescription("Показать месяц целиком").performClick()
        shot("calendar_month_in_shell_light")
    }
}
