package com.stickly.app.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import com.stickly.app.platform.Intents
import com.stickly.app.receiver.handleInGraph

/** Рисует виджеты обычная сверка: она же назначит и пробуждение в полночь. */
class ReminderWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        if (!launcherPicksForm(Build.VERSION.SDK_INT)) refresh(context)
    }

    override fun onDeleted(context: Context, ids: IntArray) = WidgetChoices(context).remove(ids)

    /** Следом система пришлёт onUpdate с новыми id. */
    override fun onRestored(context: Context, oldIds: IntArray, newIds: IntArray) =
        WidgetChoices(context).remap(oldIds, newIds)

    private fun refresh(context: Context) = handleInGraph(context, "обновление виджета") { service.resync() }
}

/** Виджет, добавленный из приложения, встал на главный экран: запомнить его группу и перерисовать. */
class WidgetPinnedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val folderId = Intents.folderId(intent) ?: return
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (!HomeWidgets.isOurs(context, id)) return
        WidgetChoices(context)[id] = folderId
        handleInGraph(context, intent.action) { service.resync() }
    }
}

/**
 * Принимает нажатия на строки списка. У списка в виджете один PendingIntent на все строки, а действий несколько:
 * открыть напоминание, выполнить и отменить. Открывать экран из broadcast Android 12+ не гарантирует, поэтому шаблон ведёт
 * в активность: выполнение и отмену она передаёт в ActionReceiver, остальное — в MainActivity. Окна у неё нет
 * (Theme.NoDisplay), она закрывается в onCreate, и главный экран остаётся на месте.
 */
class WidgetClickActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val action = Intents.widgetBroadcast(this, intent)
            if (action != null) sendBroadcast(action)
            else startActivity(Intents.activityIntent(this, Intents.deepLink(intent)))
        } catch (e: RuntimeException) {
            Log.e("Stickly", "Не удалось обработать нажатие в виджете", e)
        }
        finish()
    }
}
