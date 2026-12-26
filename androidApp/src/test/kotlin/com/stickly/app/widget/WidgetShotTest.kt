package com.stickly.app.widget

import android.appwidget.AppWidgetHostView
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.view.View.MeasureSpec
import android.widget.RemoteViews
import com.stickly.app.R
import com.stickly.app.platform.UTC
import com.stickly.core.model.Folder
import com.stickly.core.model.Frequency
import com.stickly.core.model.Recurrence
import com.stickly.core.model.Reminder
import com.stickly.core.model.ReminderColor
import com.stickly.core.widget.WidgetContent
import com.stickly.core.widget.widgetContent
import java.io.File
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.toInstant
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val NOW = LocalDateTime(2026, 12, 26, 14, 35)

/** Снимки настоящих RemoteViews. Смотреть глазами: build/shots/widget_*.png и docs/screenshots/widget.png. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-w412dp-h915dp-420dpi")
class WidgetShotTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val density = context.resources.displayMetrics.density
    private fun px(dp: Int) = (dp * density).toInt()
    private val home = Folder(1, "Дом", ReminderColor.MINT)

    private fun item(
        id: Long, title: String, day: Int, hour: Int, minute: Int = 0, color: ReminderColor, daily: Boolean = false,
        allDay: Boolean = false, folder: Long? = null,
    ): Reminder {
        val at = LocalDateTime(2026, 12, day, hour, minute)
        return Reminder(
            id = id, title = title, color = color, startDate = at.date, time = at.time, next = at, allDay = allDay,
            recurrence = if (daily) Recurrence.Rule(Frequency.DAILY) else null, folderId = folder, createdAt = at.toInstant(UTC),
        )
    }

    private val usual = listOf(
        item(1, "Выпить витамины", 23, 9, color = ReminderColor.CORAL, daily = true, folder = 1),
        item(2, "Купить корм Барсику", 26, 14, 30, ReminderColor.AMBER, folder = 1),
        item(3, "Созвон с дизайнером", 26, 18, color = ReminderColor.INDIGO),
        item(4, "Оплатить интернет", 26, 19, color = ReminderColor.MINT, folder = 1),
        item(5, "Поздравить маму", 27, 9, color = ReminderColor.VIOLET, allDay = true),
        item(6, "Запись к стоматологу", 29, 11, 30, ReminderColor.SKY),
    )
    private val long = listOf(
        item(1, "Забрать документы из многофункционального центра на Ленинградском проспекте", 24, 9, color = ReminderColor.SKY, daily = true),
        item(2, "Достопримечательности Санкт-Петербурга: забронировать экскурсию", 26, 10, color = ReminderColor.LIME),
        item(3, "Перезвонить в управляющую компанию по поводу перерасчёта за отопление", 27, 10, color = ReminderColor.GRAPHITE),
    )

    private fun content(reminders: List<Reminder>, folder: Long? = null) =
        widgetContent(reminders, listOf(home), folder, NOW.toInstant(UTC), UTC)

    private fun themed(dark: Boolean): Context = context.createConfigurationContext(
        Configuration(context.resources.configuration).apply {
            uiMode = uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or
                if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        },
    )

    private fun draw(views: RemoteViews, width: Int, height: Int, dark: Boolean): Bitmap {
        val themed = themed(dark)
        // Список RemoteViews наполняет только внутри настоящего AppWidgetHostView.
        val host = AppWidgetHostView(themed)
        host.addView(views.apply(themed, host))
        repeat(2) {
            host.measure(
                MeasureSpec.makeMeasureSpec(px(width), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(px(height), MeasureSpec.EXACTLY),
            )
            host.layout(0, 0, px(width), px(height))
            shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        checkTouch(host)
        return Bitmap.createBitmap(px(width), px(height), Bitmap.Config.ARGB_8888).also { host.draw(Canvas(it)) }
    }

    private fun checkTouch(host: View) {
        for (id in listOf(R.id.widget_done, R.id.widget_add)) {
            val view = host.findViewById<View>(id) ?: continue
            check(view.width >= px(48) && view.height >= px(48)) { "мало места для пальца: ${view.width / density}×${view.height / density}" }
        }
    }

    private fun widget(c: WidgetContent, w: Int, h: Int, dark: Boolean, offers: List<UndoOffer> = emptyList()) = draw(
        WidgetRenderer(context, NOW.toInstant(UTC), UTC, offers).render(1, c, WidgetForm.of(w.toFloat(), h.toFloat())), w, h, dark,
    )

    /** Раскладывает снимки на «обоях». */
    private fun sheet(file: String, dark: Boolean, width: Int, rows: List<List<Bitmap>>) {
        val gap = px(14)
        val height = rows.sumOf { r -> r.maxOf { it.height } + gap } + gap
        val out = Bitmap.createBitmap(px(width), height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(if (dark) Color.rgb(46, 58, 84) else Color.rgb(150, 176, 205))
        var y = gap
        for (row in rows) {
            var x = gap
            for (b in row) { canvas.drawBitmap(b, x.toFloat(), y.toFloat(), Paint()); x += b.width + gap }
            y += row.maxOf { it.height } + gap
        }
        File(file).apply { parentFile!!.mkdirs() }.outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun shots() {
        for (dark in listOf(false, true)) {
            val s = if (dark) "dark" else "light"
            for ((name, list) in listOf("usual" to usual, "long" to long, "empty" to emptyList())) {
                val c = content(list)
                sheet(
                    "build/shots/widget_${name}_$s.png", dark, 380,
                    listOf(
                        listOf(widget(c, 160, 70, dark), widget(content(list.drop(2)), 160, 70, dark)),
                        listOf(widget(c, 350, 70, dark)),
                        listOf(widget(c, 160, 190, dark), widget(content(list, 1), 160, 190, dark)),
                        listOf(widget(c, 350, 190, dark)),
                        listOf(widget(content(list, 1), 350, 400, dark)),
                    ),
                )
            }
        }
        val offer = listOf(UndoOffer(content(usual).pinned.first(), NOW.toInstant(UTC)))
        val rest = content(usual.filter { it.id != offer.single().item.reminder.id })
        for (dark in listOf(false, true)) sheet(
            "build/shots/widget_undo_${if (dark) "dark" else "light"}.png", dark, 380,
            listOf(
                listOf(widget(rest, 160, 70, dark, offer), widget(rest, 160, 190, dark, offer)),
                listOf(widget(rest, 350, 70, dark, offer)),
                listOf(widget(rest, 350, 190, dark, offer)),
            ),
        )
        sheet("build/shots/widget_pin_preview.png", false, 380, listOf(listOf(draw(
            WidgetRenderer(context, NOW.toInstant(UTC), UTC).preview(content(usual, 1))!!, 350, 196, false,
        )), listOf(draw(RemoteViews(context.packageName, R.layout.widget_preview), 350, 196, true))))
        val light = listOf(widget(content(usual), 350, 330, false), widget(content(usual), 350, 330, true))
        sheet("../docs/screenshots/widget.png", false, 742, listOf(light))
        val preview = draw(RemoteViews(context.packageName, R.layout.widget_preview), 350, 196, false)
        Bitmap.createScaledBitmap(preview, preview.width / 2, preview.height / 2, true).let { b ->
            File("build/shots/widget_preview_image.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun config() {
        com.stickly.app.initComposeResources()
        com.github.takahirom.roborazzi.captureRoboImage("build/shots/widget_config.png") {
            com.stickly.ui.theme.SticklyTheme {
                WidgetConfigScreen(listOf(home, Folder(2, "Подготовка к переезду и ремонту квартиры", ReminderColor.VIOLET)), 1) {}
            }
        }
    }
}
