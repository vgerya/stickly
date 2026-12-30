package com.stickly.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.stickly.core.engine.ReminderService
import com.stickly.core.model.Folder
import com.stickly.core.model.Frequency
import com.stickly.core.model.GeoPoint
import com.stickly.core.model.Place
import com.stickly.core.model.Recurrence
import com.stickly.core.model.Reminder
import com.stickly.core.model.ReminderColor
import com.stickly.ui.DeepLink
import com.stickly.ui.PlatformBridge
import com.stickly.ui.ReliabilityIssue
import com.stickly.ui.SticklyApp
import com.stickly.ui.place.LocateResult
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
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
class PlaceScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val zone = TimeZone.of("Europe/Moscow")
    private fun at(s: String) = LocalDateTime.parse(s).toInstant(zone)
    private val now = at("2026-12-26T14:35")
    private val clock = object : Clock { override fun now(): Instant = now }
    private val fake = FakePlaces()
    private var services: FakePlaces? = fake
    private val bridge = object : PlatformBridge {
        override fun reliabilityIssues() = emptyList<ReliabilityIssue>()
        override fun fix(issue: ReliabilityIssue) = Unit
        override val places get() = services
    }
    private val urls = mutableListOf<String>()
    private var browser = true
    private val uriHandler = object : UriHandler {
        override fun openUri(uri: String) { if (browser) urls += uri else throw IllegalArgumentException("нечем открыть") }
    }
    private lateinit var repo: FakeReminderRepository
    private var link by mutableStateOf<DeepLink?>(null)

    @Before fun resources() = initComposeResources()

    private val clinic = Place("Клиника", "Садовая улица, 5", GeoPoint(55.7652, 37.6050))

    private fun reminder(id: Long, title: String, start: String, color: ReminderColor, place: Place?, notes: String = "", folder: Long? = null, repeat: Recurrence? = null) =
        LocalDateTime.parse(start).let {
            Reminder(
                id = id, title = title, notes = notes, color = color, startDate = it.date, time = it.time, recurrence = repeat, next = it,
                createdAt = now - (id * 10).minutes, folderId = folder, place = place,
            )
        }

    private fun sample() = FakeReminderRepository(
        listOf(
            reminder(1, "Приём у стоматолога", "2026-12-26T14:30", ReminderColor.CORAL, clinic, "Взять снимок. Запись: https://clinic.example/visit/42", 1),
            reminder(2, "Забрать костюм", "2026-12-26T18:00", ReminderColor.INDIGO, Place("Ателье у метро"), "Квитанция: www.atelier.example"),
            reminder(3, "Тренировка", "2026-12-29T19:00", ReminderColor.MINT, Place("Фитнес-клуб", "Лесная улица, 20", GeoPoint(55.78, 37.59)), repeat = Recurrence.Rule(Frequency.WEEKLY)),
            reminder(4, "Полить цветы", "2026-12-27T09:00", ReminderColor.LIME, null),
        ),
        folders = listOf(Folder(1, "Здоровье", ReminderColor.CORAL)),
    )

    private fun content(data: FakeReminderRepository): @Composable () -> Unit {
        repo = data
        val service = ReminderService(data, { }, clock) { zone }
        runBlocking { service.resync() }
        return { CompositionLocalProvider(LocalUriHandler provides uriHandler) { SticklyApp(service, bridge, link, { link = null }) } }
    }

    private fun start(data: FakeReminderRepository = sample(), fontScale: Float = 1f) {
        val body = content(data)
        if (fontScale != 1f) {
            RuntimeEnvironment.setFontScale(fontScale)
            rule.activityRule.scenario.recreate()
        }
        rule.setContent(body)
        rule.waitForIdle()
    }

    private fun settle() = repeat(2) { rule.waitForIdle(); rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle() }
    private fun await(text: String, count: Int = 1) = rule.waitUntil(10_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().size == count }
    private fun tap(text: String) { rule.onNodeWithText(text).performClick(); settle() }
    private fun press(description: String) { rule.onNodeWithContentDescription(description).performClick(); settle() }
    private fun shot(name: String) { settle(); captureScreenRoboImage("build/shots/place/$name.png") }
    private fun field(description: String) = rule.onNode(hasSetTextAction() and hasContentDescription(description))
    private fun all() = runBlocking { repo.getAll() }
    private fun search(text: String) { field("Адрес или название").performTextReplacement(text); settle() }

    private fun openNew(title: String = "Врач") {
        link = DeepLink.New(); await("Сохранить")
        rule.onNode(hasSetTextAction() and hasText("Что не забыть?")).performTextInput(title)
    }
    private fun openPicker() { openNew(); rule.onNodeWithText("Место").performScrollTo().performClick(); settle() }
    private fun drag() {
        rule.onNodeWithContentDescription("Карта").performTouchInput { down(center); moveBy(Offset(-90f, 60f)); moveBy(Offset(-60f, 40f)); up() }
        settle()
    }

    // --- Снимки ---

    @Test fun recentLight() { start(); openPicker(); shot("recent_light") }
    @Test fun resultsLight() { start(); openPicker(); tap("Где я"); field("Адрес или название").performClick(); search("Стомат"); shot("results_light") }
    @Config(qualifiers = "+night")
    @Test fun resultsDark() { start(); openPicker(); search("Стомат"); shot("results_dark") }
    @Test fun mapLight() { start(); openPicker(); search("Стомат"); tap("Стоматология «Улыбка»"); shot("map_light") }
    @Config(qualifiers = "+night")
    @Test fun mapDark() { start(); openPicker(); search("Стомат"); tap("Стоматология «Улыбка»"); shot("map_dark") }
    @Test fun mapHint() { start(); openPicker(); tap("Выбрать на карте"); shot("map_hint_light") }
    @Test fun mapLifted() {
        start(); openPicker(); search("Стомат"); tap("Стоматология «Улыбка»")
        rule.onNodeWithContentDescription("Карта").performTouchInput { down(center); moveBy(Offset(-90f, 60f)); moveBy(Offset(-60f, 40f)) }
        shot("map_lifted_light")
        rule.onNodeWithText("Выбрать").assertIsNotEnabled()
    }
    @Config(qualifiers = "ru-w360dp-h640dp-320dpi")
    @Test fun mapNarrow() { start(); openPicker(); search("Стомат"); shot("results_360"); tap("Стоматология «Улыбка»"); shot("map_360") }
    @Test fun bigFont() { start(fontScale = 1.5f); openPicker(); search("Стомат"); shot("results_font150"); tap("Стоматология «Улыбка»"); shot("map_font150") }
    @Config(qualifiers = "ru-w915dp-h412dp-land-420dpi")
    @Test fun mapLandscape() { start(); openPicker(); search("Стомат"); tap("Стоматология «Улыбка»"); shot("map_land") }
    @Test fun offline() { fake.online = false; start(); openPicker(); search("Офис"); shot("offline_search_light"); search(""); tap("Выбрать на карте"); shot("offline_map_light") }
    @Test fun nothing() { start(); openPicker(); search("ъъъ"); shot("nothing_light") }
    @Test fun denied() { fake.here = LocateResult.Denied; start(); openPicker(); tap("Где я"); shot("denied_light") }
    @Test fun wordsOnly() { services = null; start(); openPicker(); rule.onNode(hasSetTextAction() and hasContentDescription("Название места")).performTextInput("Офис"); shot("words_only_light") }
    @Test fun editorLight() { start(); link = DeepLink.Open(1); await("Сохранить"); shot("editor_light") }
    @Config(qualifiers = "+night")
    @Test fun editorDark() { start(); link = DeepLink.Open(1); await("Сохранить"); shot("editor_dark") }
    @Test fun editorBigFont() { start(fontScale = 1.5f); link = DeepLink.Open(1); await("Сохранить"); rule.onNodeWithText("Клиника").performScrollTo(); shot("editor_font150") }
    @Test fun cardsLight() { start(); await("Приём у стоматолога"); shot("list_light") }
    @Config(qualifiers = "+night")
    @Test fun cardsDark() { start(); await("Приём у стоматолога"); shot("list_dark") }
    @Test fun calendarCards() { start(); tap("Календарь"); shot("calendar_light") }

    // --- Выбор ---

    /** Место → результат → «Выбрать»: три касания. */
    @Test fun searchPickSave() {
        start(FakeReminderRepository()); openPicker()
        field("Адрес или название").assertIsFocused()
        search("Стомат")
        tap("Стоматология «Улыбка»")
        assertEquals(emptyList(), fake.described) // адрес уже известен
        tap("Выбрать")
        rule.onNodeWithText("Врач").assertExists()
        rule.onNodeWithText("Стоматология «Улыбка»").assertExists()
        tap("Сохранить")
        await("Врач")
        assertEquals(fake.all[0], all().single().place)
    }

    @Test fun wordsAreChosenAtOnce() {
        fake.online = false
        start(FakeReminderRepository()); openPicker(); search("Офис")
        rule.onNodeWithText("Поиск недоступен").assertExists()
        tap("Использовать «Офис»")
        tap("Сохранить"); await("Врач")
        assertEquals(Place("Офис"), all().single().place)
    }

    @Test fun recentIsChosenAtOnce() {
        start(); openPicker(); tap("Клиника"); tap("Сохранить")
        rule.waitUntil(5_000) { all().any { it.title == "Врач" } }
        assertEquals(clinic, all().first { it.title == "Врач" }.place)
    }

    @Test fun searchWaitsForPauseAndDropsStaleAnswers() {
        val gate = CompletableDeferred<Unit>()
        fake.stubborn["Сто"] = gate
        start(); openPicker()
        val input = field("Адрес или название")
        rule.mainClock.autoAdvance = false
        input.performTextInput("С"); rule.mainClock.advanceTimeBy(150)
        input.performTextInput("т"); rule.mainClock.advanceTimeBy(150)
        assertEquals(emptyList(), fake.searches)
        rule.mainClock.autoAdvance = true
        search("Сто"); search("ъъъ")
        await("Ничего не нашлось")
        gate.complete(Unit); settle()
        rule.onNodeWithText("Ничего не нашлось").assertExists()
        assertTrue("С" !in fake.searches && "Сто" in fake.searches)
    }

    @Test fun movingPinFindsAddressAndKeepsOwnName() {
        start(FakeReminderRepository()); openPicker(); tap("Выбрать на карте")
        rule.onNodeWithText("Выбрать").assertDoesNotExist()
        drag()
        await("Тверской район")
        field("Название места").performTextReplacement("Офис")
        drag()
        assertEquals(2, fake.described.size)
        tap("Выбрать"); tap("Сохранить"); await("Врач")
        val place = all().single().place!!
        assertEquals("Офис" to "Тверской район", place.name to place.address)
        assertTrue(place.point!!.distanceTo(fake.described.last()) < 1)
    }

    /** «Выбрать» нажали раньше, чем пришёл адрес: ждём его и выбираем сами. */
    @Test fun chooseWaitsForAddress() {
        val gate = CompletableDeferred<Unit>()
        fake.addressGate = gate
        start(FakeReminderRepository()); openPicker(); tap("Выбрать на карте")
        rule.onNodeWithContentDescription("Карта").performTouchInput { down(center); moveBy(Offset(-90f, 60f)); moveBy(Offset(-60f, 40f)); up() }
        rule.waitForIdle()
        rule.onNodeWithText("Выбрать").performClick(); rule.waitForIdle()
        gate.complete(Unit); settle()
        tap("Сохранить"); await("Врач")
        assertEquals("Тверская улица, 12", all().single().place?.name)
    }

    @Test fun locateShowsAddressAndDistances() {
        start(); openPicker(); tap("Где я")
        rule.onNodeWithText("Вы примерно здесь", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Выбрать").assertDoesNotExist()
        shot("here_light")
        drag()
        rule.onNodeWithText("Выбрать").assertIsEnabled()
        field("Адрес или название").performClick(); search("Стомат")
        rule.onNodeWithText("1,1 км").assertExists()
    }

    @Test fun deniedLocationIsExplained() {
        fake.here = LocateResult.Denied
        start(); openPicker(); tap("Где я")
        rule.onNodeWithText("Без доступа к геолокации", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Открыть настройки").assertIsDisplayed()
        search("Стомат"); rule.onNodeWithText("Стоматолог и Ко").assertExists()
    }

    @Test fun failedMapCanBeRetried() {
        fake.online = false
        start(); openPicker(); tap("Выбрать на карте")
        rule.onNodeWithText("Карта не загрузилась").assertIsDisplayed()
        val before = fake.mapsCreated
        fake.online = true
        tap("Повторить")
        assertEquals(before + 1, fake.mapsCreated)
        rule.onNodeWithText("Карта не загрузилась").assertDoesNotExist()
        press("Приблизить"); press("Отдалить")
    }

    @Test fun backKeepsDraft() {
        start(); openPicker(); search("Стомат"); tap("Стоматология «Улыбка»")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        rule.onNodeWithText("Стоматолог и Ко").assertIsDisplayed() // сначала — к результатам
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        rule.onNodeWithText("Врач").assertExists()
        rule.onNodeWithText("Добавить").assertExists()
    }

    @Test fun pickerSurvivesRotation() {
        val tester = StateRestorationTester(rule)
        tester.setContent(content(FakeReminderRepository()))
        rule.waitForIdle(); openPicker(); search("Стомат"); tap("Стоматология «Улыбка»")
        field("Название места").performTextReplacement("Доктор")
        tester.emulateSavedInstanceStateRestore(); settle()
        tap("Выбрать")
        rule.onNodeWithText("Врач").assertExists()
        tap("Сохранить"); await("Врач")
        assertEquals(fake.all[0].copy(name = "Доктор"), all().single().place)
    }

    @Test fun withoutServicesOnlyWords() {
        services = null
        start(); openPicker()
        rule.onNodeWithText("Выбрать на карте").assertDoesNotExist()
        tap("Клиника")
        rule.onNodeWithContentDescription("Открыть в картах").assertDoesNotExist()
        rule.onNodeWithText("Садовая улица, 5").assertExists()
    }

    // --- Редактор и карточки ---

    @Test fun removeAndOpenPlace() {
        start(); link = DeepLink.Open(1); await("Сохранить")
        rule.onNodeWithText("Клиника").performScrollTo()
        press("Открыть в картах")
        assertEquals(listOf(clinic), fake.opened)
        fake.hasMapsApp = false
        press("Открыть в картах")
        await("Нет приложения, которое откроет карту")
        press("Убрать место"); tap("Сохранить")
        rule.waitUntil(5_000) { all().first { it.id == 1L }.place == null }
    }

    @Test fun wordsHaveNothingToOpen() {
        start(); link = DeepLink.Open(2); await("Сохранить")
        rule.onNodeWithText("Ателье у метро").performScrollTo()
        rule.onNodeWithContentDescription("Открыть в картах").assertDoesNotExist()
    }

    @Test fun openFromActionsSheet() {
        start(); await("Приём у стоматолога")
        rule.onNodeWithText("Приём у стоматолога", useUnmergedTree = true).performTouchInput { longClick() }
        await("Изменить"); shot("actions_light"); tap("Открыть в картах")
        assertEquals(listOf(clinic), fake.opened)
    }

    @Test fun searchFindsByPlace() {
        start(); await("Приём у стоматолога"); press("Поиск")
        rule.onNode(hasSetTextAction()).performTextInput("лесная"); settle()
        rule.onNodeWithText("Тренировка").assertExists()
        rule.onNodeWithText("Приём у стоматолога").assertDoesNotExist()
    }

    @Test fun linkOnCardOpensAndRestOfCardOpensEditor() {
        start(); await("Приём у стоматолога")
        val note = rule.onNodeWithText("Взять снимок", substring = true, useUnmergedTree = true)
        note.performFirstLinkClick(); settle()
        assertEquals(listOf("https://clinic.example/visit/42"), urls)
        rule.onNodeWithText("Сохранить").assertDoesNotExist()
        note.performTouchInput { click(Offset(20f, 20f)) }; settle()
        rule.onNodeWithText("Сохранить").assertExists()
        assertEquals(1, urls.size)
    }

    @Test fun linkChipsInEditor() {
        start(); openNew()
        rule.onNode(hasSetTextAction() and hasText("Заметка")).performScrollTo().performTextInput("см. www.site.ru/x, и javascript:alert(1)")
        settle();
        rule.onNodeWithContentDescription("Открыть ссылку site.ru/x").performScrollTo()
        press("Открыть ссылку site.ru/x")
        assertEquals(listOf("https://www.site.ru/x"), urls)
        browser = false
        press("Открыть ссылку site.ru/x") // браузера нет — ничего не падает
        rule.onNodeWithText("Врач").assertExists()
        assertNull(all().find { it.title == "Врач" })
    }
}
