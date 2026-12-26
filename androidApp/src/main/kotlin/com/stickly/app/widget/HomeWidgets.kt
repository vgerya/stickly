package com.stickly.app.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.RemoteViews
import androidx.core.content.edit
import com.stickly.app.platform.Intents
import com.stickly.app.platform.Widgets
import com.stickly.core.model.Folder
import com.stickly.core.model.Reminder
import com.stickly.core.widget.widgetContent
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/**
 * Можно ли отдать лаунчеру сразу все варианты размера. На самом Android 12 (API 31) карта размеров уже есть,
 * но RemoteViewsCompat ещё хранит строки списка у себя под ключом «виджет + список»: варианты затёрли бы строки друг друга.
 */
internal fun launcherPicksForm(sdkInt: Int): Boolean = sdkInt > Build.VERSION_CODES.S

/** Все размещённые виджеты приложения. Группы читаются из базы, только когда виджеты есть. */
class HomeWidgets(
    private val context: Context,
    private val offers: UndoOffers,
    private val folders: suspend () -> List<Folder>,
) : Widgets {
    private val choices = WidgetChoices(context)

    override fun exist(): Boolean = ids(context).isNotEmpty()

    /** Полночь или раньше — когда пора убрать «Отменить». Это будильник, а не таймер: процесса к тому времени может не быть. */
    override fun staleAt(now: Instant, zone: TimeZone): Instant {
        val midnight = now.toLocalDateTime(zone).date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone)
        return minOf(midnight, offers.nextExpiry(now) ?: midnight)
    }

    override suspend fun update(reminders: List<Reminder>, now: Instant, zone: TimeZone) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val folders = folders()
        val renderer = WidgetRenderer(context, now, zone, offers.current(reminders, now))
        for (id in ids(context)) {
            try {
                val content = widgetContent(reminders, folders, choices[id], now, zone)
                val sdk = Build.VERSION.SDK_INT
                val views = if (sdk >= Build.VERSION_CODES.S && launcherPicksForm(sdk)) renderer.responsive(id, content)
                else renderer.render(id, content, formOf(manager, id))
                manager.updateAppWidget(id, views)
            } catch (e: RuntimeException) { // один сломанный виджет не мешает остальным
                Log.e("Stickly", "Не удалось обновить виджет $id", e)
            }
        }
    }

    /** До Android 12L вариант выбираем сами: в портрете размер — это минимальная ширина и максимальная высота. */
    private fun formOf(manager: AppWidgetManager, id: Int): WidgetForm {
        val options = manager.getAppWidgetOptions(id)
        val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        return if (width == 0 || height == 0) WidgetForm.LIST else WidgetForm.of(width.toFloat(), height.toFloat())
    }

    companion object {
        private fun provider(context: Context) = ComponentName(context, ReminderWidgetProvider::class.java)

        /** Пусто и до первой разблокировки: система тогда бросает IllegalStateException. */
        fun ids(context: Context): IntArray = try {
            AppWidgetManager.getInstance(context)?.getAppWidgetIds(provider(context)) ?: IntArray(0)
        } catch (_: IllegalStateException) {
            IntArray(0)
        }

        fun isOurs(context: Context, id: Int): Boolean =
            AppWidgetManager.getInstance(context)?.getAppWidgetInfo(id)?.provider == provider(context)

        fun canPin(context: Context): Boolean =
            AppWidgetManager.getInstance(context)?.isRequestPinAppWidgetSupported == true

        /** Попросить лаунчер поставить виджет сразу с группой: настройку долгим нажатием умеют не все лаунчеры. */
        fun pin(context: Context, folderId: Long?, preview: RemoteViews?) {
            val extras = preview?.let { Bundle().apply { putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, it) } }
            val placed = folderId?.let { Intents.widgetPinned(context, it) }
            try {
                AppWidgetManager.getInstance(context)?.requestPinAppWidget(provider(context), extras, placed)
            } catch (e: IllegalStateException) { // разрешено только с видимого экрана
                Log.w("Stickly", "Не удалось предложить виджет", e)
            }
        }
    }
}

/** Какую группу показывает каждый виджет. Нет записи — все напоминания. */
class WidgetChoices(context: Context) {
    private val prefs by lazy {
        context.createDeviceProtectedStorageContext().getSharedPreferences("stickly_widgets", Context.MODE_PRIVATE)
    }

    operator fun get(widgetId: Int): Long? =
        prefs.getLong(widgetId.toString(), NONE).takeIf { it != NONE }

    operator fun set(widgetId: Int, folderId: Long?) = prefs.edit(commit = true) {
        if (folderId == null) remove(widgetId.toString()) else putLong(widgetId.toString(), folderId)
    }

    fun remove(widgetIds: IntArray) = prefs.edit(commit = true) { widgetIds.forEach { remove(it.toString()) } }

    /** После переноса на новый телефон id другие. Наборы могут пересекаться, поэтому сначала читаем всё. */
    fun remap(old: IntArray, new: IntArray) {
        val moved = old.zip(new).map { (from, to) -> to to get(from) }
        remove(old)
        moved.forEach { (id, folderId) -> set(id, folderId) }
    }

    private companion object { const val NONE = -1L }
}
