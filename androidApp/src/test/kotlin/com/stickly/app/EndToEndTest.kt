package com.stickly.app

import android.app.Notification
import android.app.NotificationManager
import com.stickly.app.platform.Intents
import com.stickly.app.platform.NOON
import com.stickly.app.platform.reminder
import com.stickly.core.model.Frequency
import com.stickly.core.model.Recurrence
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Настоящие приложение, движок и SQLite. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class EndToEndTest {
    private val app get() = RuntimeEnvironment.getApplication() as SticklyApplication
    private val manager get() = app.getSystemService(NotificationManager::class.java)
    private fun texts() = manager.activeNotifications.map { it.notification.extras.getString(Notification.EXTRA_TITLE) }

    @Test fun `создать, отложить, выполнить, отменить, удалить`() = runBlocking {
        val service = app.graph.service
        val once = service.save(reminder(0, NOON, "Разовое"))
        assertEquals(listOf<String?>("Разовое"), texts())

        service.snooze(once, service.now() + 1.hours)
        assertTrue(texts().isEmpty())

        val at = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        val daily = service.save(
            reminder(0, at, "Ежедневное").copy(recurrence = Recurrence.Rule(Frequency.DAILY)),
        )
        assertEquals(listOf<String?>("Ежедневное"), texts())
        val done = assertNotNull(service.complete(daily))
        assertTrue(texts().isEmpty())
        service.undo(done)
        assertEquals(listOf<String?>("Ежедневное"), texts())

        manager.cancelAll()
        service.resync()
        assertEquals(listOf<String?>("Ежедневное"), texts())
        service.delete(daily)
        assertTrue(texts().isEmpty())
    }

    @Test fun `кнопка Выполнено закрывает только показанное повторение`() = runBlocking {
        val service = app.graph.service
        val at = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        val id = service.save(reminder(0, at, "Ежедневное").copy(recurrence = Recurrence.Rule(Frequency.DAILY)))
        val token = Intents.tokenOf(service.get(id)!!)
        repeat(2) { app.graph.actions.handle(Intents.DONE, id, token) }
        assertTrue(texts().isEmpty())
        val next = assertNotNull(service.get(id)?.next)
        assertEquals(at.date.toEpochDays() + 1, next.date.toEpochDays())
    }
}
