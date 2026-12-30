package com.stickly.ui.photo

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap

enum class PhotoSource { GALLERY, CAMERA }

/** Фотографии напоминаний. Снимки копируются в приложение: из галереи их могут удалить. */
interface PhotoServices {
    val hasCamera: Boolean
    /** Имена добавленных файлов; пусто — отменили, null — не получилось. */
    suspend fun pick(source: PhotoSource, limit: Int): List<String>?
    /** null — файла больше нет. [maxSide] — сколько точек хватит по длинной стороне. */
    suspend fun load(name: String, maxSide: Int): ImageBitmap?
}

const val MAX_PHOTOS = 6

val LocalPhotos = staticCompositionLocalOf<PhotoServices?> { null }
