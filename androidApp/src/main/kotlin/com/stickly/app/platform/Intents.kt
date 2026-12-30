package com.stickly.app.platform

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import com.stickly.app.MainActivity
import com.stickly.app.receiver.ActionReceiver
import com.stickly.app.receiver.AlarmReceiver
import com.stickly.app.widget.WidgetClickActivity
import com.stickly.app.widget.WidgetPinnedReceiver
import com.stickly.core.model.Reminder
import com.stickly.ui.DeepLink
import com.stickly.ui.NewDraft
import kotlinx.datetime.LocalDateTime

/**
 * Все Intent приложения. PendingIntent различаются действием и data (stickly://reminder/42), а не extras:
 * extras система при сравнении игнорирует.
 */
object Intents {
    const val DONE = "com.stickly.app.action.DONE"
    const val PLUS_HOUR = "com.stickly.app.action.PLUS_HOUR"
    /** Галочка виджета: то же «Выполнено», но с предложением отменить. */
    const val WIDGET_DONE = "com.stickly.app.action.WIDGET_DONE"
    const val WIDGET_UNDO = "com.stickly.app.action.WIDGET_UNDO"
    const val WIDGET_PINNED = "com.stickly.app.action.WIDGET_PINNED"
    const val DISMISSED = "com.stickly.app.action.DISMISSED"
    const val WAKE = "com.stickly.app.action.WAKE"
    const val SAFETY = "com.stickly.app.action.SAFETY"
    private const val OPEN = "com.stickly.app.action.OPEN"
    private const val SNOOZE = "com.stickly.app.action.SNOOZE"
    private const val NEW = "com.stickly.app.action.NEW"
    private val WIDGET_ACTIONS = setOf(WIDGET_DONE, WIDGET_UNDO)
    /** Ярлык на значке приложения. */
    private const val SPEAK = "com.stickly.app.action.SPEAK"
    private const val EXTRA_DRAFT = "draft"
    private const val EXTRA_TOKEN = "token"
    private const val EXTRA_CONTENT = "content"
    private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    private fun uri(id: Long): Uri = Uri.parse("stickly://reminder/$id")
    private fun folderUri(id: Long): Uri = Uri.parse("stickly://folder/$id")

    fun reminderId(intent: Intent): Long? = idOf(intent, "reminder")

    private fun idOf(intent: Intent, host: String): Long? =
        intent.data?.takeIf { it.scheme == "stickly" && it.host == host }?.lastPathSegment?.toLongOrNull()

    fun token(intent: Intent): String? = intent.getStringExtra(EXTRA_TOKEN)

    /** Состояние, для которого нарисована кнопка: защищает от двойного нажатия и устаревших уведомлений. */
    fun tokenOf(reminder: Reminder): String = "${reminder.next}|${reminder.snoozedUntil}"

    /** Какое повторение видел пользователь, когда нажимал. */
    fun occurrence(token: String?): LocalDateTime? =
        token?.substringBefore('|')?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }

    /** Слепок уведомления, лежащий в его deleteIntent: вернуть смахнутое можно, не дожидаясь базы. */
    fun content(intent: Intent): Bundle? = intent.getBundleExtra(EXTRA_CONTENT)

    fun broadcast(context: Context, action: String, reminder: Reminder, content: Bundle? = null): PendingIntent = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, ActionReceiver::class.java).setAction(action).setData(uri(reminder.id))
            .putExtra(EXTRA_TOKEN, tokenOf(reminder))
            .apply { content?.let { putExtra(EXTRA_CONTENT, it) } }
            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
        FLAGS,
    )

    fun summaryDismissed(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, ActionReceiver::class.java).setAction(DISMISSED), FLAGS,
    )

    fun alarm(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
        context, if (action == SAFETY) 1 else 0,
        // Срочному broadcast система даёт 10 секунд вместе с холодным стартом, потом убивает процесс.
        // Страховочный — обычный (60 секунд): он должен справиться там, где срочный не успел.
        Intent(context, AlarmReceiver::class.java).setAction(action)
            .addFlags(if (action == SAFETY) 0 else Intent.FLAG_RECEIVER_FOREGROUND),
        FLAGS,
    )

    fun activity(context: Context, link: DeepLink?): PendingIntent =
        PendingIntent.getActivity(context, 0, activityIntent(context, link), FLAGS)

    fun activityIntent(context: Context, link: DeepLink?): Intent =
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply {
            when (link) {
                null -> action = Intent.ACTION_MAIN
                is DeepLink.Open -> setAction(OPEN).setData(uri(link.reminderId))
                is DeepLink.Snooze -> setAction(SNOOZE).setData(uri(link.reminderId))
                is DeepLink.New -> setAction(NEW).setData(link.folderId?.let(::folderUri)).also { i -> link.draft?.let { i.putExtra(EXTRA_DRAFT, pack(it)) } }
            }
        }

    private fun pack(draft: NewDraft) = Bundle().apply {
        putString("text", draft.text); putString("notes", draft.notes)
        putStringArrayList("photos", ArrayList(draft.photos)); putBoolean("listen", draft.listen)
    }

    private fun unpack(b: Bundle) =
        NewDraft(b.getString("text").orEmpty(), b.getString("notes").orEmpty(), b.getStringArrayList("photos").orEmpty(), b.getBoolean("listen"))

    fun deepLink(intent: Intent?): DeepLink? = when (intent?.action) {
        OPEN -> reminderId(intent)?.let(DeepLink::Open)
        SNOOZE -> reminderId(intent)?.let(DeepLink::Snooze)
        NEW -> DeepLink.New(folderId(intent), intent.getBundleExtra(EXTRA_DRAFT)?.let(::unpack))
        SPEAK -> DeepLink.New(draft = NewDraft(listen = true))
        else -> null
    }

    /**
     * Общий шаблон строк виджета. Он обязан быть изменяемым: лаунчер дописывает в него [fillOpen], [fillDone] или [fillUndo].
     * Поэтому компонент задан явно и закрыт для других приложений, а действие и data пусты — их заполнит строка.
     */
    fun widgetRow(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, WidgetClickActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
        PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0,
    )

    /**
     * Лаунчер поставил виджет, который попросили из приложения. Изменяемый: id виджета впишет система.
     * Группа — в data, чтобы ответы на две просьбы подряд не перепутались.
     */
    fun widgetPinned(context: Context, folderId: Long): PendingIntent = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, WidgetPinnedReceiver::class.java).setAction(WIDGET_PINNED).setData(folderUri(folderId))
            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
        PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0,
    )

    fun folderId(intent: Intent): Long? = idOf(intent, "folder")

    fun fillMain(): Intent = Intent(Intent.ACTION_MAIN)
    fun fillOpen(reminderId: Long): Intent = Intent(OPEN).setData(uri(reminderId))
    fun fillDone(reminder: Reminder): Intent = fillAction(WIDGET_DONE, reminder)
    fun fillUndo(reminder: Reminder): Intent = fillAction(WIDGET_UNDO, reminder)
    private fun fillAction(action: String, reminder: Reminder) =
        Intent(action).setData(uri(reminder.id)).putExtra(EXTRA_TOKEN, tokenOf(reminder))

    /** Действие из списка виджета — в тот же приёмник, что и кнопки шторки. null — это не действие, а открытие. */
    fun widgetBroadcast(context: Context, click: Intent): Intent? = if (click.action !in WIDGET_ACTIONS) null else
        Intent(context, ActionReceiver::class.java).setAction(click.action).setData(click.data)
            .putExtra(EXTRA_TOKEN, token(click)).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
}
