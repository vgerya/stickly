package com.stickly.app.platform

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.util.Log
import com.stickly.app.place.PlaceWatch
import com.stickly.core.engine.ReminderEngine
import com.stickly.core.engine.ReminderPlatform
import com.stickly.core.model.Folder
import com.stickly.core.model.Reminder
import com.stickly.core.model.ReminderSound
import com.stickly.core.shade.PinnedItem
import com.stickly.core.shade.RingState
import com.stickly.core.shade.ShadePlan
import com.stickly.core.shade.ShadePlanner
import com.stickly.core.shade.ShadeSnapshot
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone

/** Виджеты на главном экране. Второстепенны: их сбой не должен мешать шторке. */
interface Widgets {
    /** Дёшево: спрашивается до шторки, при каждой сверке. */
    fun exist(): Boolean
    /** Когда содержимое устареет само по себе — в полночь. */
    fun staleAt(now: Instant, zone: TimeZone): Instant
    suspend fun update(reminders: List<Reminder>, now: Instant, zone: TimeZone)
}

/** Приводит шторку и будильники к состоянию базы. Вызывается под мьютексом ReminderService. */
class AndroidReminderPlatform(
    context: Context,
    private val clock: Clock = Clock.System,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val widgets: Widgets? = null,
    private val places: PlaceWatch? = null,
) : ReminderPlatform {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val notifications = ReminderNotifications(context)
    private val rings = RingStore(context)
    private val wakes = WakeScheduler(context)
    private var groupSounds: Map<Long, ReminderSound> = emptyMap()
    private val repost = ConcurrentHashMap.newKeySet<String>()

    /** Уведомление смахнули: следующий sync вернёт его, даже если система ещё числит его активным. */
    fun markDismissed(reminderId: Long?) {
        repost += reminderId?.let(::tagOf) ?: OVERFLOW_TAG
    }

    override suspend fun hanging(): List<Reminder> = withContext(dispatcher) {
        manager.activeNotifications.mapNotNull { notifications.unpack(it.notification)?.reminder }
    }

    override fun groups(folders: List<Folder>) {
        groupSounds = folders.mapNotNull { f -> f.sound?.let { f.id to it } }.toMap()
    }

    override fun syncFailed(cause: Exception) {
        Log.e(TAG, "Не удалось обновить шторку, повторим позже", cause)
        runCatching { wakes.watch(clock.now()) }.onFailure { Log.e(TAG, "Не удалось назначить повтор", it) }
    }

    /** Ничего не бросает: к этому моменту данные сохранены, а сбой шторки чинит повторная сверка. */
    override suspend fun sync(reminders: List<Reminder>) = withContext(dispatcher) {
        val now = clock.now()
        val zone = zone()
        val shown = widgets?.takeIf { quietly("проверить виджеты") { it.exist() } == true }
        try {
            val snapshot = ShadeSnapshot.of(reminders, now, zone) { id, e ->
                Log.e(TAG, "Не удалось рассчитать напоминание $id", e)
            }.let { s -> s.copy(pinned = s.pinned.map { with(it.reminder) {
                it.copy(groupSound = groupSounds[folderId], early = placeTrigger != null && heldThrough != null && it.state.eventAt > now)
            } }) }
            val stale = shown?.let { quietly("узнать срок виджета") { it.staleAt(now, zone) } }
            val canPost = notifications.canPost()
            val oldRings = rings.load()
            val plan = ShadePlanner.plan(reminders, snapshot, oldRings, now, MAX_VISIBLE)
            // Сначала будильник: что бы ни случилось со шторкой, следующее пробуждение уже назначено.
            val alarmFailure = runCatching {
                wakes.schedule(
                    listOfNotNull(snapshot.nextWake, stale, plan.nextNag.takeIf { canPost }).minOrNull(), now,
                    hanging = snapshot.pinned.isNotEmpty() || snapshot.unresolved.isNotEmpty(),
                )
            }.exceptionOrNull()
            if (canPost) updateShade(plan, oldRings, snapshot)
            if (alarmFailure != null) throw alarmFailure
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            syncFailed(e)
        }
        if (places != null) quietly("обновить геозоны") { places.update(reminders.filter { ReminderEngine.awaitsPlace(it, now, zone) }) }
        // Строго после шторки: возврат уведомления не ждёт виджет.
        if (shown != null) quietly("обновить виджет") { shown.update(reminders, now, zone) }
        Unit
    }

    private inline fun <T> quietly(what: String, block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Не удалось $what", e)
        null
    }

    private suspend fun updateShade(
        plan: ShadePlan, oldRings: Map<Long, RingState>, snapshot: ShadeSnapshot,
    ) {
        // Сверяемся с тем, что в шторке на самом деле, а не с тем, что показывали.
        val active = manager.activeNotifications.filter { it.tag != null }
            .associate { it.tag to it.notification.extras.getString(ReminderNotifications.EXTRA_KEY) }

        val wanted = plan.posts.mapTo(HashSet()) { tagOf(it.item.reminder.id) }
        snapshot.unresolved.mapTo(wanted, ::tagOf)
        if (plan.overflow > 0) wanted += OVERFLOW_TAG
        // Сначала снять лишнее, чтобы не упереться в лимит системы.
        active.keys.filter { it !in wanted }.forEach { manager.cancel(it, NOTIFICATION_ID) }

        var updates = 0
        val failed = mutableSetOf<Long>()
        suspend fun throttle(tag: String) {
            // Обновления чаще пяти в секунду система молча выбрасывает (новых уведомлений это не касается).
            if (tag in active && ++updates % UPDATE_BURST == 0) delay(UPDATE_PAUSE_MS)
        }
        // Старые первыми: свежие окажутся наверху.
        for ((item, alert) in plan.posts.asReversed()) {
            val tag = tagOf(item.reminder.id)
            val dismissed = repost.remove(tag)
            if (!alert && !dismissed && active[tag] == notifications.contentKey(item)) continue
            throttle(tag)
            try {
                manager.show(notifications, item, alert)
            } catch (e: RuntimeException) {
                failed += item.reminder.id
                Log.e(TAG, "Не удалось показать напоминание ${item.reminder.id}", e)
            }
        }
        // Сразу: сбой сводки ниже не должен заставить всё звенеть заново. Непоказанные ещё не звенели.
        rings.save(oldRings, plan.rings.filterKeys { it !in failed } + oldRings.filterKeys { it in failed })
        val overflowDismissed = repost.remove(OVERFLOW_TAG)
        if (plan.overflow > 0 && (overflowDismissed || active[OVERFLOW_TAG] != notifications.overflowKey(plan.overflow))) {
            throttle(OVERFLOW_TAG)
            manager.notify(OVERFLOW_TAG, NOTIFICATION_ID, notifications.buildOverflow(plan.overflow))
        }
    }

    companion object {
        /**
         * Вернуть только что смахнутое сразу, по слепку из самого уведомления: без базы, корутин и графа.
         * Если слепок успел устареть, это исправит обычная сверка, которая идёт следом.
         */
        fun repostDismissed(context: Context, intent: Intent) {
            val notifications = ReminderNotifications(context)
            val item = notifications.unpack(Intents.content(intent)) ?: return
            if (!notifications.canPost()) return
            context.getSystemService(NotificationManager::class.java).show(notifications, item, alert = false)
        }

        /** Со своим звуком не вышло (система не пустила к мелодии) — с обычным: висеть важнее, чем звенеть. */
        private fun NotificationManager.show(notifications: ReminderNotifications, item: PinnedItem, alert: Boolean) {
            val tag = tagOf(item.reminder.id)
            try {
                notify(tag, NOTIFICATION_ID, notifications.build(item, alert))
            } catch (e: RuntimeException) {
                Log.w(TAG, "Напоминание ${item.reminder.id} показано с обычным звуком", e)
                notify(tag, NOTIFICATION_ID, notifications.build(item, alert, plain = true))
            }
        }

        private const val TAG = "Stickly"
        /** Различает тег: он строится из Long без потерь, в отличие от Int-идентификатора. */
        const val NOTIFICATION_ID = 1
        /** Android не даёт приложению держать больше 50 уведомлений; запас — на сводку и гонки. */
        const val MAX_VISIBLE = 45
        const val OVERFLOW_TAG = "overflow"
        private const val UPDATE_BURST = 4
        private const val UPDATE_PAUSE_MS = 1_000L

        fun tagOf(reminderId: Long) = "reminder:$reminderId"
    }
}
