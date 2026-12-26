package com.stickly.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.stickly.app.AppGraph
import com.stickly.app.SticklyApplication
import com.stickly.app.platform.Intents
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Асинхронная обработка в области приложения. По таймауту отпускаем только broadcast (иначе ANR),
 * саму работу не отменяем: оборванная на середине синхронизация хуже поздней.
 */
abstract class GraphReceiver : BroadcastReceiver() {
    protected abstract suspend fun AppGraph.handle(intent: Intent)

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as SticklyApplication
        // До любой работы: если процесс убьют или база не откроется, цепочка сверок не прервётся.
        app.retrySoon()
        val pending = goAsync()
        val work = app.scope.launch {
            try {
                app.graph.handle(intent)
            } catch (e: Exception) {
                Log.e("Stickly", "Не удалось обработать ${intent.action}", e)
                app.watch()
            }
        }
        app.scope.launch {
            try {
                withTimeoutOrNull(TIMEOUT_MS) { work.join() }
            } finally {
                pending?.finish()
            }
        }
    }

    private companion object { const val TIMEOUT_MS = 8_000L }
}

/** Точный и страховочный будильники. */
class AlarmReceiver : GraphReceiver() {
    override suspend fun AppGraph.handle(intent: Intent) = commands.resync()
}

/** Кнопки уведомления и смахивание. */
class ActionReceiver : GraphReceiver() {
    override suspend fun AppGraph.handle(intent: Intent) =
        actions.handle(intent.action, Intents.reminderId(intent), Intents.token(intent))
}

/** Перезагрузка, обновление приложения, смена времени и пояса, изменение разрешений. */
class SystemEventReceiver : GraphReceiver() {
    override suspend fun AppGraph.handle(intent: Intent) = commands.resync()
}
