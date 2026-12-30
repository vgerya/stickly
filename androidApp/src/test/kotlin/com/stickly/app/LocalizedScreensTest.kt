package com.stickly.app

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import com.stickly.ui.place.PlaceServices
import com.stickly.ui.voice.VoiceServices
import com.stickly.ui.photo.PhotoServices
import com.stickly.ui.photo.PhotoSource
import com.stickly.ui.calendar.CalendarServices
import com.stickly.ui.calendar.CalendarLink
import com.stickly.ui.calendar.PhoneCalendar
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View.MeasureSpec
import android.appwidget.AppWidgetHostView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.stickly.app.widget.WidgetForm
import com.stickly.app.widget.WidgetRenderer
import com.stickly.core.engine.ReminderService
import com.stickly.core.model.BuiltInSound
import com.stickly.core.model.Completion
import com.stickly.core.model.Folder
import com.stickly.core.model.Frequency
import com.stickly.core.model.GeoPoint
import com.stickly.core.model.Place
import com.stickly.core.model.Recurrence
import com.stickly.core.model.Reminder
import com.stickly.core.model.ReminderColor
import com.stickly.core.model.ReminderSound
import com.stickly.core.model.Season
import com.stickly.core.widget.widgetContent
import com.stickly.ui.DeepLink
import com.stickly.ui.PlatformBridge
import com.stickly.ui.ReliabilityIssue
import com.stickly.ui.SticklyApp
import com.stickly.ui.components.SeasonPicker
import com.stickly.ui.sound.SoundPick
import com.stickly.ui.sound.SoundServices
import com.stickly.ui.sound.SoundSource
import com.stickly.ui.theme.SticklyTheme
import java.io.File
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** Слова, по которым тест ходит по экранам, и житейские примеры. Эти же снимки идут в магазин. */
class Demo(
    val lang: String, val vitamins: String, val dentist: String, val dentistNote: String, val clinic: String, val street: String, val food: String,
    val flowers: String, val call: String, val internet: String, val mum: String, val heat: String, val health: String, val home: String, val work: String,
    val calendar: String, val groups: String, val settings: String, val repeat: String, val month: String, val months: String, val every: String,
    val season: String, val sound: String, val harp: String, val editGroup: String, val save: String,
    val phrase: String, val phraseTitle: String, val speak: String, val photo: String, val nag: String, val nag10: String, val arrive: String, val connect: String,
)

private val En = Demo(
    "en", "Take vitamins", "Dentist appointment", "Bring the X-ray. Booking: https://clinic.example/visit/42", "Smile Dental", "5 Garden Street",
    "Buy food for Biscuit", "Water the plants", "Call with the designer", "Pay for the internet", "Mum’s birthday", "Send heating meter reading",
    "Health", "Home", "Work", "Calendar", "Groups", "Settings", "Repeat", "Month", "Part of the year", "Every month, on day 25, 15 October to 30 April",
    "Time of year", "Sound", "Harp", "Edit group", "Save",
    "remind me to pay the bill tomorrow at 9", "Pay the bill", "Say it", "Photos", "Keep ringing until done", "Every 10 minutes", "When I arrive", "Connect calendar",
)
private val Uk = Demo(
    "uk", "Випити вітаміни", "Прийом у стоматолога", "Взяти знімок. Запис: https://clinic.example/visit/42", "Клініка", "Садова вулиця, 5",
    "Купити корм Барсику", "Полити квіти", "Дзвінок із дизайнером", "Оплатити інтернет", "День народження мами", "Передати показання тепла",
    "Здоров’я", "Дім", "Робота", "Календар", "Групи", "Налаштування", "Повтор", "Місяць", "Частина року", "Щомісяця, 25-го, з 15 жовтня по 30 квітня",
    "Період року", "Звук", "Арфа", "Змінити групу", "Зберегти",
    "нагадай завтра о дев’ятій сплатити інтернет", "Сплатити інтернет", "Сказати", "Фото", "Дзвонити, доки не виконано", "Кожні 10 хвилин", "Коли прийду", "Підключити календар",
)
private val Ru = Demo(
    "ru", "Выпить витамины", "Приём у стоматолога", "Взять снимок. Запись: https://clinic.example/visit/42", "Клиника", "Садовая улица, 5",
    "Купить корм Барсику", "Полить цветы", "Созвон с дизайнером", "Оплатить интернет", "День рождения мамы", "Передать показания тепла",
    "Здоровье", "Дом", "Работа", "Календарь", "Группы", "Настройки", "Повтор", "Месяц", "Часть года", "Каждый месяц, 25-го, с 15 октября по 30 апреля",
    "Период года", "Звук", "Арфа", "Изменить группу", "Сохранить",
    "напомни завтра в девять оплатить счёт", "Оплатить счёт", "Сказать", "Фото", "Звенеть, пока не выполнено", "Каждые 10 минут", "Когда приду", "Подключить календарь",
)

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class LocalizedScreens(private val d: Demo) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val zone = TimeZone.of("Europe/Kyiv")
    private fun at(s: String) = LocalDateTime.parse(s).toInstant(zone)
    private val now = at("2026-12-25T14:35")
    private val clock = object : Clock { override fun now(): Instant = now }
    private var link by mutableStateOf<DeepLink?>(null)
    private val played = mutableListOf<ReminderSound>()
    private lateinit var repo: FakeReminderRepository
    private val bridge = object : PlatformBridge {
        override fun reliabilityIssues() = emptyList<ReliabilityIssue>()
        override fun fix(issue: ReliabilityIssue) = Unit
        override val canAddWidget = true
        override val canChooseLanguage = true
        override val appVersion = "1.3.0"
        override val places = FakePlaces()
        override val sounds = object : SoundServices {
            override val default = MutableStateFlow<ReminderSound>(ReminderSound.BuiltIn(BuiltInSound.BELL))
            override fun setDefault(sound: ReminderSound) { default.value = sound }
            override val muted = false
            override fun play(sound: ReminderSound) { played += sound }
            override fun stop() = Unit
            override suspend fun pick(source: SoundSource, current: ReminderSound) = SoundPick.Failed
        }
    }

    private val more = object : PlatformBridge by bridge {
        override val places = object : PlaceServices by FakePlaces() {
            override val canWatch = true
            override fun watchAllowed() = true
        }
        override val voice = object : VoiceServices {
            override val available = true
            override suspend fun listen() = d.phrase
        }
        override val photos = object : PhotoServices {
            override val hasCamera = true
            override suspend fun pick(source: PhotoSource, limit: Int) = listOf("a", "b")
            override suspend fun load(name: String, maxSide: Int): ImageBitmap = ImageBitmap(200, 150).also {
                val paint = Paint().apply { color = if (name == "a") Color(0xFF7FA650) else Color(0xFFB98B5E) }
                androidx.compose.ui.graphics.Canvas(it).apply { drawRect(0f, 0f, 200f, 150f, paint); drawCircle(Offset(100f, 90f), 46f, Paint().apply { color = Color(0xFFF2E7C9) }) }
            }
        }
        override val calendar = object : CalendarServices {
            override val link = MutableStateFlow(CalendarLink())
            override suspend fun connect() = true.also {
                link.value = CalendarLink(true, listOf(PhoneCalendar(1, "olena@gmail.com", "olena@gmail.com", 0, true), PhoneCalendar(2, d.home, "olena@gmail.com", 0, false)))
            }
            override fun disconnect() = Unit
            override fun select(calendarId: Long, on: Boolean) = Unit
            override fun export(reminder: Reminder) = true
        }
    }

    /** Сказали — разобрали — показали в редакторе, дальше повтор звонка, фото и место. */
    @Config(qualifiers = "+h1700dp-night")
    @Test fun newFeatures() {
        start(platform = more)
        rule.onNodeWithContentDescription(d.speak).performClick(); settle()
        rule.onNodeWithText(d.phraseTitle).assertExists()
        shot("dark_spoken")
        rule.onNodeWithText(d.photo).performScrollTo().performClick(); settle()
        rule.onNodeWithText(d.nag).performScrollTo().performClick(); settle()
        rule.onNodeWithText(d.nag10).performClick(); settle()
        shot("dark_nag")
        rule.onNodeWithText(d.save).performClick(); settle()
        val saved = runBlocking { repo.getAll() }.single { it.title == d.phraseTitle }
        assertEquals(listOf("a", "b") to 10, saved.photos to saved.nagMinutes)
        assertEquals(LocalDateTime.parse("2026-12-26T09:00"), saved.next)
        shot("dark_list_photo")
    }

    @Config(qualifiers = "+h1000dp-night")
    @Test fun arriving() {
        start(platform = more); link = DeepLink.Open(1); settle()
        rule.onNodeWithText(d.arrive).performScrollTo().performClick(); settle()
        shot("dark_arrive")
    }

    @Config(qualifiers = "+h1000dp-night")
    @Test fun calendarLink() {
        start(platform = more)
        rule.onNodeWithContentDescription(d.settings).performClick(); settle()
        rule.onNodeWithText(d.connect).performScrollTo().performClick(); settle()
        shot("dark_calendar_link")
    }

    @Before fun resources() = initComposeResources()

    private fun item(
        id: Long, title: String, start: String, color: ReminderColor, folder: Long?, repeat: Recurrence? = null, notes: String = "",
        place: Place? = null, allDay: Boolean = false, snoozed: String? = null, next: String = start,
    ) = LocalDateTime.parse(start).let {
        Reminder(
            id = id, title = title, notes = notes, color = color, startDate = it.date, time = it.time, allDay = allDay, recurrence = repeat,
            next = LocalDateTime.parse(next), snoozedUntil = snoozed?.let(::at), createdAt = at("2026-12-01T10:00"), folderId = folder, place = place,
        )
    }

    private val folders = listOf(
        Folder(1, d.health, ReminderColor.CORAL, 0), Folder(2, d.home, ReminderColor.MINT, 1), Folder(3, d.work, ReminderColor.INDIGO, 2),
    )
    private val reminders = listOf(
        item(1, d.dentist, "2026-12-25T14:30", ReminderColor.CORAL, 1, notes = d.dentistNote, place = Place(d.clinic, d.street, GeoPoint(50.4501, 30.5234))),
        item(2, d.vitamins, "2026-12-01T09:00", ReminderColor.AMBER, 1, Recurrence.Rule(Frequency.DAILY), next = "2026-12-23T09:00"),
        item(3, d.heat, "2026-11-25T18:00", ReminderColor.SKY, 2, Recurrence.Rule(Frequency.MONTHLY, season = Season(10, 4, 15, 30)), next = "2026-12-25T18:00"),
        item(4, d.internet, "2026-12-25T10:00", ReminderColor.MINT, 2, snoozed = "2026-12-25T19:00"),
        item(5, d.flowers, "2026-12-26T09:00", ReminderColor.LIME, 2, Recurrence.Rule(Frequency.WEEKLY, 2)),
        item(6, d.call, "2026-12-29T18:00", ReminderColor.INDIGO, 3, Recurrence.Rule(Frequency.WEEKLY, weekDays = setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY))),
        item(7, d.mum, "2027-01-14T09:00", ReminderColor.VIOLET, null, Recurrence.Rule(Frequency.YEARLY), allDay = true),
        item(8, d.food, "2026-12-27T12:00", ReminderColor.AMBER, 2),
    )

    private fun start(fontScale: Float = 1f, platform: PlatformBridge = bridge) {
        val history = listOf(Completion(50, 2, LocalDateTime.parse("2026-12-22T09:00"), at("2026-12-22T09:12")))
        val service = ReminderService(FakeReminderRepository(reminders, history, folders).also { repo = it }, { }, clock) { zone }
        runBlocking { service.resync() }
        if (fontScale != 1f) { RuntimeEnvironment.setFontScale(fontScale); rule.activityRule.scenario.recreate() }
        rule.setContent { SticklyApp(service, platform, link, { link = null }) }
        await(d.vitamins)
    }

    private fun settle() = repeat(2) { rule.waitForIdle(); rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle() }
    private fun await(text: String) = rule.waitUntil(10_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun tab(text: String) { rule.onAllNodesWithText(text).onLast().performClick(); settle() }
    private fun shot(name: String) { settle(); captureScreenRoboImage("build/shots/i18n/${d.lang}/$name.png") }

    @Test fun list() { start(); shot("list") }
    @Config(qualifiers = "+night") @Test fun listDark() { start(); shot("dark_list") }
    @Config(qualifiers = "+night") @Test fun calendarDark() { start(); tab(d.calendar); shot("dark_calendar") }
    @Config(qualifiers = "+night") @Test fun groupsDark() { start(); tab(d.groups); shot("dark_groups") }
    @Config(qualifiers = "+night") @Test fun settingsDark() { start(); rule.onNodeWithContentDescription(d.settings).performClick(); shot("dark_settings") }
    @Config(qualifiers = "+night") @Test fun snoozeDark() { start(); link = DeepLink.Snooze(1); shot("dark_snooze") }
    @Config(qualifiers = "+night") @Test fun placeDark() { start(); link = DeepLink.Open(1); shot("dark_place") }
    @Config(qualifiers = "+h1100dp-night") @Test fun seasonDark() { start(); openSeason(); shot("dark_repeat") }
    @Test fun calendar() { start(); tab(d.calendar); shot("calendar") }
    @Test fun groups() { start(); tab(d.groups); shot("groups") }
    @Test fun settings() { start(); rule.onNodeWithContentDescription(d.settings).performClick(); shot("settings") }
    @Test fun snooze() { start(); link = DeepLink.Snooze(1); shot("snooze") }
    @Test fun place() { start(); link = DeepLink.Open(1); shot("place") }

    private fun openSeason() {
        link = DeepLink.Open(3); settle()
        rule.onNodeWithText(d.every).assertExists()
        rule.onNodeWithText(d.repeat).performScrollTo().performClick(); settle()
        rule.onNodeWithText(d.season).performScrollTo()
    }

    /** Тап выбирает и проигрывает, лист остаётся открытым, выбор попадает в базу. */
    @Config(qualifiers = "+h1000dp-night")
    @Test fun sound() {
        start(); link = DeepLink.Open(3); settle()
        rule.onNodeWithText(d.sound).performScrollTo().performClick(); settle()
        rule.onNodeWithText(d.harp).performScrollTo().performClick(); settle()
        assertEquals(listOf<ReminderSound>(ReminderSound.BuiltIn(BuiltInSound.HARP)), played)
        shot("dark_sound")
    }

    /** Звук группы слышат её напоминания без своего звука. */
    @Config(qualifiers = "+h1000dp-night")
    @Test fun groupSound() {
        start(); settle()
        tab(d.groups)
        rule.onNodeWithText(d.health).performClick(); settle()
        rule.onNodeWithContentDescription(d.editGroup).performClick(); settle()
        rule.onNodeWithText(d.sound).performClick(); settle()
        rule.onNodeWithText(d.harp).performScrollTo().performClick(); settle()
        ShadowDialog.getLatestDialog().let { sheet -> rule.runOnUiThread { sheet.onBackPressed() } }; settle()
        shot("dark_group_sound")
        rule.onNodeWithText(d.save).performClick(); settle()
        assertEquals(ReminderSound.BuiltIn(BuiltInSound.HARP), runBlocking { repo.getFolders() }.first { it.id == 1L }.sound)
    }

    @Config(qualifiers = "+h1100dp")
    @Test fun season() { start(); openSeason(); shot("repeat") }

    /** Крутим по-настоящему: конец месяца остаётся концом, лишнее число поджимается, границы не путаются. */
    @Config(qualifiers = "+h1100dp")
    @Test fun seasonPicking() {
        var season by mutableStateOf(Season(9, 4))
        rule.setContent { SticklyTheme(false) { SeasonPicker(season, { season = it }) } }
        fun wheel(index: Int, value: Int) {
            rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))[index].performSemanticsAction(SemanticsActions.SetProgress) { it(value.toFloat()) }
            settle()
        }
        fun side(index: Int) { rule.onAllNodes(isSelectable())[index].performClick(); settle() }
        settle(); assertEquals(Season(9, 4), season)
        wheel(0, 30 - 1); assertEquals(Season(9, 4, 30, 30), season)
        wheel(1, 2 - 1); assertEquals(Season(2, 4, 29, 30), season)
        side(1); assertEquals(Season(2, 4, 29, 30), season)
        wheel(1, 5 - 1); assertEquals(Season(2, 5, 29, 31), season)
        wheel(0, 10 - 1); wheel(1, 6 - 1); assertEquals(Season(2, 6, 29, 10), season)
        side(0); assertEquals(Season(2, 6, 29, 10), season)
    }

    /** Самое тесное: узкий экран и крупный шрифт. */
    @Config(qualifiers = "+w360dp-h780dp")
    @Test fun narrow() {
        start(1.3f); shot("narrow_list")
        link = DeepLink.New(); settle()
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput(d.heat)
        shot("narrow_new")
        rule.onNodeWithText(d.repeat).performScrollTo().performClick(); settle()
        rule.onNodeWithText(d.month).performScrollTo().performClick(); settle()
        rule.onNodeWithText(d.months).performScrollTo().performClick()
        shot("narrow_repeat")
    }

    @Test fun widget() {
        val context = rule.activity
        val density = context.resources.displayMetrics.density
        val (w, h) = (350 * density).toInt() to (330 * density).toInt()
        val views = WidgetRenderer(context, now, zone).render(1, widgetContent(reminders, folders, null, now, zone), WidgetForm.of(350f, 330f))
        rule.runOnUiThread {
            val host = AppWidgetHostView(context)
            host.addView(views.apply(context, host))
            repeat(2) {
                host.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
                host.layout(0, 0, w, h)
                shadowOf(android.os.Looper.getMainLooper()).idle()
            }
            val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { host.draw(Canvas(it)) }
            File("build/shots/i18n/${d.lang}/widget.png").apply { parentFile!!.mkdirs() }.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}

@Config(sdk = [35], qualifiers = "en-w412dp-h915dp-420dpi") class EnglishScreensTest : LocalizedScreens(En)
@Config(sdk = [35], qualifiers = "uk-w412dp-h915dp-420dpi") class UkrainianScreensTest : LocalizedScreens(Uk)
@Config(sdk = [35], qualifiers = "ru-w412dp-h915dp-420dpi") class RussianScreensTest : LocalizedScreens(Ru)
