package com.stickly.app.platform

import android.app.NotificationManager
import com.stickly.app.AppGraph
import com.stickly.core.data.ReminderRepository
import com.stickly.core.data.StorageRecovery
import com.stickly.core.data.createReminderRepository
import com.stickly.core.engine.ReminderService
import com.stickly.core.engine.SaveFolderResult
import com.stickly.core.model.Folder
import com.stickly.core.model.Frequency
import com.stickly.core.model.Recurrence
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDateTime
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Настоящие файл SQLite, движок и шторка; «перезапуск процесса» — новый граф над теми же файлами. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApp::class, qualifiers = "ru")
class DatabaseRecoveryTest {
    private val app get() = RuntimeEnvironment.getApplication() as TestApp
    private val manager get() = app.getSystemService(NotificationManager::class.java)
    private val main get() = app.createDeviceProtectedStorageContext().getDatabasePath("stickly.db")
    private val copy get() = File(main.path + ".copy")
    private val corrupt get() = File(main.path + ".corrupt")
    private val daily = reminder(0, title = "Таблетки", notes = "после еды").copy(recurrence = Recurrence.Rule(Frequency.DAILY))
    private val future = reminder(0, LocalDateTime(2026, 6, 1, 9, 0), "Отпуск")

    private fun start(repository: ReminderRepository = createReminderRepository(app)): ReminderService {
        val platform = AndroidReminderPlatform(app, app.clock, { UTC }, Dispatchers.Unconfined)
        return AppGraph(ReminderService(repository, platform, app.clock) { UTC }, platform).service
    }
    private fun tags() = manager.activeNotifications.mapNotNull { it.tag }.toSet()
    private suspend fun ReminderService.titles() = reminders.first().map { it.title }.toSet()

    private fun awaitCopy() {
        val deadline = System.nanoTime() + 15_000_000_000
        while (!copy.exists() || copy.lastModified() < main.lastModified()) {
            assertTrue(System.nanoTime() < deadline, "копия не появилась")
            Thread.sleep(50)
        }
        Thread.sleep(1_500) // отложенная копия последнего изменения, если первая его уже захватила
    }
    private fun spoil(file: File) = java.io.RandomAccessFile(file, "rw").use { f ->
        f.write(ByteArray(f.length().toInt()) { (it * 31).toByte() })
    }

    @Test fun `повреждённый файл заменяется копией, ничего не теряется`() = runBlocking {
        val first = start()
        first.save(daily)
        first.save(future)
        awaitCopy()
        spoil(main)

        val second = start()
        second.resync()
        assertEquals(setOf("Таблетки", "Отпуск"), second.titles())
        assertEquals(StorageRecovery.RESTORED, second.recovery.value)
        assertEquals(setOf("reminder:1"), tags())
        assertTrue(corrupt.exists())

        // сообщение ждёт пользователя и после перезапуска, а прочитанное не возвращается
        val third = start()
        assertEquals(StorageRecovery.RESTORED, third.recovery.value)
        third.acknowledgeRecovery()
        assertNull(third.recovery.value)
        assertNull(start().recovery.value)
    }

    @Test fun `без копии висящее не снимается и возвращается в базу целиком`() = runBlocking {
        val first = start()
        val id = first.save(daily)
        val before = assertNotNull(first.get(id))
        awaitCopy()
        spoil(main)
        copy.delete()

        val second = start()
        // Первое же действие после беды — создание: новое не должно занять id висящего.
        val added = second.save(reminder(0, title = "Новое"))
        assertEquals(StorageRecovery.LOST, second.recovery.value)
        assertEquals(before, second.get(id))
        assertEquals(setOf("reminder:$id", "reminder:$added"), tags())
        manager.cancelAll()
        start().resync()
        assertEquals(setOf("reminder:$id", "reminder:$added"), tags())
        second.complete(id)
        assertEquals(setOf("reminder:$added"), tags())
    }

    @Test fun `испорченная копия не используется`() = runBlocking {
        val first = start()
        first.save(daily)
        awaitCopy()
        spoil(main)
        spoil(copy)
        val second = start()
        second.resync()
        assertEquals(StorageRecovery.LOST, second.recovery.value)
        assertEquals(setOf("Таблетки"), second.titles())
    }

    @Test fun `пропавший файл не считается новой базой`() = runBlocking {
        val first = start()
        first.save(daily)
        first.save(future)
        awaitCopy()
        assertTrue(main.delete())
        val second = start()
        assertEquals(setOf("Таблетки", "Отпуск"), second.titles())
        assertEquals(StorageRecovery.RESTORED, second.recovery.value)
    }

    @Test fun `повреждение при работающем приложении — запись повторяется сама`() = runBlocking {
        val service = start()
        val id = service.save(daily)
        service.save(future)
        awaitCopy()
        spoil(main)
        val completion = assertNotNull(service.complete(id))
        assertEquals(LocalDateTime(2026, 3, 11, 12, 0), service.get(id)!!.next)
        assertEquals(StorageRecovery.RESTORED, service.recovery.value)
        assertEquals(completion, service.history.first().single())
        assertEquals(setOf("Таблетки", "Отпуск"), service.titles())
    }

    @Test fun `созданное после последней копии возвращается из шторки`() = runBlocking {
        val first = start()
        first.save(future)
        awaitCopy()
        val old = copy.readBytes()
        first.save(daily)
        awaitCopy()
        copy.writeBytes(old)
        spoil(main)
        val second = start()
        second.resync()
        assertEquals(setOf("Таблетки", "Отпуск"), second.titles())
        assertEquals(setOf("reminder:2"), tags())
    }

    @Test fun `обычный запуск ничего не восстанавливает`() = runBlocking {
        val service = start()
        service.save(daily)
        assertNull(service.recovery.value)
        assertFalse(corrupt.exists())
    }

    /** Проверка при открытии видит только начало файла; порчу дальней страницы первым замечает чтение всего списка. */
    @Test fun `испорчена одна дальняя страница, копии нет — висящее не снимается`() = runBlocking {
        val first = start()
        val id = first.save(daily)
        repeat(100) { first.save(future.copy(title = "Дело $it", notes = "подробности ".repeat(30))) }
        awaitCopy()
        spoilPageWith("Дело 90")
        copy.delete()

        val second = start()
        second.resync()
        assertEquals(StorageRecovery.LOST, second.recovery.value)
        assertEquals(setOf("reminder:$id"), tags())
        assertTrue("Таблетки" in second.titles())
    }

    @Test fun `из шторки возвращается название места, но адреса и координат в уведомлении нет`() = runBlocking {
        val place = com.stickly.core.model.Place("Аптека", "Садовая, 5", com.stickly.core.model.GeoPoint(50.45, 30.52))
        val id = start().save(daily.copy(place = place))
        awaitCopy()
        val extras = manager.activeNotifications.single().notification.extras.also { it.keySet() }
        fun dump(b: android.os.Bundle): String = b.keySet().joinToString { k ->
            @Suppress("DEPRECATION") when (val v = b.get(k)) { is android.os.Bundle -> dump(v); is DoubleArray -> v.joinToString(); else -> "$v" }
        }
        val all = dump(extras)
        assertTrue("Аптека" in all)
        assertTrue("Садовая" !in all && "50.45" !in all, all)
        main.writeBytes(ByteArray(main.length().toInt()) { (it * 31).toByte() })
        copy.delete()
        val second = start()
        second.resync()
        assertEquals(com.stickly.core.model.Place("Аптека"), second.get(id)?.place)
    }

    private fun spoilPageWith(text: String) {
        val bytes = main.readBytes()
        val size = ((bytes[16].toInt() and 0xff) shl 8) or (bytes[17].toInt() and 0xff)
        val page = (0 until bytes.size / size).last { p ->
            bytes[p * size].toInt() == 0x0D && String(bytes, p * size, size, Charsets.UTF_8).contains(text)
        }
        for (i in 0 until size) bytes[page * size + i] = (i * 31 + 7).toByte()
        main.writeBytes(bytes)
    }

    @Test fun `из шторки возвращается и группа, но только живая`() = runBlocking {
        val first = start()
        val folder = (first.saveFolder(Folder(name = "Здоровье")) as SaveFolderResult.Saved).id
        awaitCopy()
        val old = copy.readBytes()
        val id = first.save(daily.copy(folderId = folder))
        awaitCopy()

        copy.writeBytes(old) // группа в копии есть, напоминания ещё нет
        spoil(main)
        val second = start()
        second.resync()
        assertEquals(folder, second.get(id)!!.folderId)

        awaitCopy()
        spoil(main)
        copy.delete()
        val third = start()
        third.resync()
        assertEquals(StorageRecovery.LOST, third.recovery.value)
        assertEquals(emptyList(), third.folders.first())
        assertNull(assertNotNull(third.get(id)).folderId)
        assertEquals(setOf("reminder:$id"), tags())
    }
}
