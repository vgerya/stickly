package com.stickly.app.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.max

/**
 * Уменьшенные копии фотографий. Лежат там же, где база: доступны уведомлению сразу после перезагрузки.
 * Место съёмки и прочие метки снимка не сохраняются.
 */
class PhotoStore(context: Context) {
    private val app = context
    private val dir = File(context.createDeviceProtectedStorageContext().filesDir, "photos")

    private fun file(name: String): File? = name.takeIf { NAME.matches(it) }?.let { File(dir, it) }

    /** null — не картинка или её не прочитать. */
    fun import(source: Uri): String? = try {
        val bytes = app.contentResolver.openInputStream(source)?.use { it.readNBytesCompat(MAX_BYTES + 1) }
        val picture = bytes?.takeIf { it.size <= MAX_BYTES }?.let { decode(it, MAX_SIDE) }
        if (picture == null) null else {
            dir.mkdirs()
            val name = UUID.randomUUID().toString().replace("-", "") + ".jpg"
            val part = File(dir, "$name.part")
            part.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            if (!part.renameTo(File(dir, name))) throw IOException("не переименовать $part")
            name
        }
    } catch (e: IOException) {
        Log.w(TAG, "Фото не скопировано", e); null
    } catch (e: RuntimeException) { // SecurityException и сбои чужих провайдеров
        Log.w(TAG, "Фото не скопировано", e); null
    } catch (e: OutOfMemoryError) {
        Log.w(TAG, "Фото слишком большое", e); null
    }

    fun load(name: String, maxSide: Int): Bitmap? = runCatching {
        file(name)?.takeIf { it.isFile }?.let { decode(it.readBytes(), maxSide) }
    }.onFailure { Log.w(TAG, "Фото не открыто", it) }.getOrNull()

    /** Убрать ничьи файлы. Сутки ждём: удаление можно отменить, а черновик — дописать. */
    fun clean(used: Set<String>, now: Long = System.currentTimeMillis()) {
        dir.listFiles()?.filter { it.name !in used && now - it.lastModified() > KEEP_MS }?.forEach { it.delete() }
    }

    private fun decode(bytes: ByteArray, maxSide: Int): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        if (size.outWidth <= 0) return null
        var sample = 1
        while (max(size.outWidth, size.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val degrees = runCatching { ExifInterface(ByteArrayInputStream(bytes)).rotationDegrees }.getOrDefault(0)
        val scale = minOf(1f, maxSide.toFloat() / max(raw.width, raw.height))
        if (degrees == 0 && scale == 1f) return raw
        val matrix = Matrix().apply { postScale(scale, scale); postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (out.size() < limit) { val n = read(buffer, 0, minOf(buffer.size, limit - out.size())); if (n < 0) break; out.write(buffer, 0, n) }
        return out.toByteArray()
    }

    private companion object {
        const val TAG = "Stickly"
        val NAME = Regex("[0-9a-f]{32}\\.jpg")
        const val MAX_SIDE = 1600
        const val MAX_BYTES = 40 * 1024 * 1024
        const val KEEP_MS = 24L * 60 * 60 * 1000
    }
}
