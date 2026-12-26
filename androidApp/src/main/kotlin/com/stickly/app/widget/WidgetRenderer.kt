package com.stickly.app.widget

import android.content.Context
import android.os.Build
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import androidx.core.widget.RemoteViewsCompat
import com.stickly.app.R
import com.stickly.app.platform.Intents
import com.stickly.core.model.Folder
import com.stickly.core.model.Reminder
import com.stickly.core.shade.FreshestFirst
import com.stickly.core.shade.PinnedItem
import com.stickly.core.widget.UpcomingItem
import com.stickly.core.widget.WidgetContent
import com.stickly.ui.DeepLink
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toJavaLocalDateTime
import kotlinx.datetime.toLocalDateTime

private const val WIDE = 220f
private const val TALL = 130f

/** Как разложить содержимое в отведённом месте. */
enum class WidgetForm(val minWidth: Float, val minHeight: Float) {
    /** Одно напоминание, только название. */
    SINGLE_NARROW(40f, 40f),
    /** Одно напоминание с временем. */
    SINGLE(WIDE, 40f),
    /** Список без второй строки. */
    LIST_NARROW(40f, TALL),
    LIST(WIDE, TALL),
    ;

    companion object {
        fun of(width: Float, height: Float): WidgetForm = when {
            height >= TALL -> if (width >= WIDE) LIST else LIST_NARROW
            else -> if (width >= WIDE) SINGLE else SINGLE_NARROW
        }
    }
}

/** Превращает [WidgetContent] в RemoteViews. Состояния не хранит. */
class WidgetRenderer(
    private val context: Context,
    now: Instant,
    private val zone: TimeZone,
    /** Только что закрытые: вместо них — строка «Выполнено · Отменить». */
    private val offers: List<UndoOffer> = emptyList(),
) {
    private val today: LocalDate = now.toLocalDateTime(zone).date

    /** Android 12L+, см. [launcherPicksForm]: лаунчер сам выберет вариант под текущий размер, перерисовывать при растягивании не нужно. */
    @RequiresApi(Build.VERSION_CODES.S)
    fun responsive(widgetId: Int, content: WidgetContent): RemoteViews = RemoteViews(
        WidgetForm.entries.associate { SizeF(it.minWidth, it.minHeight) to render(widgetId, content, it) },
    )

    fun render(widgetId: Int, content: WidgetContent, form: WidgetForm): RemoteViews = when (form) {
        WidgetForm.SINGLE, WidgetForm.SINGLE_NARROW -> single(content, wide = form == WidgetForm.SINGLE)
        WidgetForm.LIST, WidgetForm.LIST_NARROW -> list(widgetId, content, wide = form == WidgetForm.LIST)
    }

    /**
     * Картинка для диалога «Добавить виджет». Список там не наполняется, поэтому две строки вложены напрямую.
     * null — показать нечего, лаунчер возьмёт обычный образец.
     */
    fun preview(content: WidgetContent): RemoteViews? {
        val rows = (content.pinned.map { pinnedRow(it, wide = true) } + content.upcoming.map { upcomingRow(it, wide = true) })
            .take(PREVIEW_ROWS).ifEmpty { return null }
        return RemoteViews(context.packageName, R.layout.widget_preview).apply {
            setTextViewText(R.id.widget_heading, headingOf(content))
            removeAllViews(R.id.widget_preview_rows)
            rows.forEach { addView(R.id.widget_preview_rows, it) }
        }
    }

    private fun headingOf(content: WidgetContent): String = when {
        content.folder != null -> content.folder!!.name
        content.pinnedTotal > 0 -> context.getString(R.string.widget_pinned_count, content.pinnedTotal)
        else -> context.getString(R.string.widget_nothing_pinned)
    }

    private fun list(widgetId: Int, content: WidgetContent, wide: Boolean): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_list)
        val folder = content.folder
        views.setTextViewText(R.id.widget_heading, headingOf(content))
        if (!wide) { // места на булавку и счётчик нет, зато название помещается в две строки
            views.setViewVisibility(R.id.widget_pin, View.GONE)
            views.setViewPadding(R.id.widget_heading, 0, 0, 0, 0)
            views.setTextViewTextSize(R.id.widget_heading, TypedValue.COMPLEX_UNIT_SP, 15f)
        }
        val showCount = wide && folder != null && content.pinnedTotal > 0
        views.setViewVisibility(R.id.widget_count, if (showCount) View.VISIBLE else View.GONE)
        if (showCount) {
            views.setTextViewText(R.id.widget_count, content.pinnedTotal.toString())
            views.setContentDescription(
                R.id.widget_count, context.getString(R.string.widget_pinned_count, content.pinnedTotal),
            )
        }
        views.setOnClickPendingIntent(R.id.widget_header, Intents.activity(context, null))
        views.setOnClickPendingIntent(R.id.widget_add, Intents.activity(context, DeepLink.New(folder?.id)))

        val empty = content.pinned.isEmpty() && content.upcoming.isEmpty() && offersFor(folder).isEmpty()
        views.setViewVisibility(R.id.widget_list, if (empty) View.GONE else View.VISIBLE)
        views.setViewVisibility(R.id.widget_empty, if (empty) View.VISIBLE else View.GONE)
        views.setPendingIntentTemplate(R.id.widget_list, Intents.widgetRow(context))
        RemoteViewsCompat.setRemoteAdapter(context, views, widgetId, R.id.widget_list, rows(content, wide))
        return views
    }

    private fun rows(content: WidgetContent, wide: Boolean): RemoteViewsCompat.RemoteCollectionItems {
        val items = RemoteViewsCompat.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(ROW_TYPES)
        val pinned = content.pinned.take(MAX_ROWS)
        val upcoming = content.upcoming.take(MAX_ROWS - pinned.size)
        // Множитель и знак разводят id висящих, ближайших и служебных строк.
        val offers = offersFor(content.folder)
        // Закрытое остаётся на своём месте: соседние строки не прыгают под палец.
        (pinned.map { it to false } + offers.map { it.item to true })
            .sortedWith { a, b -> FreshestFirst.compare(a.first, b.first) }
            .forEach { (item, done) ->
                if (done) items.addItem(-item.reminder.id * 2 - 5, doneRow(item.reminder, wide))
                else items.addItem(item.reminder.id * 2, pinnedRow(item, wide))
            }
        if (upcoming.isNotEmpty()) {
            if (pinned.isNotEmpty() || offers.isNotEmpty()) items.addItem(ID_SECTION, section())
            upcoming.forEach { items.addItem(it.reminder.id * 2 + 1, upcomingRow(it, wide)) }
        }
        val hidden = content.pinned.size + content.upcoming.size - pinned.size - upcoming.size
        if (hidden > 0) items.addItem(ID_MORE, more(hidden))
        return items.build()
    }

    private fun pinnedRow(item: PinnedItem, wide: Boolean): RemoteViews {
        val reminder = item.reminder
        val note = noteOf(reminder.color)
        return RemoteViews(
            context.packageName, if (wide) R.layout.widget_row_pinned else R.layout.widget_row_pinned_narrow,
        ).apply {
            setInt(R.id.widget_row, "setBackgroundResource", note.row)
            setTextViewText(R.id.widget_title, titleOf(reminder))
            ink(R.id.widget_title, note.ink)
            setImageViewResource(R.id.widget_done_icon, note.check)
            setContentDescription(R.id.widget_done, doneDescription(reminder))
            if (wide) {
                setTextViewText(R.id.widget_time, timeOf(item.state.occurrence, reminder.allDay))
                ink(R.id.widget_time, note.ink)
                val missed = item.state.missed
                setViewVisibility(R.id.widget_missed, if (missed > 0) View.VISIBLE else View.GONE)
                if (missed > 0) {
                    setTextViewText(R.id.widget_missed, context.getString(R.string.notification_missed, missed))
                }
            }
            setOnClickFillInIntent(R.id.widget_row, Intents.fillOpen(reminder.id))
            setOnClickFillInIntent(R.id.widget_done, Intents.fillDone(reminder))
        }
    }

    private fun upcomingRow(item: UpcomingItem, wide: Boolean) =
        RemoteViews(
            context.packageName, if (wide) R.layout.widget_row_upcoming else R.layout.widget_row_upcoming_narrow,
        ).apply {
            setImageViewResource(R.id.widget_dot, noteOf(item.reminder.color).dot)
            setTextViewText(R.id.widget_title, titleOf(item.reminder))
            if (wide) setTextViewText(R.id.widget_time, timeOf(item))
            setOnClickFillInIntent(R.id.widget_row, Intents.fillOpen(item.reminder.id))
        }

    private fun offersFor(folder: Folder?): List<UndoOffer> =
        offers.filter { folder == null || it.item.reminder.folderId == folder.id }

    /** В узком виджете кнопке не хватает места рядом с названием, поэтому «Отменить» — вся строка. */
    private fun doneRow(reminder: Reminder, wide: Boolean) = RemoteViews(
        context.packageName, if (wide) R.layout.widget_row_done else R.layout.widget_row_done_narrow,
    ).apply {
        if (wide) {
            setTextViewText(R.id.widget_title, titleOf(reminder))
            setOnClickFillInIntent(R.id.widget_row, Intents.fillOpen(reminder.id))
        }
        setContentDescription(R.id.widget_undo, undoDescription(reminder))
        setOnClickFillInIntent(R.id.widget_undo, Intents.fillUndo(reminder))
    }

    private fun section() = RemoteViews(context.packageName, R.layout.widget_row_section).apply {
        setTextViewText(R.id.widget_section, context.getString(R.string.widget_section_upcoming))
    }

    private fun more(count: Int) = RemoteViews(context.packageName, R.layout.widget_row_more).apply {
        setTextViewText(R.id.widget_row, context.getString(R.string.widget_more, count))
        setOnClickFillInIntent(R.id.widget_row, Intents.fillMain())
    }

    /** Одно напоминание во весь виджет: висящее — цветной листок с галочкой, иначе ближайшее и «+». */
    private fun single(content: WidgetContent, wide: Boolean): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_single)
        val done = offersFor(content.folder).maxByOrNull { it.doneAt }?.item?.reminder
        val pinned = content.pinned.firstOrNull()
        val upcoming = content.upcoming.firstOrNull()
        val background = android.R.id.background
        if (!wide) views.setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_SP, 14f)
        if (done != null) {
            views.setInt(background, "setBackgroundResource", R.drawable.widget_single_island)
            views.setTextViewText(R.id.widget_title, if (wide) titleOf(done) else context.getString(R.string.action_done))
            views.ink(R.id.widget_title, R.color.widget_text)
            views.ink(R.id.widget_time, R.color.widget_text_muted)
            views.setTextViewText(R.id.widget_time, context.getString(R.string.action_done))
            views.setImageViewResource(R.id.widget_done_icon, R.drawable.widget_undo)
            views.setContentDescription(R.id.widget_done, undoDescription(done))
            views.setOnClickPendingIntent(R.id.widget_done, Intents.broadcast(context, Intents.WIDGET_UNDO, done))
            views.setOnClickPendingIntent(R.id.widget_row, Intents.activity(context, DeepLink.Open(done.id)))
        } else if (pinned != null) {
            val reminder = pinned.reminder
            val note = noteOf(reminder.color)
            views.setInt(background, "setBackgroundResource", note.single)
            views.setTextViewText(R.id.widget_title, titleOf(reminder))
            views.ink(R.id.widget_title, note.ink)
            views.ink(R.id.widget_time, note.ink)
            val time = timeOf(pinned.state.occurrence, reminder.allDay)
            views.setTextViewText(
                R.id.widget_time,
                if (content.pinnedTotal > 1) context.getString(R.string.widget_and_more, time, content.pinnedTotal - 1) else time,
            )
            views.setImageViewResource(R.id.widget_done_icon, note.check)
            views.setContentDescription(R.id.widget_done, doneDescription(reminder))
            views.setOnClickPendingIntent(R.id.widget_done, Intents.broadcast(context, Intents.WIDGET_DONE, reminder))
            views.setOnClickPendingIntent(R.id.widget_row, Intents.activity(context, DeepLink.Open(reminder.id)))
        } else {
            views.setInt(background, "setBackgroundResource", R.drawable.widget_single_island)
            views.setTextViewText(
                R.id.widget_title, upcoming?.let { titleOf(it.reminder) } ?: context.getString(if (wide) R.string.widget_empty_short else R.string.widget_empty_tiny),
            )
            views.ink(R.id.widget_title, R.color.widget_text)
            views.ink(R.id.widget_time, R.color.widget_text_muted)
            views.setTextViewText(R.id.widget_time, upcoming?.let(::timeOf).orEmpty())
            views.setImageViewResource(R.id.widget_done_icon, R.drawable.widget_add)
            views.setContentDescription(R.id.widget_done, context.getString(R.string.shortcut_new_long))
            views.setOnClickPendingIntent(R.id.widget_done, Intents.activity(context, DeepLink.New(content.folder?.id)))
            views.setOnClickPendingIntent(
                R.id.widget_row, Intents.activity(context, upcoming?.let { DeepLink.Open(it.reminder.id) }),
            )
        }
        views.setViewVisibility(
            R.id.widget_time, if (wide && (done != null || pinned != null || upcoming != null)) View.VISIBLE else View.GONE,
        )
        return views
    }

    /**
     * Цвет ссылкой на ресурс: при смене темы лаунчер перекрасит текст сам. До Android 12 так нельзя,
     * а число запомнило бы тему навсегда, поэтому там остаётся общий цвет из разметки: он тоже меняется с темой.
     */
    private fun RemoteViews.ink(viewId: Int, colorRes: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setColor(viewId, "setTextColor", colorRes)
    }

    private fun titleOf(reminder: Reminder): String =
        reminder.title.ifBlank { context.getString(R.string.notification_fallback_title) }.take(MAX_TITLE)

    private fun doneDescription(reminder: Reminder) =
        context.getString(R.string.widget_done_description, titleOf(reminder))

    private fun undoDescription(reminder: Reminder) =
        context.getString(R.string.widget_undo_description, titleOf(reminder))

    private fun timeOf(item: UpcomingItem) = timeOf(
        item.at.toLocalDateTime(zone),
        // Отсрочка — это всегда точное время, даже у напоминания на весь день.
        allDay = item.reminder.allDay && item.reminder.snoozedUntil == null,
    )

    private fun timeOf(at: LocalDateTime, allDay: Boolean): String {
        val java = at.toJavaLocalDateTime()
        val day = when (at.date.toEpochDays() - today.toEpochDays()) {
            0L -> context.getString(R.string.widget_today)
            1L -> context.getString(R.string.widget_tomorrow)
            -1L -> context.getString(R.string.widget_yesterday)
            else -> (if (at.year == today.year) DAY else DAY_YEAR).format(java).replace(".", "")
        }
        return if (allDay) context.getString(R.string.notification_all_day, day)
        else context.getString(R.string.widget_day_time, day, TIME.format(java))
    }

    companion object {
        /** RemoteViews едут через binder (≈1 МБ на всё), причём сразу в двух вариантах размера. */
        const val MAX_ROWS = 25
        private const val PREVIEW_ROWS = 2
        private const val MAX_TITLE = 120
        private const val ROW_TYPES = 5
        private const val ID_SECTION = -2L
        private const val ID_MORE = -3L
        private val RU: Locale = Locale.forLanguageTag("ru")
        private val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM", RU)
        private val DAY_YEAR: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", RU)
        private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", RU)
    }
}
