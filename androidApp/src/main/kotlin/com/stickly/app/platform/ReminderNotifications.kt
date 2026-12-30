package com.stickly.app.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Bundle
import androidx.core.app.NotificationCompat
import com.stickly.app.R
import com.stickly.app.photo.PhotoStore
import com.stickly.core.data.RecurrenceCodec
import com.stickly.core.engine.PinnedState
import com.stickly.core.model.Place
import com.stickly.core.model.PlaceTrigger
import com.stickly.core.model.Reminder
import com.stickly.core.model.ReminderColor
import com.stickly.core.model.ReminderSound
import com.stickly.core.shade.PinnedItem
import com.stickly.ui.DeepLink
import java.time.format.DateTimeFormatter
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toJavaLocalDateTime

/** Внешний вид уведомлений и канал. */
class ReminderNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val sounds = SoundStore(context)
    private val photos = PhotoStore(context)

    /** Можно ли вообще что-то показать (разрешение и канал не выключены). */
    fun canPost(): Boolean {
        ensureChannel()
        return appEnabled() &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun appEnabled(): Boolean = manager.areNotificationsEnabled()

    private fun ensureChannel() {
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL, context.getString(R.string.channel_reminders), NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.channel_reminders_description)
                enableVibration(true)
                enableLights(true)
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            },
        )
    }

    /** Android привязывает звук к каналу навсегда, поэтому у каждого звука свой канал; обычный звук — у основного. */
    private fun channelId(sound: ReminderSound): String = when (sound) {
        ReminderSound.Phone -> CHANNEL
        ReminderSound.Silent -> "$CHANNEL.silent"
        is ReminderSound.BuiltIn -> "$CHANNEL.${sound.sound.name.lowercase()}"
        is ReminderSound.Custom -> "$CHANNEL.file.${sound.file}"
    }

    /** Свой звук главнее звука группы, а тот — общего. */
    private fun soundOf(item: PinnedItem): ReminderSound = item.reminder.sound ?: item.groupSound ?: sounds.default

    /** Канал со звуком напоминания. Мелодия пропала или канал выключили в настройках телефона — основной: висеть важнее. */
    private fun ensureChannel(sound: ReminderSound): String {
        if (sound == ReminderSound.Phone) return CHANNEL
        val uri = sounds.uri(sound)
        if (uri == null && sound != ReminderSound.Silent) return CHANNEL
        val id = channelId(sound)
        val name = when (sound) {
            is ReminderSound.BuiltIn -> context.getString(SoundStore.title(sound.sound))
            is ReminderSound.Custom -> sound.title.ifBlank { context.getString(R.string.sound_custom) }
            else -> context.getString(R.string.sound_silent)
        }
        val main = manager.getNotificationChannel(CHANNEL)
        manager.createNotificationChannel(
            NotificationChannel(id, context.getString(R.string.channel_sound, name), NotificationManager.IMPORTANCE_HIGH).apply {
                description = context.getString(R.string.channel_reminders_description)
                enableVibration(main?.shouldVibrate() ?: true)
                enableLights(true)
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                setSound(
                    uri,
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                )
            },
        )
        if (sound is ReminderSound.Custom) runCatching {
            context.grantUriPermission("com.android.systemui", uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return if (manager.getNotificationChannel(id)?.importance == NotificationManager.IMPORTANCE_NONE) CHANNEL else id
    }

    /** Меняется, только когда меняется видимое содержимое или то, на что действуют кнопки. */
    fun contentKey(item: PinnedItem): String = with(item.reminder) {
        "$title|$notes|$color|$allDay|${item.state.occurrence}|${item.state.eventAt}|${item.state.missed}|${Intents.tokenOf(this)}|$folderId" +
            (place?.let { "|${it.name}" } ?: "") + (photos.firstOrNull()?.let { "|$it" } ?: "") + (if (item.early) "|early" else "") + languageKey() + soundOf(item).let { if (it == ReminderSound.Phone) "" else "|${channelId(it)}" }
    }

    /** Сменили язык — перерисовываем. Без места, по-русски и с обычным звуком ключ прежний: после обновления висящее не перевыпускается зря. */
    private fun languageKey(): String = context.textLocale.language.let { if (it == "ru") "" else "|$it" }

    /** [plain] — основной канал, что бы ни было выбрано. */
    fun build(item: PinnedItem, alert: Boolean, plain: Boolean = false): Notification {
        val reminder = item.reminder
        val title = reminder.title.ifBlank { context.getString(R.string.notification_fallback_title) }
        val line = when {
            !item.early -> subtitle(item)
            reminder.placeTrigger == PlaceTrigger.LEAVE -> context.getString(R.string.notification_left)
            else -> context.getString(R.string.notification_arrived)
        } + (reminder.place?.let { " · ${it.name}" } ?: "")
        val notes = reminder.notes.trim()
        val content = pack(item)
        return base(alert, if (plain) CHANNEL else ensureChannel(soundOf(item)))
            .setContentTitle(title)
            .setContentText(if (notes.isEmpty()) line else "$line · ${notes.replace('\n', ' ')}")
            .setStyle(NotificationCompat.BigTextStyle().bigText(if (notes.isEmpty()) line else "$line\n$notes"))
            .setColor(reminder.color.argb())
            .setLargeIcon(reminder.photos.firstOrNull()?.let { photos.load(it, 256) })
            .setWhen(item.state.eventAt.toEpochMilliseconds())
            .setShowWhen(!reminder.allDay)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            // Своя группа у каждого: иначе система сворачивает четыре и больше в одну строку.
            .setGroup("stickly.reminder.${reminder.id}")
            .setContentIntent(Intents.activity(context, DeepLink.Open(reminder.id)))
            .setDeleteIntent(Intents.broadcast(context, Intents.DISMISSED, reminder, content))
            .addAction(0, context.getString(R.string.action_done), Intents.broadcast(context, Intents.DONE, reminder))
            .addAction(
                0, context.getString(R.string.action_plus_hour),
                Intents.broadcast(context, Intents.PLUS_HOUR, reminder),
            )
            // Сразу активность, без приёмника-посредника: на экране блокировки система сама попросит разблокировать.
            .addAction(
                0, context.getString(R.string.action_snooze),
                Intents.activity(context, DeepLink.Snooze(reminder.id)),
            )
            .addExtras(key(contentKey(item)).apply { putBundle(EXTRA_REMINDER, content) })
            .build()
    }

    fun overflowKey(count: Int): String = count.toString() + languageKey()

    fun buildOverflow(count: Int): Notification = base(alert = false)
        .setContentTitle(context.resources.getQuantityString(R.plurals.notification_overflow_title, count, count))
        .setContentText(context.getString(R.string.notification_overflow_text))
        .setNumber(count)
        .setGroup("stickly.overflow")
        .setContentIntent(Intents.activity(context, null))
        .setDeleteIntent(Intents.summaryDismissed(context))
        .addExtras(key(overflowKey(count)))
        .build()

    private fun base(alert: Boolean, channel: String = CHANNEL) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_notification)
        .setOngoing(true)
        .setAutoCancel(false)
        // Новое повторение у висящего должно прозвенеть, всё остальное — нет.
        .setOnlyAlertOnce(!alert)
        .setSilent(!alert)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setPublicVersion(
            NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.notification_fallback_title))
                .setContentText(context.getString(R.string.notification_hidden_text))
                .build(),
        )

    private fun subtitle(item: PinnedItem): String {
        val at = item.state.occurrence.toJavaLocalDateTime()
        // Дата абсолютная: «сегодня» в висящем уведомлении назавтра стало бы ложью.
        val time = if (item.reminder.allDay) {
            context.getString(R.string.notification_all_day, date("EEE, d MMM").format(at))
        } else {
            date("EEE, d MMM, HH:mm").format(at)
        }
        val missed = item.state.missed
        return if (missed > 0) "$time · ${context.getString(R.string.notification_missed, missed)}" else time
    }

    private fun date(pattern: String) = DateTimeFormatter.ofPattern(pattern, context.textLocale)

    private fun key(value: String) = Bundle().apply { putString(EXTRA_KEY, value) }

    /** Полный слепок в самом уведомлении: по нему висящее вернётся, даже если погибла база. */
    private fun pack(item: PinnedItem) = Bundle().apply {
        val r = item.reminder
        putLong("id", r.id)
        putString("title", r.title)
        putString("notes", r.notes.take(MAX_NOTES))
        putString("color", r.color.name)
        putString("startDate", r.startDate.toString())
        putString("time", r.time.toString())
        putBoolean("allDay", r.allDay)
        putInt("leadMinutes", r.leadMinutes)
        putString("recurrence", r.recurrence?.let(RecurrenceCodec::encode))
        putString("next", r.next.toString())
        putString("snoozedUntil", r.snoozedUntil?.toString())
        putLong("createdAt", r.createdAt.toEpochMilliseconds())
        r.folderId?.let { putLong("folderId", it) }
        // Только название, оно и так на виду: адрес и координаты из уведомления прочли бы часы и другие слушатели.
        r.place?.let { putString("placeName", it.name) }
        r.sound?.let { putString("sound", it.encode()) }
        item.groupSound?.let { putString("groupSound", it.encode()) }
        r.photos.takeIf { it.isNotEmpty() }?.let { putStringArray("photos", it.toTypedArray()) }
        if (item.early) putBoolean("early", true)
        r.placeTrigger?.let { putString("trigger", it.name) }
        if (r.nagMinutes > 0) putInt("nag", r.nagMinutes)
        r.origin?.let { putString("origin", it) }
        putString("occurrence", item.state.occurrence.toString())
        putInt("missed", item.state.missed)
        putString("eventAt", item.state.eventAt.toString())
        putString("pinnedAt", item.state.pinnedAt.toString())
    }

    fun unpack(notification: Notification): PinnedItem? = unpack(notification.extras.getBundle(EXTRA_REMINDER))

    fun unpack(content: Bundle?): PinnedItem? = if (content == null) null else runCatching {
        fun text(key: String) = content.getString(key)!!
        val occurrence = LocalDateTime.parse(text("occurrence"))
        PinnedItem(
            Reminder(
                id = content.getLong("id"),
                title = text("title"),
                notes = text("notes"),
                color = ReminderColor.valueOf(text("color")),
                startDate = LocalDate.parse(text("startDate")),
                time = LocalTime.parse(text("time")),
                allDay = content.getBoolean("allDay"),
                leadMinutes = content.getInt("leadMinutes"),
                recurrence = RecurrenceCodec.decode(content.getString("recurrence")),
                next = LocalDateTime.parse(text("next")),
                snoozedUntil = content.getString("snoozedUntil")?.let(Instant::parse),
                heldThrough = occurrence,
                createdAt = Instant.fromEpochMilliseconds(content.getLong("createdAt")),
                folderId = if (content.containsKey("folderId")) content.getLong("folderId") else null,
                place = content.getString("placeName")?.let { Place(it) },
                sound = ReminderSound.decode(content.getString("sound")),
                photos = content.getStringArray("photos")?.toList().orEmpty(),
                nagMinutes = content.getInt("nag"),
                origin = content.getString("origin"),
                placeTrigger = PlaceTrigger.entries.firstOrNull { it.name == content.getString("trigger") },
            ),
            PinnedState(occurrence, content.getInt("missed"), Instant.parse(text("eventAt")), Instant.parse(text("pinnedAt"))),
            ReminderSound.decode(content.getString("groupSound")),
            content.getBoolean("early"),
        )
    }.getOrNull()

    companion object {
        private const val EXTRA_REMINDER = "com.stickly.app.reminder"
        private const val MAX_NOTES = 10_000
        const val CHANNEL = "reminders"
        const val EXTRA_KEY = "com.stickly.app.content"

        fun ReminderColor.argb(): Int = when (this) {
            ReminderColor.CORAL -> 0xFFE4573D
            ReminderColor.AMBER -> 0xFFD98A00
            ReminderColor.LIME -> 0xFF7A9A1E
            ReminderColor.MINT -> 0xFF1E9E7A
            ReminderColor.SKY -> 0xFF2387C9
            ReminderColor.INDIGO -> 0xFF4B5BD6
            ReminderColor.VIOLET -> 0xFF9150D0
            ReminderColor.GRAPHITE -> 0xFF5E6470
        }.toInt()
    }
}
