package com.stickly.app

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.util.Log
import com.stickly.app.calendar.AndroidCalendarServices
import com.stickly.app.photo.AndroidPhotoServices
import com.stickly.app.place.LocationPermission
import com.stickly.app.place.PlaceWatch
import com.stickly.app.platform.ActivityGate
import com.stickly.app.voice.AndroidVoiceServices
import com.stickly.app.platform.AndroidReminderPlatform
import com.stickly.app.platform.NotificationActions
import com.stickly.app.platform.WakeScheduler
import com.stickly.app.platform.textLocale
import com.stickly.app.sound.AndroidSoundServices
import com.stickly.app.widget.HomeWidgets
import com.stickly.app.widget.UndoOffers
import com.stickly.app.widget.WidgetRenderer
import com.stickly.core.data.ReminderRepository
import com.stickly.core.data.createReminderRepository
import com.stickly.core.engine.ReminderService
import com.stickly.core.widget.widgetContent
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Зависимости приложения. */
class AppGraph(
    val service: ReminderService,
    platform: AndroidReminderPlatform,
    offers: UndoOffers = UndoOffers(),
) {
    val actions = NotificationActions(service, offers, platform::markDismissed)
}

/**
 * Процесс может стартовать ещё до первой разблокировки (Direct Boot), поэтому в onCreate ничего
 * не открываем: граф создаётся при первом обращении.
 */
open class SticklyApplication : Application() {
    open val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val graph: AppGraph by lazy { createGraph() }

    /** Ответ на запрос геолокации переживает пересоздание экрана. */
    val locationPermission by lazy { LocationPermission(this) }

    /** Общий звук и выбор мелодии. Смена звука переводит висящее на новый канал, молча. */
    val sounds by lazy { AndroidSoundServices(this) { resync() } }

    /** Системные экраны и разрешения, ответ которых переживает пересоздание нашего экрана. */
    val gate by lazy { ActivityGate(this) }
    val photos by lazy { AndroidPhotoServices(this, gate) }
    val voice by lazy { AndroidVoiceServices(this, gate) }
    val calendar by lazy { AndroidCalendarServices(this, gate, scope, { graph.service }) }
    val placeWatch by lazy { PlaceWatch(this) }

    private var language: String? = null

    override fun onCreate() {
        super.onCreate()
        language = textLocale.language
    }

    /** Язык сменили у телефона или только у Stickly: висящее и виджеты должны заговорить на новом. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val now = textLocale.language
        if (now == language) return
        language = now
        resync()
    }

    protected open fun createGraph(): AppGraph {
        val repository = createRepository(this)
        val offers = UndoOffers()
        val platform = AndroidReminderPlatform(this, widgets = HomeWidgets(this, offers, repository::getFolders), places = placeWatch)
        return AppGraph(ReminderService(repository, platform), platform, offers)
    }

    /** Точка подключения хранилища. */
    protected open fun createRepository(context: Context): ReminderRepository = createReminderRepository(context)

    /** Привести шторку в порядок, не роняя приложение. */
    fun resync() {
        scope.launch {
            try {
                graph.service.resync()
            } catch (e: Exception) {
                Log.e(TAG, "Не удалось синхронизировать шторку", e)
                watch()
            }
        }
    }

    /** Приложение открыли: забрать изменения календаря и убрать ничьи фотографии. */
    fun refresh() {
        scope.launch {
            try {
                calendar.sync()
                photos.store.clean(graph.service.reminders.first().flatMapTo(HashSet()) { it.photos })
            } catch (e: Exception) {
                Log.e(TAG, "Не удалось обновить данные", e)
            }
        }
    }

    /** Предложить виджет с содержимым группы на картинке. Без картинки обойдёмся, без виджета — нет. */
    fun addWidget(folderId: Long?) {
        scope.launch {
            val preview = try {
                val service = graph.service
                val now = service.now()
                val content = widgetContent(
                    service.reminders.first(), service.folders.first(), folderId, now, service.timeZone(),
                )
                WidgetRenderer(this@SticklyApplication, now, service.timeZone()).preview(content)
            } catch (e: Exception) {
                Log.w(TAG, "Не удалось нарисовать образец виджета", e)
                null
            }
            HomeWidgets.pin(this@SticklyApplication, folderId, preview)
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
