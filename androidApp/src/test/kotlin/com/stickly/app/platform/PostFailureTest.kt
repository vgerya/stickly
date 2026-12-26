package com.stickly.app.platform

import android.app.Notification
import android.app.NotificationManager
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowNotificationManager

/** Система отказывает в показе одного конкретного напоминания. */
@Implements(NotificationManager::class)
class RefusingNotificationManager : ShadowNotificationManager() {

    @Implementation
    override fun notify(tag: String?, id: Int, notification: Notification) {
        if (tag == refused) throw SecurityException("отказано")
        super.notify(tag, id, notification)
    }

    companion object { var refused: String? = null }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApp::class, shadows = [RefusingNotificationManager::class], qualifiers = "ru")
class PostFailureTest {
    @Test fun `отказ по одному напоминанию не мешает остальным и не тратит его звонок`() = runBlocking {
        val app = RuntimeEnvironment.getApplication() as TestApp
        val manager = app.getSystemService(NotificationManager::class.java)
        fun tags() = manager.activeNotifications.map { it.tag }.toSet()
        (1L..3L).forEach { app.repository.put(reminder(it)) }

        RefusingNotificationManager.refused = "reminder:2"
        app.graph.commands.resync()
        assertEquals(setOf<String?>("reminder:1", "reminder:3"), tags())
        assertNull(RingStore(app).load()[2])

        RefusingNotificationManager.refused = null
        app.graph.commands.resync()
        assertEquals(3, tags().size)
    }
}
