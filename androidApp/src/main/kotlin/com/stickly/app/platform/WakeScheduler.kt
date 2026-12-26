package com.stickly.app.platform

import android.app.AlarmManager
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
            val exact = canBeExact() && try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
                true
            } catch (_: SecurityException) { // разрешение отозвали между проверкой и вызовом
                false
            }
            if (!exact) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
        }
        // Пока что-то висит, сверяем шторку часто: система или оболочка могли убрать уведомление без deleteIntent.
        armSafety(now + if (hanging) WATCH else IDLE)
    }

    /** Подстраховаться до начала работы или после сбоя: успешный sync переставит будильник сам. */
    fun watch(now: Instant, after: Duration = WATCH) = armSafety(now + after)

    private fun armSafety(at: Instant) =
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilliseconds(), Intents.alarm(context, Intents.SAFETY))

    companion object {
        val HORIZON = 30.days
        val WATCH = 15.minutes
        val IDLE = 12.hours
    }
}
