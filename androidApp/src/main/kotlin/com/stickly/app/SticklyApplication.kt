package com.stickly.app

import android.app.Application
import android.content.Context
import android.util.Log
import com.stickly.app.platform.AndroidReminderPlatform
import com.stickly.app.platform.EngineSnapshotSource
import com.stickly.app.platform.NotificationActions
import com.stickly.app.platform.ReminderCommands
import com.stickly.app.platform.ServiceCommands
import com.stickly.app.platform.WakeScheduler
import com.stickly.core.data.ReminderRepository
import com.stickly.core.data.createReminderRepository
import com.stickly.core.engine.ReminderService
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Зависимости приложения. */
class AppGraph(
    val service: ReminderService,
    platform: AndroidReminderPlatform,
    val commands: ReminderCommands = ServiceCommands(service),
) {
    val actions = NotificationActions(commands, platform::markDismissed)
}

/**
 * Процесс может стартовать ещё до первой разблокировки (Direct Boot), поэтому в onCreate ничего
 * не открываем: граф создаётся при первом обращении.
 */
open class SticklyApplication : Application() {
    open val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val graph: AppGraph by lazy { createGraph() }

    protected open fun createGraph(): AppGraph {
        val platform = AndroidReminderPlatform(
            this, EngineSnapshotSource { id, e -> Log.e(TAG, "Не удалось рассчитать напоминание $id", e) },
        )
        return AppGraph(ReminderService(createRepository(this), platform), platform)
    }

    /** Точка подключения хранилища. */
    protected open fun createRepository(context: Context): ReminderRepository = createReminderRepository(context)

    /** Привести шторку в порядок, не роняя приложение. */
    fun resync() {
        scope.launch {
            try {
                graph.commands.resync()
            } catch (e: Exception) {
                Log.e(TAG, "Не удалось синхронизировать шторку", e)
                watch()
            }
        }
    }

    /** Назначить страховочную сверку. Не зависит от графа: сработает, даже если не открылась база. */
    fun watch() = arm { watch(it) }

    /** То же, но почти сразу: на случай, если процесс убьют посреди обработки. */
    fun retrySoon() = arm { retrySoon(it) }

    private fun arm(block: WakeScheduler.(Instant) -> Unit) {
        runCatching { WakeScheduler(this).block(Clock.System.now()) }
            .onFailure { Log.e(TAG, "Не удалось назначить повтор", it) }
    }

    private companion object { const val TAG = "Stickly" }
}
