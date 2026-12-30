package com.stickly.app.platform

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.core.content.edit
import com.stickly.app.R
import com.stickly.core.model.BuiltInSound
import com.stickly.core.model.ReminderSound
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest

/**
 * Общий звук и скопированные мелодии. Копируем, потому что чужой файл могут удалить, доступ к нему — отозвать, а до
 * первой разблокировки он вообще закрыт. Наш лежит там же, где база: доступен сразу после перезагрузки.
 */
class SoundStore(private val context: Context) {
    private val storage = context.createDeviceProtectedStorageContext()
    private val prefs = storage.getSharedPreferences("stickly_sound", Context.MODE_PRIVATE)

    var default: ReminderSound
        get() = ReminderSound.decode(prefs.getString("default", null)) ?: ReminderSound.Phone
        set(value) = prefs.edit(commit = true) { putString("default", value.encode()) }

    /** Что проиграет система; null — тишина или мелодия пропала. */
    fun uri(sound: ReminderSound): Uri? = when (sound) {
        is ReminderSound.BuiltIn -> Uri.parse("android.resource://${context.packageName}/raw/${context.resources.getResourceEntryName(raw(sound.sound))}")
        is ReminderSound.Custom -> if (file(context, sound.file).isFile) Uri.parse("content://${context.packageName}.sounds/${sound.file}") else null
        ReminderSound.Phone, ReminderSound.Silent -> null
    }

    /** Откуда скопировали: в списке телефона будет отмечена та же мелодия. */
    fun source(sound: ReminderSound.Custom): Uri? = prefs.getString("from:${sound.file}", null)?.let(Uri::parse)

    /** Скопировать мелодию к себе. Имя — от содержимого: одна и та же второй раз места не займёт. */
    fun import(source: Uri, title: String): ReminderSound.Custom? = try {
        val bytes = context.contentResolver.openInputStream(source)?.use { input ->
            val limited = ByteArray(MAX_BYTES + 1)
            var size = 0
            while (size < limited.size) { val n = input.read(limited, size, limited.size - size); if (n < 0) break; size += n }
            if (size in 1..MAX_BYTES) limited.copyOf(size) else null
        }
        val type = runCatching { context.contentResolver.getType(source) }.getOrNull().orEmpty() // нужен только для расширения
        if (bytes == null) null else {
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes).take(10).joinToString("") { "%02x".format(it) }
            val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(type)?.lowercase()?.filter { it in 'a'..'z' || it in '0'..'9' }
            val name = "$hash.${extension?.ifEmpty { null } ?: "audio"}"
            val target = file(context, name)
            if (!target.isFile) {
                target.parentFile!!.mkdirs()
                val part = File(target.path + ".part")
                part.writeBytes(bytes)
                if (!part.renameTo(target)) throw IOException("не переименовать $part")
            }
            prefs.edit { putString("from:$name", source.toString()) }
            ReminderSound.Custom(name, title.replace('\n', ' ').take(MAX_TITLE))
        }
    } catch (e: IOException) {
        Log.w("Stickly", "Мелодия не скопирована", e); null
    } catch (e: RuntimeException) { // SecurityException и сбои чужих провайдеров
        Log.w("Stickly", "Мелодия не скопирована", e); null
    }

    companion object {
        private const val MAX_BYTES = 10 * 1024 * 1024
        private const val MAX_TITLE = 80

        fun file(context: Context, name: String) = File(File(context.createDeviceProtectedStorageContext().filesDir, "sounds"), name)

        fun raw(sound: BuiltInSound): Int = when (sound) {
            BuiltInSound.BELL -> R.raw.sound_bell
            BuiltInSound.CRYSTAL -> R.raw.sound_crystal
            BuiltInSound.MARIMBA -> R.raw.sound_marimba
            BuiltInSound.HARP -> R.raw.sound_harp
            BuiltInSound.DROP -> R.raw.sound_drop
            BuiltInSound.BIRD -> R.raw.sound_bird
            BuiltInSound.KNOCK -> R.raw.sound_knock
            BuiltInSound.GONG -> R.raw.sound_gong
            BuiltInSound.SIGNAL -> R.raw.sound_signal
        }

        fun title(sound: BuiltInSound): Int = when (sound) {
            BuiltInSound.BELL -> R.string.sound_bell
            BuiltInSound.CRYSTAL -> R.string.sound_crystal
            BuiltInSound.MARIMBA -> R.string.sound_marimba
            BuiltInSound.HARP -> R.string.sound_harp
            BuiltInSound.DROP -> R.string.sound_drop
            BuiltInSound.BIRD -> R.string.sound_bird
            BuiltInSound.KNOCK -> R.string.sound_knock
            BuiltInSound.GONG -> R.string.sound_gong
            BuiltInSound.SIGNAL -> R.string.sound_signal
        }
    }
}

/** Отдаёт системе скопированные мелодии, только чтение и только по выданному разрешению. */
class SoundProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val name = uri.pathSegments.singleOrNull()
        // Та же проверка имени, что у записи в базе: за пределы папки не выйти.
        if (mode != "r" || name == null || ReminderSound.decode("file:$name|") == null) throw FileNotFoundException("$uri")
        return ParcelFileDescriptor.open(SoundStore.file(context!!, name), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(uri.lastPathSegment.orEmpty().substringAfterLast('.')) ?: "audio/*"

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}
