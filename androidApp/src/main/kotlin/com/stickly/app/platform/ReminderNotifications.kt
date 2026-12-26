package com.stickly.app.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import androidx.core.app.NotificationCompat
import com.stickly.app.R
import com.stickly.core.data.RecurrenceCodec
import com.stickly.core.model.Reminder
import com.stickly.core.model.ReminderColor
import com.stickly.core.shade.PinnedItem
import com.stickly.ui.DeepLink
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toJavaLocalDateTime

/** Внешний вид уведомлений и канал. */
class ReminderNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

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

    /** Меняется, только когда меняется видимое содержимое или то, на что действуют кнопки. */
    fun contentKey(item: PinnedItem): String = with(item.reminder) {
        "$title|$notes|$color|$allDay|${item.state.occurrence}|${item.state.eventAt}|${item.state.missed}|${Intents.tokenOf(this)}"
    }

    fun build(item: PinnedItem, alert: Boolean): Notification {
        val reminder = item.reminder
        val title = reminder.title.ifBlank { context.getString(R.string.notification_fallback_title) }
        val line = subtitle(item)
        val notes = reminder.notes.trim()
        return base(alert)
            .setContentTitle(title)
            .setContentText(if (notes.isEmpty()) line else "$line · ${notes.replace('\n', ' ')}")
            .setStyle(NotificationCompat.BigTextStyle().bigText(if (notes.isEmpty()) line else "$line\n$notes"))
            .setColor(reminder.color.argb())
            .setWhen(item.state.eventAt.toEpochMilliseconds())
            .setShowWhen(!reminder.allDay)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            // Своя группа у каждого: иначе система сворачивает четыре и больше в одну строку.
            .setGroup("stickly.reminder.${reminder.id}")
            .setContentIntent(Intents.activity(context, DeepLink.Open(reminder.id)))
            .setDeleteIntent(Intents.broadcast(context, Intents.DISMISSED, reminder))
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
            .addExtras(key(contentKey(item)).apply { putBundle(EXTRA_REMINDER, pack(reminder)) })
            .build()
    }

    fun buildOverflow(count: Int): Notification = base(alert = false)
        .setContentTitle(context.resources.getQuantityString(R.plurals.notification_overflow_title, count, count))
        .setContentText(context.getString(R.string.notification_overflow_text))
        .setNumber(count)
        .setGroup("stickly.overflow")
        .setContentIntent(Intents.activity(context, null))
        .setDeleteIntent(Intents.summaryDismissed(context))
        .addExtras(key(count.toString()))
        .build()

    private fun base(alert: Boolean) = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.ic_notification)
        .setOngoing(true)
        .setAutoCancel(false)
        // Новое повторение у висящего должно прозвенеть, всё остальное — нет.
        .setOnlyAlertOnce(!alert)
        .setSilent(!alert)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setPublicVersion(
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.notification_fallback_title))
                .setContentText(context.getString(R.string.notification_hidden_text))
                .build(),
        )

    private fun subtitle(item: PinnedItem): String {
        val at = item.state.occurrence.toJavaLocalDateTime()
        // Дата абсолютная: «сегодня» в висящем уведомлении назавтра стало бы ложью.
        val time = if (item.reminder.allDay) {
            context.getString(R.string.notification_all_day, DATE.format(at))
        } else {
            DATE_TIME.format(at)
        }
        val missed = item.state.missed
        return if (missed > 0) "$time · ${context.getString(R.string.notification_missed, missed)}" else time
    }

    private fun key(value: String) = Bundle().apply { putString(EXTRA_KEY, value) }

    /** Полный слепок в самом уведомлении: по нему висящее вернётся, даже если погибла база. */
    private fun pack(r: Reminder) = Bundle().apply {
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
        putLong("createdAt", r.createdAt.toEpochMilliseconds())
    }

    fun unpack(notification: Notification): Reminder? = runCatching {
        val b = notification.extras.getBundle(EXTRA_REMINDER) ?: return null
        Reminder(
            id = b.getLong("id"),
            title = b.getString("title")!!,
            notes = b.getString("notes")!!,
            color = ReminderColor.valueOf(b.getString("color")!!),
            startDate = LocalDate.parse(b.getString("startDate")!!),
            time = LocalTime.parse(b.getString("time")!!),
            allDay = b.getBoolean("allDay"),
            leadMinutes = b.getInt("leadMinutes"),
            recurrence = RecurrenceCodec.decode(b.getString("recurrence")),
            next = LocalDateTime.parse(b.getString("next")!!),
            createdAt = Instant.fromEpochMilliseconds(b.getLong("createdAt")),
        )
    }.getOrNull()

    companion object {
        private const val EXTRA_REMINDER = "com.stickly.app.reminder"
        private const val MAX_NOTES = 10_000
        const val CHANNEL = "reminders"
        const val EXTRA_KEY = "com.stickly.app.content"
        private val RU: Locale = Locale.forLanguageTag("ru")
        private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM", RU)
        private val DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM, HH:mm", RU)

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
