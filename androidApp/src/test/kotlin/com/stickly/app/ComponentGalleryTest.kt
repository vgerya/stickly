package com.stickly.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.stickly.core.model.ReminderColor
import com.stickly.ui.components.*
import com.stickly.ui.theme.SticklyTheme
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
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
class ComponentGalleryTest {
    @get:Rule val rule = createComposeRule()

    @Before fun resources() = initComposeResources()

    private fun shot(name: String, dark: Boolean, fontScale: Float = 1f, content: @Composable () -> Unit) {
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                SticklyTheme(darkTheme = dark) { Box(Modifier.background(MaterialTheme.colorScheme.background)) { content() } }
            }
        }
        rule.onRoot().captureRoboImage("build/shots/gallery/$name.png")
    }

    @Test fun listLight() = shot("list_light", false) { ListScreen() }
    @Test fun listDark() = shot("list_dark", true) { ListScreen() }
    @Test fun listBigFont() = shot("list_light_font150", false, 1.5f) { ListScreen() }
    @Config(qualifiers = "ru-w360dp-h640dp-320dpi")
    @Test fun listNarrow() = shot("list_dark_360_font130", true, 1.3f) { ListScreen() }
    @Config(qualifiers = "ru-w412dp-h1250dp-420dpi")
    @Test fun colorsLight() = shot("colors_light", false) { ColorCards() }
    @Config(qualifiers = "ru-w412dp-h1250dp-420dpi")
    @Test fun colorsDark() = shot("colors_dark", true) { ColorCards() }
    @Config(qualifiers = "ru-w412dp-h1250dp-420dpi")
    @Test fun controlsLight() = shot("controls_light", false) { Controls() }
    @Config(qualifiers = "ru-w412dp-h1250dp-420dpi")
    @Test fun controlsDark() = shot("controls_dark", true) { Controls() }
    @Config(qualifiers = "ru-w412dp-h1600dp-420dpi")
    @Test fun controlsBigFont() = shot("controls_light_font150", false, 1.5f) { Controls() }
    @Test fun calendarLight() = shot("calendar_light", false) { Calendar(MonthGridStyle.BARS) }
    @Test fun calendarDark() = shot("calendar_dark", true) { Calendar(MonthGridStyle.BARS) }
    @Test fun calendarTitlesLight() = shot("calendar_titles_light", false) { Calendar(MonthGridStyle.TITLES) }
    @Test fun calendarTitlesDark() = shot("calendar_titles_dark", true) { Calendar(MonthGridStyle.TITLES) }
    @Config(qualifiers = "ru-w412dp-h1200dp-420dpi")
    @Test fun calendarBigFont() = shot("calendar_light_font150", false, 1.5f) { Calendar(MonthGridStyle.BARS) }
    @Test fun emptyLight() = shot("empty_light", false) { Empty() }
    @Test fun emptyDark() = shot("empty_dark", true) { Empty() }
    @Test fun icon() = shot("icon", false) { AppIcon() }

    @Test fun wheelScrollsSnapsAndIsAdjustable() {
        var time by mutableStateOf(LocalTime(9, 0))
        rule.setContent { SticklyTheme(false) { TimeWheelPicker(time, { time = it }) } }
        rule.onNodeWithContentDescription("Часы").performTouchInput { swipeUp() }
        rule.waitForIdle()
        assertNotEquals(9, time.hour)
        assertEquals(0, time.minute)
        rule.onNodeWithContentDescription("Минуты").performSemanticsAction(SemanticsActions.SetProgress) { it(45f) }
        rule.waitForIdle()
        assertEquals(45, time.minute)
        // Внешняя смена значения не порождает обратных событий.
        rule.runOnIdle { time = LocalTime(23, 59) }
        rule.waitForIdle()
        assertEquals(LocalTime(23, 59), time)
    }

    @Test fun headerCollapsesOnScroll() {
        rule.setContent { SticklyTheme(false) { ListScreen() } }
        rule.onNodeWithText("Купить корм Барсику").performTouchInput { swipeUp() }
        rule.waitForIdle()
        rule.onNodeWithText("Напоминания").assertIsDisplayed()
        rule.onNodeWithText("2 висят").assertDoesNotExist()
    }

    @Test fun cardButtonsWork() {
        val calls = mutableListOf<String>()
        rule.setContent {
            SticklyTheme(false) {
                ReminderCard("Т", "09:00", ReminderCardState.PINNED, ReminderColor.SKY, { calls += "open" }, RailMark("09:00", past = true), onDone = { calls += "done" }, onSnooze = { calls += "snooze" })
            }
        }
        rule.onNodeWithText("Выполнено").performClick()
        rule.onNodeWithText("Отложить").performClick()
        rule.onNodeWithText("Т").performClick()
        assertEquals(listOf("done", "snooze", "open"), calls)
    }
}

@Composable
private fun ListScreen() {
    LargeTitleScaffold(
        title = "Напоминания", subtitle = "2 висят",
        actions = { HeaderAction(Icons.Rounded.Search, "Поиск", {}); HeaderAction(Icons.Rounded.Settings, "Настройки", {}) },
        bottomBar = {
            SticklyNavigationBar(
                listOf(SticklyNavItem("Список", Icons.Rounded.PushPin, 2, "2 висят"), SticklyNavItem("Календарь", Icons.Rounded.CalendarMonth)), 0, {},
            )
        },
        floatingActionButton = { SticklyFab("Новое напоминание", {}) },
    ) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { ReminderCard("Выпить витамины", "Сегодня, 09:00", ReminderCardState.OVERDUE, ReminderColor.CORAL, {}, RailMark("09:00", past = true), repeatText = "Каждый день", missedText = "Пропущено: 3", onDone = {}, onSnooze = {}) }
            item { ReminderCard("Купить корм Барсику", "Сегодня, 14:30", ReminderCardState.PINNED, ReminderColor.AMBER, {}, RailMark("09:00", past = true), notes = "Сухой, большая пачка. Магазин у метро закрывается в девять", onDone = {}, onSnooze = {}) }
            item { SectionHeader("Предстоит", count = 3) }
            item { ReminderCard("Созвон с дизайнером", "Сегодня, 18:00", ReminderCardState.UPCOMING, ReminderColor.INDIGO, {}, RailMark("09:00", past = true), repeatText = "По вторникам и четвергам") }
            item { ReminderCard("Оплатить интернет", "Отложено до 19:00", ReminderCardState.SNOOZED, ReminderColor.MINT, {}, RailMark("09:00", past = true)) }
            item { ReminderCard("Поздравить маму", "Завтра, весь день", ReminderCardState.UPCOMING, ReminderColor.VIOLET, {}, RailMark("09:00", past = true), repeatText = "Каждый год") }
            item { SectionHeader("Выполнено") }
            item { ReminderCard("Полить цветы", "Сегодня, 08:12", ReminderCardState.DONE, ReminderColor.LIME, {}, RailMark("09:00", past = true), onRestore = {}) }
        }
    }
}

@Composable
private fun ColorCards() {
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ReminderColor.entries.take(5).forEach { ReminderCard(it.name, "Сегодня, 09:00", ReminderCardState.PINNED, it, {}, RailMark("09:00", past = true), onDone = {}, onSnooze = {}) }
        ReminderColor.entries.drop(5).forEach { ReminderCard(it.name, "Сегодня, 09:00", ReminderCardState.OVERDUE, it, {}, RailMark("09:00", past = true), missedText = "Пропущено: 2") }
        ReminderCard("Выполненное", "Вчера, 21:05", ReminderCardState.DONE, ReminderColor.SKY, {}, RailMark("09:00", past = true), onRestore = {})
    }
}

@Composable
private fun Controls() {
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Island {
            SettingRow("Весь день", icon = Icons.Rounded.Schedule, checked = false, onCheckedChange = {})
            IslandDivider()
            SettingRow("Время", icon = Icons.Rounded.Notifications, value = "09:41", onClick = {}, expanded = true, expandedContent = { TimeWheelPicker(LocalTime(9, 41), {}) })
        }
        Island {
            SettingRow("Повтор", icon = Icons.Rounded.Repeat, value = "Каждые 2 недели", onClick = {}, expanded = true, expandedContent = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SegmentedChoice(listOf("День", "Неделя", "Месяц", "Год"), 1, {})
                    WeekdayPicker(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), {})
                    Stepper(2, "2 недели", {})
                    ChipGroup(listOf("Никогда", "До даты", "Число раз"), 0, {})
                }
            })
            IslandDivider()
            SettingRow("Вибрация", icon = Icons.Rounded.Vibration, supportingText = "Когда напоминание появляется", checked = true, onCheckedChange = {})
        }
        Island(Modifier) { Box(Modifier.padding(12.dp)) { ColorPicker(ReminderColor.MINT, {}) } }
        NoticeCard("Уведомления выключены", "Напоминания не смогут висеть в шторке.", "Включить", {}, icon = Icons.Rounded.NotificationsOff)
        AdaptiveButtonRow { SticklyButton("Удалить", {}, style = SticklyButtonStyle.DESTRUCTIVE); SticklyButton("Отмена", {}, style = SticklyButtonStyle.SECONDARY); SticklyButton("Сохранить", {}) }
    }
}

@Composable
private fun Calendar(style: MonthGridStyle) {
    val month = LocalDate(2026, 12, 1)
    val names = listOf("Витамины", "Корм", "Созвон", "Интернет", "Мама")
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Island {
            Column(Modifier.padding(8.dp)) {
                MonthHeader("Декабрь 2026", {}, {}, onTitleClick = {}, onToday = {})
                MonthGrid(
                    month, LocalDate(2026, 12, 26), setOf(LocalDate(2026, 12, 29)), {}, { it.toString() }, style = style,
                    marks = { d -> if (d.month != month.month) emptyList() else List(listOf(0, 1, 3, 0, 2, 5, 1)[d.day % 7]) { i -> DayMark(ReminderColor.entries[(d.day + i * 3) % 8], names[i], done = d.day < 20) } },
                )
            }
        }
        if (style == MonthGridStyle.BARS) {
            SectionHeader("29 декабря, вторник", count = 1)
            ReminderCard("Созвон с дизайнером", "18:00", ReminderCardState.UPCOMING, ReminderColor.INDIGO, {}, RailMark("09:00", past = true), repeatText = "По вторникам")
        }
    }
}

@Composable
private fun Empty() {
    Column(Modifier.fillMaxWidth()) {
        EmptyState("Пока ничего не висит", "Создайте напоминание — оно останется в шторке, пока вы его не выполните.", actionText = "Создать напоминание", onAction = {})
        EmptyState("Всё сделано", "Следующее повиснет завтра в 09:00.", illustration = EmptyIllustration.ALL_CLEAR)
        EmptyState("Ничего не нашлось", "Попробуйте другое слово.", illustration = EmptyIllustration.NOTHING_FOUND)
    }
}

@Composable
private fun AppIcon() {
    Row(Modifier.background(Color.White).padding(24.dp), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
        // Адаптивная иконка 108dp, видимая маска — 72dp.
        Box(Modifier.size(96.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.requiredSize(144.dp))
            Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(144.dp))
        }
        Box(Modifier.size(96.dp).clip(CircleShape).background(Color(0xFFDDE3FF)), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_launcher_monochrome), null, Modifier.requiredSize(144.dp), tint = Color(0xFF26315E))
        }
        Box(Modifier.background(Color(0xFF202124)).padding(16.dp)) { Icon(painterResource(R.drawable.ic_notification), null, Modifier.size(24.dp), tint = Color.White) }
        Box(Modifier.background(Color(0xFF202124)).padding(8.dp)) { Icon(painterResource(R.drawable.ic_notification), null, Modifier.size(64.dp), tint = Color.White) }
    }
}
