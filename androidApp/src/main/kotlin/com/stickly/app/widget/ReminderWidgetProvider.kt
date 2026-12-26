package com.stickly.app.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.Log
import com.stickly.app.platform.Intents
import com.stickly.app.receiver.handleInGraph

/** Рисует виджеты обычная сверка: она же назначит и пробуждение в полночь. */
class ReminderWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        // С Android 12 у лаунчера уже есть варианты под все размеры.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) refresh(context)
    }

    override fun onDeleted(context: Context, ids: IntArray) = WidgetChoices(context).remove(ids)

    /** Следом система пришлёт onUpdate с новыми id. */
    override fun onRestored(context: Context, oldIds: IntArray, newIds: IntArray) =
        WidgetChoices(context).remap(oldIds, newIds)

    private fun refresh(context: Context) = handleInGraph(context, "обновление виджета") { service.resync() }
}

/**
 * Принимает нажатия на строки списка. У списка в виджете один PendingIntent на все строки, а нам нужны два действия:
 * открыть напоминание и выполнить его. Открывать экран из broadcast Android 12+ не гарантирует, поэтому шаблон ведёт
 * в активность: «Выполнено» она передаёт в ActionReceiver, остальное — в MainActivity. Окна у неё нет
 * (Theme.NoDisplay), она закрывается в onCreate, и главный экран остаётся на месте.
 */
class WidgetClickActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            if (intent.action == Intents.DONE) sendBroadcast(Intents.doneBroadcast(this, intent))
            else startActivity(Intents.activityIntent(this, Intents.deepLink(intent)))
        } catch (e: RuntimeException) {
            Log.e("Stickly", "Не удалось обработать нажатие в виджете", e)
        }
        finish()
    }
}
