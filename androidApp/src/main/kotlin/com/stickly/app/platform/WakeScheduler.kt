package com.stickly.app.platform

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Ровно один точный будильник на ближайшее событие и один страховочный. */
class WakeScheduler(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    fun canBeExact(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    fun schedule(next: Instant?, now: Instant, hanging: Boolean) {
        val operation = Intents.alarm(context, Intents.WAKE)
        if (next == null) {
            alarms.cancel(operation)
        } else {
            // +1 мс: округление вниз разбудило бы чуть раньше срока. Далёкую дату достигаем переходами по HORIZON.
            val at = next.coerceIn(now, now + HORIZON).toEpochMilliseconds() + 1
            arm(at, operation)
        }
        // Пока что-то висит, сверяем шторку часто: система или оболочка могли убрать уведомление без deleteIntent.
        val check = now + if (hanging) WATCH else IDLE
        // И сразу после ближайшего срока: процесс могли убить посреди обработки основного будильника.
        val retry = next?.let { maxOf(it, now) + RETRY }
        if (retry != null && retry < check) arm(retry.toEpochMilliseconds(), Intents.alarm(context, Intents.SAFETY))
        else armSafety(check)
    }

    /** Повторить после сбоя: успешный sync переставит будильник сам. */
    fun watch(now: Instant, after: Duration = WATCH) = armSafety(now + after)

    /** До начала работы: если процесс убьют на середине, сверка повторится почти сразу. */
    fun retrySoon(now: Instant) = arm((now + RETRY).toEpochMilliseconds(), Intents.alarm(context, Intents.SAFETY))

    /** Точный, если разрешено: неточный система вправе отложить на десятки минут. */
    private fun arm(at: Long, operation: PendingIntent) {
        val exact = canBeExact() && try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
            true
        } catch (_: SecurityException) { // разрешение отозвали между проверкой и вызовом
            false
        }
        if (!exact) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
    }

    private fun armSafety(at: Instant) =
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilliseconds(), Intents.alarm(context, Intents.SAFETY))

    companion object {
        val HORIZON = 30.days
        val WATCH = 15.minutes
        val RETRY = 2.minutes
        val IDLE = 12.hours
    }
}
