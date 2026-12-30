package com.stickly.app.platform

import android.app.Notification
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import com.stickly.app.sound.AndroidSoundServices
import com.stickly.core.model.BuiltInSound
import com.stickly.core.model.Folder
import com.stickly.core.model.ReminderSound
import com.stickly.ui.sound.SoundPick
import com.stickly.ui.sound.SoundSource
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowNotificationManager

/** Система не пускает к мелодии: отказывает всем каналам, кроме основного. */
@Implements(NotificationManager::class)
class PickyNotificationManager : ShadowNotificationManager() {
    @Implementation
    override fun notify(tag: String?, id: Int, notification: Notification) {
        if (picky && notification.channelId != ReminderNotifications.CHANNEL) throw SecurityException("нет доступа к звуку")
        super.notify(tag, id, notification)
    }

    companion object { var picky = false }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApp::class, shadows = [PickyNotificationManager::class], qualifiers = "ru")
class SoundTest {
    private val app get() = RuntimeEnvironment.getApplication() as TestApp
    private val manager get() = app.getSystemService(NotificationManager::class.java)
    private fun resync() = runBlocking { app.graph.service.resync() }
    private fun put(id: Long, sound: ReminderSound?) { runBlocking { app.repository.save(reminder(id).copy(sound = sound)) }; resync() }
    private fun shown(id: Long) = assertNotNull(manager.activeNotifications.find { it.tag == "reminder:$id" }).notification
    private fun channel(id: Long) = manager.getNotificationChannel(shown(id).channelId)
    private fun Notification.rings() = groupAlertBehavior == Notification.GROUP_ALERT_ALL
    private val harp = ReminderSound.BuiltIn(BuiltInSound.HARP)

    @Test fun `у каждого звука свой канал, обычный остаётся прежним`() {
        put(1, null); put(2, harp); put(3, ReminderSound.Silent); put(4, ReminderSound.Phone)
        assertEquals("reminders", shown(1).channelId)
        assertEquals("reminders", shown(4).channelId)
        assertEquals("android.resource://com.stickly.app/raw/sound_harp", channel(2).sound.toString())
        assertEquals("Напоминания: Арфа", channel(2).name.toString())
        assertNull(channel(3).sound)
        (1L..4L).forEach { assertEquals(NotificationManager.IMPORTANCE_HIGH, channel(it).importance); assertTrue(shown(it).rings()) }
    }

    @Test fun `свой звук главнее звука группы, а он — общего`() {
        val gong = ReminderSound.BuiltIn(BuiltInSound.GONG)
        val folder = runBlocking { app.repository.saveFolder(Folder(name = "Дом", sound = gong)) }
        assertEquals(gong, runBlocking { app.repository.getFolders() }.single().sound)
        put(1, null); put(2, harp); put(3, null)
        runBlocking { app.graph.service.moveToFolder(listOf(1, 2), folder) }
        assertEquals(listOf("reminders.gong", "reminders.harp", "reminders"), listOf(1L, 2L, 3L).map { shown(it).channelId })
        // Смахнули: возвращается из слепка, с тем же звуком.
        assertEquals(gong, ReminderNotifications(app).unpack(shown(1))?.groupSound)
        runBlocking { app.graph.service.saveFolder(Folder(folder, "Дом", sound = ReminderSound.Silent)) }
        assertEquals("reminders.silent", shown(1).channelId)
        assertEquals(false, shown(1).rings())
        runBlocking { app.graph.service.deleteFolder(folder) }
        assertEquals("reminders", shown(1).channelId)
    }

    @Test fun `список звуков телефона открывается как в настройках, ответы понимаем`() = runBlocking<Unit>(Dispatchers.Unconfined) {
        val services = AndroidSoundServices(app) {}
        val slack = Uri.parse("content://media/external/audio/media/7")
        shadowOf(app.contentResolver).registerInputStreamSupplier(slack) { ByteArrayInputStream(ByteArray(3_000) { 1 }) }
        var asked: Intent? = null
        suspend fun answer(current: ReminderSound, data: Intent?): SoundPick {
            services.attach(this) { asked = it; services.onAnswer(data) }
            return services.pick(SoundSource.PHONE, current)
        }
        fun chosen(uri: Uri?) = Intent().putExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, uri)
        fun existing() = asked!!.extras!!.get(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI)

        assertEquals(SoundPick.Picked(ReminderSound.Phone), answer(ReminderSound.Silent, chosen(Settings.System.DEFAULT_NOTIFICATION_URI)))
        assertEquals(RingtoneManager.TYPE_NOTIFICATION, asked!!.getIntExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, 0))
        assertNull(existing())
        assertEquals(SoundPick.Picked(ReminderSound.Silent), answer(ReminderSound.Phone, chosen(null)))
        assertEquals(Settings.System.DEFAULT_NOTIFICATION_URI, existing())
        assertEquals(SoundPick.Cancelled, answer(ReminderSound.Phone, null))
        val picked = (answer(ReminderSound.Phone, chosen(slack)) as SoundPick.Picked).sound
        answer(picked, null)
        assertEquals(slack, existing())
    }

    @Test fun `звуки из набора есть в приложении`() {
        for (sound in BuiltInSound.entries) assertTrue(app.resources.openRawResource(SoundStore.raw(sound)).use { it.readBytes() }.size > 5_000, sound.name)
        assertEquals(BuiltInSound.entries.size, BuiltInSound.entries.map(SoundStore::raw).toSet().size)
    }

    @Test fun `общий звук меняет висящее молча и переживает перезапуск`() {
        put(1, null); put(2, harp)
        app.sounds.setDefault(ReminderSound.BuiltIn(BuiltInSound.GONG)); resync()
        assertEquals("reminders.gong", shown(1).channelId)
        assertEquals("reminders.harp", shown(2).channelId)
        assertEquals(false, shown(1).rings())
        assertEquals(ReminderSound.BuiltIn(BuiltInSound.GONG), SoundStore(app).default)
    }

    @Test fun `своя мелодия копируется, звучит из копии, а пропав — уступает обычной`() {
        val source = Uri.parse("content://music/1")
        val bytes = ByteArray(5_000) { it.toByte() }
        shadowOf(app.contentResolver).registerInputStreamSupplier(source) { ByteArrayInputStream(bytes) }
        val mine = assertNotNull(SoundStore(app).import(source, "Моя | песня"))
        assertEquals(mine, ReminderSound.decode(mine.encode()))
        put(1, mine)
        val uri = channel(1).sound
        assertEquals("content://com.stickly.app.sounds/${mine.file}", uri.toString())
        assertEquals("Напоминания: Моя | песня", channel(1).name.toString())
        val provider = Robolectric.setupContentProvider(SoundProvider::class.java, "com.stickly.app.sounds")
        assertContentEquals(bytes, provider.openFile(uri, "r").use { java.io.FileInputStream(it.fileDescriptor).readBytes() })
        for (bad in listOf("../databases/stickly.db", "..", "A.mp3")) {
            assertFailsWith<FileNotFoundException> { provider.openFile(Uri.Builder().scheme("content").authority("x").appendPath(bad).build(), "r") }
        }
        SoundStore.file(app, mine.file).delete()
        put(2, mine)
        assertEquals("reminders", shown(2).channelId)
    }

    @Test fun `слишком большой и пустой файлы не берём`() {
        val source = Uri.parse("content://music/2")
        shadowOf(app.contentResolver).registerInputStreamSupplier(source) { ByteArrayInputStream(ByteArray(10 * 1024 * 1024 + 1)) }
        assertNull(SoundStore(app).import(source, ""))
        shadowOf(app.contentResolver).registerInputStreamSupplier(source) { ByteArrayInputStream(ByteArray(0)) }
        assertNull(SoundStore(app).import(source, ""))
        assertNull(SoundStore(app).import(Uri.parse("content://nowhere/1"), ""))
    }

    @Test fun `выключенный канал звука не прячет напоминание`() {
        put(1, harp)
        manager.getNotificationChannel("reminders.harp").importance = NotificationManager.IMPORTANCE_NONE
        put(2, harp)
        assertEquals("reminders", shown(2).channelId)
    }

    @Test fun `не пустили к мелодии — висит с обычным звуком`() {
        PickyNotificationManager.picky = true
        try { put(1, harp) } finally { PickyNotificationManager.picky = false }
        assertEquals("reminders", shown(1).channelId)
        assertTrue(shown(1).rings())
    }

    @Test fun `звук переживает потерю базы и смахивание`() {
        put(1, harp)
        val item = assertNotNull(ReminderNotifications(app).unpack(shown(1)))
        assertEquals(harp, item.reminder.sound)
        assertEquals(harp, app.stored(1)?.sound)
    }

    @Test fun `провайдер закрыт для чужих и доступен до разблокировки`() {
        val info = app.packageManager.resolveContentProvider("com.stickly.app.sounds", PackageManager.MATCH_ALL)!!
        assertEquals(false, info.exported)
        assertTrue(info.grantUriPermissions && info.directBootAware)
    }
}
