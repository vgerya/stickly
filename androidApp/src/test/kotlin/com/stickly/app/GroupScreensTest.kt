package com.stickly.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.stickly.core.engine.ReminderService
import com.stickly.core.model.Folder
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
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-w412dp-h915dp-420dpi")
class GroupScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val zone = TimeZone.of("Europe/Moscow")
    private fun at(s: String) = LocalDateTime.parse(s).toInstant(zone)
    private val now = at("2026-12-26T14:35")
    private val clock = object : Clock { override fun now(): Instant = now }
    private lateinit var repo: FakeReminderRepository
    private var link by mutableStateOf<DeepLink?>(null)
    private val widgetRequests = mutableListOf<Long?>()
    private var canAddWidget = false
    private val bridge = object : PlatformBridge {
        override fun reliabilityIssues() = emptyList<ReliabilityIssue>()
        override fun fix(issue: ReliabilityIssue) = Unit
        override val canAddWidget get() = this@GroupScreensTest.canAddWidget
        override fun addWidget(folderId: Long?) { widgetRequests += folderId }
    }

    @Before fun resources() = initComposeResources()

    private fun reminder(
        id: Long, title: String, start: String, color: ReminderColor, folder: Long?, recurrence: Recurrence? = null, done: Boolean = false,
        allDay: Boolean = false, snoozed: String? = null,
    ) = LocalDateTime.parse(start).let {
        Reminder(
            id = id, title = title, color = color, startDate = it.date, time = it.time, recurrence = recurrence,
            next = if (done) null else it, createdAt = at("2026-12-01T10:00"), folderId = folder,
            allDay = allDay, snoozedUntil = snoozed?.let(::at),
        )
    }

    private fun sample() = FakeReminderRepository(
        listOf(
            reminder(1, "Выпить витамины", "2026-12-23T09:00", ReminderColor.CORAL, 10, Recurrence.Rule(Frequency.DAILY)),
            reminder(2, "Записаться к стоматологу", "2026-12-28T10:00", ReminderColor.CORAL, 10),
            reminder(3, "Купить корм Барсику", "2026-12-26T14:30", ReminderColor.AMBER, 11),
            reminder(4, "Полить цветы", "2026-12-26T18:00", ReminderColor.MINT, 11, Recurrence.Rule(Frequency.WEEKLY)),
            reminder(5, "Вынести ёлку", "2027-01-14T12:00", ReminderColor.MINT, 11),
            reminder(6, "Созвон с дизайнером", "2026-12-29T18:00", ReminderColor.INDIGO, 12, Recurrence.Rule(Frequency.WEEKLY)),
            reminder(7, "Сдать отчёт", "2026-12-31T12:00", ReminderColor.INDIGO, 12),
            reminder(8, "Поздравить маму", "2026-12-27T09:00", ReminderColor.VIOLET, null, Recurrence.Rule(Frequency.YEARLY)),
            reminder(9, "Поменять фильтр", "2026-12-20T09:00", ReminderColor.MINT, 11, done = true),
        ),
        folders = listOf(
            Folder(10, "Здоровье", ReminderColor.CORAL, 0), Folder(11, "Дом", ReminderColor.MINT, 1),
            Folder(12, "Работа", ReminderColor.INDIGO, 2), Folder(13, "Поездки", ReminderColor.SKY, 3),
        ),
    )

    private fun start(data: FakeReminderRepository = sample(), fontScale: Float = 1f) {
        repo = data
        val service = ReminderService(data, { }, clock) { zone }
        runBlocking { service.resync() }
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
        rule.waitForIdle(); rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle()
        captureScreenRoboImage("build/shots/groups/$name.png")
    }

    private fun tap(text: String) { rule.onNodeWithText(text).performClick(); rule.waitForIdle() }
    private fun press(description: String) { rule.onNodeWithContentDescription(description).performClick(); rule.waitForIdle() }
    /** Строка редактора ниже края экрана. */
    private fun tapBelow(text: String) { rule.onNodeWithText(text).performScrollTo().performClick(); rule.waitForIdle() }
    private fun openGroups(first: String = "Здоровье") { tap("Группы"); await(first) }
    private fun field(description: String) = rule.onNode(hasSetTextAction() and hasContentDescription(description))
    private fun stored(id: Long) = runBlocking { repo.get(id) }
    private fun folders() = runBlocking { repo.getFolders() }
    private fun reveal(text: String) = rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))

    // --- Снимки ---

    @Test fun groupsLight() { start(); openGroups(); shot("groups_light") }
    @Config(qualifiers = "+night")
    @Test fun groupsDark() { start(); openGroups(); shot("groups_dark") }
    @Test fun groupsEmpty() { start(FakeReminderRepository()); openGroups("Групп пока нет"); shot("groups_empty_light") }
    @Config(qualifiers = "ru-w360dp-h640dp-320dpi")
    @Test fun groupsNarrow() { start(); openGroups(); shot("groups_360") }
    @Test fun groupsBigFont() { start(fontScale = 1.5f); openGroups(); shot("groups_font150") }
    @Config(qualifiers = "ru-w360dp-h740dp-320dpi")
    @Test fun groupsNarrowBigFont() { start(fontScale = 1.5f); openGroups(); shot("groups_360_font150") }
    @Test fun groupLight() { start(); openGroups(); tap("Дом"); await("Купить корм Барсику"); shot("group_light") }
    @Config(qualifiers = "+night")
    @Test fun groupDark() { start(); openGroups(); tap("Дом"); await("Купить корм Барсику"); shot("group_dark") }
    @Test fun groupEmpty() { start(); openGroups(); tap("Поездки"); await("В группе пока пусто"); shot("group_empty_light") }
    @Test fun groupEditSheet() { start(); openGroups(); tap("Дом"); press("Изменить группу"); shot("group_edit_light") }
    @Test fun addSheet() {
        start(); openGroups(); tap("Поездки"); tap("Добавить существующие"); tap("Полить цветы"); tap("Поздравить маму"); shot("group_add_light")
    }
    @Test fun listWithGroups() { start(); await("Выпить витамины"); shot("list_light") }
    @Test fun editorRow() {
        start(); link = DeepLink.New(11); await("Сохранить")
        rule.onNode(hasSetTextAction() and hasText("Что не забыть?")).performTextInput("Купить лампочки")
        tapBelow("Группа"); shot("editor_light")
        tap("Новая группа"); shot("editor_new_group_light")
    }
    @Test fun moveSheet() { start(); openActions("Выпить витамины"); tap("В группу…"); shot("move_light") }

    // --- Поведение ---

    private fun openActions(title: String) {
        await(title)
        rule.onNodeWithText(title).performTouchInput { longClick() }
        await("Изменить")
    }

    @Test fun createGroupThenReminderInItShowsInSummary() {
        start(FakeReminderRepository()); openGroups("Групп пока нет")
        tap("Создать группу")
        rule.onAllNodesWithText("Создать группу").onLast().assertIsNotEnabled()
        field("Название группы").performTextInput("  Дача ")
        press("Мятный")
        rule.onAllNodesWithText("Создать группу").onLast().performClick()
        await("В группе пока пусто")
        assertEquals(Folder(folders().single().id, "Дача", ReminderColor.MINT), folders().single())
        tap("Создать напоминание")
        await("Сохранить")
        rule.onNode(hasSetTextAction() and hasText("Что не забыть?")).performTextInput("Купить семена")
        tap("Вечером")
        tap("Сохранить")
        await("Купить семена")
        val saved = runBlocking { repo.getAll() }.single()
        assertEquals(folders().single().id, saved.folderId)
        assertEquals(ReminderColor.MINT, saved.color)
        press("Назад")
        rule.waitUntil(5_000) { rule.onAllNodes(hasContentDescription("Ближайшее: Сегодня, 19:00, Купить семена", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("1 напоминание").assertExists()
    }

    @Test fun duplicateNameIsRefused() {
        start(); openGroups(); press("Новая группа")
        field("Название группы").performTextInput("дом")
        await("Группа с таким названием уже есть")
        tap("Создать группу")
        assertEquals(4, folders().size)
    }

    @Test fun renameGroup() {
        start(); openGroups(); tap("Дом"); press("Изменить группу")
        field("Название группы").performTextReplacement("Квартира")
        rule.onAllNodesWithText("Сохранить").onLast().performClick()
        await("Квартира")
        assertEquals("Квартира", folders().first { it.id == 11L }.name)
    }

    @Test fun moveFromActionsSheet() {
        start(); val before = stored(1)
        openActions("Выпить витамины"); tap("В группу…")
        await("Поездки")
        tap("Поездки")
        await("Теперь в группе «Поездки»")
        assertEquals(before?.copy(folderId = 13), stored(1))
        openActions("Выпить витамины"); tap("В группу…")
        rule.onAllNodesWithText("Без группы").onLast().performClick()
        await("Перенесено: 1")
        assertNull(stored(1)?.folderId)
        tap("Отменить (2)")
        rule.waitUntil(5_000) { stored(1) == before }
    }

    @Test fun newGroupFromMoveSheet() {
        start(); openActions("Купить корм Барсику"); tap("В группу…")
        tap("Новая группа")
        field("Название группы").performTextInput("Барсик")
        rule.onNodeWithText("Создать группу").performScrollTo().performClick()
        await("Теперь в группе «Барсик»")
        assertEquals(folders().first { it.name == "Барсик" }.id, stored(3)?.folderId)
    }

    @Test fun deletedGroupKeepsRemindersAndCanBeRestored() {
        start(); val before = runBlocking { repo.getAll() }.sortedBy { it.id }
        openGroups(); tap("Дом"); press("Удалить группу")
        await("Группа удалена, напоминания остались")
        await("Дом", 0)
        assertEquals(before.map { if (it.folderId == 11L) it.copy(folderId = null) else it }, runBlocking { repo.getAll() }.sortedBy { it.id })
        tap("Отменить")
        await("Дом")
        assertEquals(before, runBlocking { repo.getAll() }.sortedBy { it.id })
    }

    @Test fun groupAndReminderDeletionAreUndoneTogether() {
        start(); val before = runBlocking { repo.getAll() }.sortedBy { it.id }
        openGroups(); tap("Дом"); openActions("Купить корм Барсику"); tap("Удалить")
        await("Напоминание удалено")
        press("Удалить группу")
        await("Удалено: 1, удалено групп: 1")
        tap("Отменить (2)")
        await("Дом")
        assertEquals(before, runBlocking { repo.getAll() }.sortedBy { it.id })
    }

    @Test fun addExisting() {
        start(); openGroups(); tap("Поездки"); tap("Добавить существующие")
        rule.onNodeWithText("Добавить").assertIsNotEnabled()
        tap("Полить цветы"); tap("Поздравить маму")
        rule.onNodeWithText("Добавить (2)").assertIsEnabled().performClick()
        await("Полить цветы"); await("Поздравить маму")
        assertEquals(listOf(13L, 13L), listOf(stored(4)?.folderId, stored(8)?.folderId))
    }

    @Test fun newGroupFromEditorKeepsDraftAndChosenColor() {
        start(); link = DeepLink.New(); await("Сохранить")
        rule.onNode(hasSetTextAction() and hasText("Что не забыть?")).performTextInput("Бассейн")
        press("Небесный")
        tapBelow("Группа"); tap("Новая группа")
        field("Название группы").performTextInput("Спорт")
        rule.onNodeWithText("Создать группу").performScrollTo().performClick()
        rule.waitUntil(5_000) { folders().any { it.name == "Спорт" } }
        rule.waitForIdle()
        tap("Сохранить")
        await("Бассейн")
        val saved = runBlocking { repo.getAll() }.first { it.title == "Бассейн" }
        assertEquals(folders().first { it.name == "Спорт" }.id, saved.folderId)
        assertEquals(ReminderColor.SKY, saved.color)
    }

    @Test fun existingNameInEditorSelectsThatGroup() {
        start(); link = DeepLink.New(); await("Сохранить")
        rule.onNode(hasSetTextAction() and hasText("Что не забыть?")).performTextInput("Обои")
        tapBelow("Группа"); tap("Новая группа")
        field("Название группы").performTextInput("ДОМ")
        rule.onNodeWithText("Создать группу").performScrollTo().performClick()
        rule.waitForIdle(); tap("Сохранить")
        rule.waitUntil(5_000) { runBlocking { repo.getAll() }.any { it.title == "Обои" && it.folderId == 11L && it.color == ReminderColor.MINT } }
        assertEquals(4, folders().size)
    }

    @Test fun linkToMissingGroupOpensPlainEditor() {
        start(); link = DeepLink.New(999); await("Сохранить")
        rule.onNodeWithText("Без группы").assertExists()
        press("Назад") // черновик не считается изменённым
        await("Сохранить", 0)
    }

    @Test fun untouchedDraftInGroupClosesSilently() {
        start(); link = DeepLink.New(11); await("Сохранить")
        rule.onNodeWithText("Дом").assertExists()
        press("Назад")
        await("Сохранить", 0)
    }

    @Test fun searchFindsByGroupName() {
        start(); await("Выпить витамины")
        press("Поиск")
        rule.onNode(hasSetTextAction()).performTextInput("работ")
        await("Созвон с дизайнером"); await("Сдать отчёт"); await("Выпить витамины", 0)
    }

    @Test fun looseReminders() {
        canAddWidget = true
        start(); openGroups()
        reveal("Без группы"); tap("Без группы")
        await("Поздравить маму")
        rule.onNodeWithText("Виджет этой группы").assertDoesNotExist()
        rule.onNodeWithContentDescription("Удалить группу").assertDoesNotExist()
        rule.onNodeWithText("Добавить существующие").assertDoesNotExist()
    }

    @Test fun groupScreenSurvivesRotation() {
        repo = sample()
        val service = ReminderService(repo, { }, clock) { zone }
        val tester = StateRestorationTester(rule)
        tester.setContent { SticklyApp(service, bridge) }
        rule.waitForIdle(); openGroups(); tap("Дом"); await("Полить цветы")
        tester.emulateSavedInstanceStateRestore()
        await("Полить цветы")
        rule.onNodeWithContentDescription("Изменить группу").assertIsDisplayed()
    }

    @Test fun widgetRowOnlyWhenSupported() {
        start(); press("Настройки")
        rule.onNodeWithText("Добавить виджет").assertDoesNotExist()
    }

    @Test fun widgetRowAsksLauncher() {
        canAddWidget = true
        start(); press("Настройки"); shot("settings_widget_light")
        tap("Добавить виджет")
        assertEquals(listOf<Long?>(null), widgetRequests)
    }

    private fun awaitSpoken(part: String) =
        rule.waitUntil(5_000) { rule.onAllNodes(hasContentDescription(part, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun everything() = runBlocking { repo.getAll() }.sortedBy { it.id }

    @Test fun summaryShowsAllDaySnoozeAndHanging() {
        start(
            FakeReminderRepository(
                listOf(
                    reminder(1, "День рождения", "2026-12-28T09:00", ReminderColor.CORAL, 1, allDay = true),
                    reminder(2, "Отложенное", "2026-12-26T09:00", ReminderColor.CORAL, 2, allDay = true, snoozed = "2026-12-26T19:00"),
                    reminder(3, "Витамины", "2026-12-26T09:00", ReminderColor.CORAL, 3, Recurrence.Rule(Frequency.DAILY)),
                    reminder(4, "Корм", "2026-12-26T14:00", ReminderColor.CORAL, 3),
                    reminder(5, "Отпуск", "2027-02-01T10:00", ReminderColor.CORAL, 3),
                ),
                folders = listOf(Folder(1, "А"), Folder(2, "Б"), Folder(3, "В")),
            ),
        )
        openGroups("А")
        awaitSpoken("Ближайшее: пн, 28 дек, весь день, День рождения")
        awaitSpoken("Ближайшее: Сегодня, 19:00, Отложенное")
        // У висящего ежедневного ближайшее — его же завтрашнее повторение.
        awaitSpoken("Ближайшее: Завтра, 09:00, Витамины")
        rule.onNodeWithText("Висит: Витамины, Корм", substring = true).assertExists()
        rule.onNodeWithText("Ещё: Отпуск", substring = true).assertExists()
    }

    @Test fun moveCanBeUndone() {
        start(); val before = everything()
        openActions("Выпить витамины"); tap("В группу…"); await("Поездки"); tap("Поездки")
        await("Теперь в группе «Поездки»")
        tap("Отменить")
        rule.waitUntil(5_000) { everything() == before }
    }

    @Test fun addExistingCanBeUndone() {
        start(); val before = everything()
        openGroups(); tap("Поездки"); tap("Добавить существующие"); tap("Полить цветы"); tap("Поздравить маму"); tap("Добавить (2)")
        await("Теперь в группе «Поездки»")
        tap("Отменить")
        rule.waitUntil(5_000) { everything() == before }
        await("В группе пока пусто")
    }

    @Test fun moveAndDeletionOfOldGroupAreUndoneTogether() {
        start(); val before = everything()
        openActions("Купить корм Барсику"); tap("В группу…"); await("Поездки"); tap("Поездки")
        await("Теперь в группе «Поездки»")
        openGroups(); tap("Дом"); press("Удалить группу")
        await("Удалено групп: 1, перенесено: 1")
        tap("Отменить (2)")
        rule.waitUntil(5_000) { everything() == before }
    }

    @Test fun undoOfMoveSurvivesMissingOldGroup() {
        start()
        openActions("Купить корм Барсику"); tap("В группу…"); await("Поездки"); tap("Поездки")
        await("Теперь в группе «Поездки»")
        runBlocking { repo.deleteFolder(11) }
        tap("Отменить")
        rule.waitUntil(5_000) { stored(3)?.folderId == null }
        assertEquals("Купить корм Барсику", stored(3)?.title)
    }

    private fun nameField(text: String) = rule.onNode(hasSetTextAction() and hasText(text))

    @Test fun linkAppliesGroupToUntouchedEditor() {
        start(); link = DeepLink.New(); await("Сохранить")
        link = DeepLink.New(11)
        await("Дом")
        press("Назад") // был один редактор, а не два
        await("Сохранить", 0)
    }

    @Test fun linkKeepsDraftUnderNewEditor() {
        start(); link = DeepLink.New(); await("Сохранить")
        nameField("Что не забыть?").performTextInput("Черновик")
        link = DeepLink.New(11)
        await("Дом")
        rule.onNodeWithText("Черновик").assertDoesNotExist()
        nameField("Что не забыть?").performTextInput("Лампочки")
        tap("Сохранить")
        await("Черновик")
        rule.onNodeWithText("Без группы").assertExists()
        tap("Сохранить")
        rule.waitUntil(5_000) { everything().size == 11 }
        assertEquals(listOf(11L, null), listOf("Лампочки", "Черновик").map { t -> everything().first { it.title == t }.folderId })
    }

    @Test fun widgetOfThisGroup() {
        canAddWidget = true
        start(); openGroups(); tap("Дом"); await("Полить цветы"); shot("group_widget_light")
        reveal("Виджет этой группы"); tap("Виджет этой группы")
        assertEquals(listOf<Long?>(11), widgetRequests)
    }

    @Test fun finishedGroupShowsDoneInsteadOfZero() {
        start(FakeReminderRepository(listOf(reminder(1, "Сделано", "2026-12-20T09:00", ReminderColor.SKY, null, done = true)), folders = listOf(Folder(1, "Пустая"))))
        openGroups("Пустая")
        rule.onNodeWithText("Выполнено: 1", substring = true).assertExists()
        rule.onAllNodesWithText("0").assertCountEquals(1) // только у пустой группы
        shot("groups_done_light")
    }

    /** Система убила приложение с открытым новым редактором, а потом нажали «+» на виджете группы. */
    private fun linkAfterRestore(draft: String?) {
        repo = sample()
        val service = ReminderService(repo, { }, clock) { zone }
        val tester = StateRestorationTester(rule)
        var restored = false
        tester.setContent { SticklyApp(service, bridge, link ?: DeepLink.New(11).takeIf { restored }, { link = null; restored = false }) }
        link = DeepLink.New(); await("Сохранить")
        if (draft != null) nameField("Что не забыть?").performTextInput(draft)
        rule.waitForIdle()
        restored = true
        tester.emulateSavedInstanceStateRestore()
        await("Дом")
    }

    @Test fun linkAfterProcessDeathReplacesUntouchedEditor() {
        linkAfterRestore(null)
        press("Назад")
        await("Сохранить", 0)
    }

    @Test fun linkAfterProcessDeathKeepsDraft() {
        linkAfterRestore("Черновик")
        rule.onNodeWithText("Черновик").assertDoesNotExist()
        press("Назад")
        await("Черновик")
        rule.onNodeWithText("Без группы").assertExists()
    }
}
