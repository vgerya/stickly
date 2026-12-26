package com.stickly.app.receiver

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.stickly.app.AppGraph
import com.stickly.app.SticklyApplication
import com.stickly.app.platform.AndroidReminderPlatform
import com.stickly.app.platform.Intents
import com.stickly.app.platform.WakeScheduler
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Асинхронная обработка в области приложения. По таймауту отпускаем только broadcast (иначе ANR),
 * саму работу не отменяем: оборванная на середине синхронизация хуже поздней.
 */
abstract class GraphReceiver : BroadcastReceiver() {
    protected abstract suspend fun AppGraph.handle(intent: Intent)

    /** Мгновенная часть на главном потоке, до базы. Обязана быть лёгкой. */
    protected open fun first(context: Context, intent: Intent) = Unit

    final override fun onReceive(context: Context, intent: Intent) =
        handleInGraph(context, intent.action, { first(context, intent) }) { handle(intent) }
}

private const val TIMEOUT_MS = 8_000L
private const val MIN_TIMEOUT_MS = 500L

internal fun BroadcastReceiver.handleInGraph(
    context: Context, action: String?, first: () -> Unit = {}, handle: suspend AppGraph.() -> Unit,
) {
    val app = context.applicationContext as SticklyApplication
    // До любой работы: если процесс убьют или база не откроется, цепочка сверок не прервётся.
    app.retrySoon()
    val pending: BroadcastReceiver.PendingResult? = goAsync()
    runCatching(first).onFailure { Log.e("Stickly", "Не удалось быстро вернуть уведомление", it) }
    val work = app.scope.launch {
        try {
            app.graph.handle()
        } catch (e: Exception) {
            Log.e("Stickly", "Не удалось обработать $action", e)
            app.watch()
        }
    }
    app.scope.launch {
        try {
            withTimeoutOrNull(timeLeft()) { work.join() }
        } finally {
            pending?.finish()
        }
    }
}

/** Система отсчитывает свои 10 секунд от отправки: холодный старт процесса уже съел часть. */
private fun timeLeft(): Long {
    val age = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()
    return if (age < TIMEOUT_MS) maxOf(TIMEOUT_MS - age, MIN_TIMEOUT_MS) else TIMEOUT_MS
}

/** Точный и страховочный будильники. */
class AlarmReceiver : GraphReceiver() {
    override suspend fun AppGraph.handle(intent: Intent) = service.resync()
}

/** Кнопки уведомления и смахивание. */
class ActionReceiver : GraphReceiver() {
    override fun first(context: Context, intent: Intent) {
        if (intent.action == Intents.DISMISSED) AndroidReminderPlatform.repostDismissed(context, intent)
    }

    override suspend fun AppGraph.handle(intent: Intent) =
        actions.handle(intent.action, Intents.reminderId(intent), Intents.token(intent))
}

/** Перезагрузка, обновление приложения, смена времени и пояса, изменение разрешений. */
class SystemEventReceiver : GraphReceiver() {
    override suspend fun AppGraph.handle(intent: Intent) = service.resync()
}

/**
 * Облачная копия и перенос на новый телефон: файлы копирует сама система, а мы после восстановления назначаем сверку,
 * чтобы висевшее появилось без открытия приложения. Здесь ещё нет SticklyApplication, поэтому только будильник.
 */
class RestoreAgent : BackupAgent() {
    override fun onBackup(old: ParcelFileDescriptor?, data: BackupDataOutput?, new: ParcelFileDescriptor?) = Unit
    override fun onRestore(data: BackupDataInput?, version: Int, new: ParcelFileDescriptor?) = Unit
    override fun onRestoreFinished() {
        runCatching { WakeScheduler(this).watch(Clock.System.now(), after = 10.seconds) }
            .onFailure { Log.e("Stickly", "Не удалось назначить сверку после восстановления", it) }
    }
}
