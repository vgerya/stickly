package com.stickly.app.platform

import android.app.NotificationManager
import android.database.sqlite.SQLiteDatabase
import com.stickly.core.data.StorageRecovery
import com.stickly.core.data.createReminderRepository
import com.stickly.core.engine.ReminderService
import com.stickly.core.engine.SaveFolderResult
import com.stickly.core.model.Completion
import com.stickly.core.model.Folder
import com.stickly.core.model.Frequency
import com.stickly.core.model.GeoPoint
import com.stickly.core.model.MonthlyMode
import com.stickly.core.model.Place
import com.stickly.core.model.Recurrence
import com.stickly.core.model.RecurrenceEnd
import com.stickly.core.model.Reminder
import com.stickly.core.model.ReminderColor
import java.io.File
import java.io.RandomAccessFile
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Обновление с 1.0.0 на настоящем файле: db/stickly-1.0.0.db записан кодом выпущенной версии (коммит e5ea1ae),
 * последняя сверка в нём — 10 марта 2026, 12:00 UTC, то есть [NOON].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApp::class, qualifiers = "ru")
class DatabaseUpgradeTest {
    private val app get() = RuntimeEnvironment.getApplication() as TestApp
    private val manager get() = app.getSystemService(NotificationManager::class.java)
    private val main get() = app.createDeviceProtectedStorageContext().getDatabasePath("stickly.db")
    private val copy get() = File(main.path + ".copy")
    private val released = javaClass.getResourceAsStream("/db/stickly-1.0.0.db")!!.readBytes()

    private val march8 = Instant.parse("2026-03-08T12:00:00Z")
    private val reminders = listOf(
        Reminder(
            id = 2, title = "Оплатить интернет", color = ReminderColor.SKY, startDate = LocalDate(2026, 3, 8),
            time = LocalTime(10, 0), next = LocalDateTime(2026, 3, 8, 10, 0),
            snoozedUntil = Instant.parse("2026-03-13T12:00:00Z"), createdAt = march8,
        ),
        Reminder(
            id = 1, title = "Выпить витамины", notes = "после еды; 'две' штуки\nзапить водой", color = ReminderColor.LIME,
            startDate = LocalDate(2026, 3, 8), time = LocalTime(9, 0), recurrence = Recurrence.Rule(Frequency.DAILY),
            next = LocalDateTime(2026, 3, 9, 9, 0), heldThrough = LocalDateTime(2026, 3, 10, 9, 0), createdAt = march8,
        ),
        Reminder(
            id = 3, title = "Созвон", color = ReminderColor.VIOLET, startDate = LocalDate(2026, 3, 1),
            time = LocalTime(18, 30), leadMinutes = 45,
            recurrence = Recurrence.Rule(
                Frequency.MONTHLY, 2, monthlyMode = MonthlyMode.NthWeekday(-1, DayOfWeek.FRIDAY), end = RecurrenceEnd.Count(6),
            ),
            next = LocalDateTime(2026, 3, 27, 18, 30), createdAt = march8,
        ),
        Reminder(
            id = 4, title = "Купить корм", allDay = true, startDate = LocalDate(2026, 3, 7), time = LocalTime(8, 0),
            createdAt = march8,
        ),
    )
    private val history = listOf(
        Completion(2, 4, LocalDateTime(2026, 3, 7, 8, 0), march8, true, null, LocalDateTime(2026, 3, 7, 8, 0), 2),
        Completion(1, 1, LocalDateTime(2026, 3, 8, 9, 0), march8, false, null, LocalDateTime(2026, 3, 8, 9, 0), 1),
    )

    private fun put(file: File, bytes: ByteArray) { file.parentFile!!.mkdirs(); file.writeBytes(bytes) }
    private fun start(): ReminderService {
        val platform = AndroidReminderPlatform(app, app.clock, { UTC }, Dispatchers.Unconfined)
        return ReminderService(createReminderRepository(app), platform, app.clock) { UTC }
    }
    private fun tags() = manager.activeNotifications.mapNotNull { it.tag }.toSet()
    private fun version(file: File) =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { it.version }

    private suspend fun assertEverythingInPlace(service: ReminderService) {
        service.resync()
        assertEquals(reminders, service.reminders.first())
        assertEquals(history, service.history.first())
        assertEquals(emptyList(), service.folders.first())
        assertEquals(setOf("reminder:1"), tags())
        assertEquals(3, version(main))
    }

    /** Испортить страницы таблицы напоминаний, не трогая заголовок и схему: заметит это только миграция. */
    private fun withBrokenTable(bytes: ByteArray): ByteArray {
        val file = File(app.cacheDir, "broken.db").apply { parentFile!!.mkdirs(); writeBytes(bytes) }
        val (root, size) = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("SELECT rootpage FROM sqlite_master WHERE name = 'reminder'", null)
                .use { it.moveToFirst(); it.getLong(0) } to db.pageSize
        }
        RandomAccessFile(file, "rw").use { it.seek((root - 1) * size); it.write(ByteArray(size.toInt()) { 0x5A }) }
        return file.readBytes()
    }

    @Test fun `база 1_0_0 открывается без потерь, висящее висит, группы работают`() = runBlocking {
        put(main, released)
        val service = start()
        assertEverythingInPlace(service)
        assertNull(service.recovery.value)

        val folder = (service.saveFolder(Folder(name = "Дом")) as SaveFolderResult.Saved).id
        assertTrue(service.moveToFolder(listOf(1, 3), folder))
        assertEquals(
            reminders.map { if (it.id == 1L || it.id == 3L) it.copy(folderId = folder) else it }, service.reminders.first(),
        )
        // id удалённого в 1.0.0 напоминания не достаётся новому
        assertEquals(6, service.save(reminder(0)))
    }

    @Test fun `копия 1_0_0 годится для восстановления`() = runBlocking {
        put(main, ByteArray(released.size) { (it * 31).toByte() })
        put(copy, released)
        val service = start()
        assertEverythingInPlace(service)
        assertEquals(StorageRecovery.RESTORED, service.recovery.value)
    }

    @Test fun `порча, найденная посреди миграции, — восстановление, а не потеря`() = runBlocking {
        put(copy, released)
        put(main, withBrokenTable(released))
        val service = start()
        assertEverythingInPlace(service)
        assertEquals(StorageRecovery.RESTORED, service.recovery.value)
    }

    @Test fun `сорвавшаяся миграция не трогает данные, а копия снята прямо перед ней`() = runBlocking {
        put(main, released)
        // Чужая таблица с тем же именем: миграция упадёт, хотя файл исправен.
        SQLiteDatabase.openDatabase(main.path, null, SQLiteDatabase.OPEN_READWRITE).use { it.execSQL("CREATE TABLE folder (x)") }
        val before = main.readBytes()
        assertTrue(runCatching { start().resync() }.isFailure)
        assertEquals(1, version(main))
        assertContentEquals(before, main.readBytes())
        assertContentEquals(before, copy.readBytes())

        SQLiteDatabase.openDatabase(main.path, null, SQLiteDatabase.OPEN_READWRITE).use { it.execSQL("DROP TABLE folder") }
        val service = start()
        assertEverythingInPlace(service)
        assertNull(service.recovery.value)
    }

    @Test fun `база 1_1_1 с группой и ссылкой открывается без потерь, место сохраняется`() = runBlocking {
        val bytes = javaClass.getResourceAsStream("/db/stickly-1.1.1.db")!!.readBytes()
        put(main, bytes)
        val vitamins = reminders[1].copy(notes = "https://example.org/a", folderId = 1)
        val dentist = Reminder(
            id = 2, title = "Стоматолог", color = ReminderColor.SKY, startDate = LocalDate(2026, 3, 20), time = LocalTime(10, 0),
            leadMinutes = 60, next = LocalDateTime(2026, 3, 20, 10, 0), createdAt = march8, folderId = 1,
        )
        val service = start()
        service.resync()
        assertNull(service.recovery.value)
        assertEquals(listOf(vitamins, dentist), service.reminders.first())
        assertEquals(listOf(Folder(1, "Здоровье", ReminderColor.LIME, 0)), service.folders.first())
        assertEquals(setOf("reminder:1"), tags())
        assertEquals(3, version(main))

        val place = Place("Клиника", "Садовая, 5", GeoPoint(50.4501, 30.5234))
        service.save(dentist.copy(place = place))
        assertEquals(place, service.get(2)?.place)
        service.save(service.get(2)!!.copy(place = null))
        assertNull(service.get(2)?.place)
    }

    @Test fun `копия 1_1_1 годится для восстановления`() = runBlocking {
        put(main, ByteArray(released.size) { (it * 31).toByte() })
        put(copy, javaClass.getResourceAsStream("/db/stickly-1.1.1.db")!!.readBytes())
        val service = start()
        service.resync()
        assertEquals(StorageRecovery.RESTORED, service.recovery.value)
        assertEquals(listOf(1L, 2L), service.reminders.first().map { it.id })
        assertEquals(setOf("reminder:1"), tags())
    }
}
