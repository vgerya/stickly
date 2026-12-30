package com.stickly.app.platform

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import com.stickly.ui.NewDraft

/** Что прислали через «Поделиться». Короткий текст — само дело, длинный или ссылка — заметка к нему. */
class SharedContent(private val subject: String, private val text: String, val pictures: List<Uri>) {
    fun draft(photos: List<String>): NewDraft {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val words = lines.filterNot { LINK.containsMatchIn(it) && it.replace(LINK, "").isBlank() }
        return when {
            subject.isNotEmpty() -> NewDraft(subject.take(TITLE), text.takeIf { it != subject }.orEmpty(), photos)
            lines.size == 1 && words.size == 1 && text.length <= TITLE && !LINK.containsMatchIn(text) -> NewDraft(text, "", photos)
            // «Заголовок + ссылка» из браузера: заголовок в название, всё целиком — в заметку.
            else -> NewDraft(words.firstOrNull()?.replace(LINK, "")?.trim()?.takeIf { it.length <= TITLE }.orEmpty(), text, photos)
        }
    }

    companion object {
        private const val TITLE = 150
        private val LINK = Regex("https?://\\S+")

        fun of(intent: Intent, ownPackage: String): SharedContent? {
            val many = intent.action == Intent.ACTION_SEND_MULTIPLE
            if (intent.action != Intent.ACTION_SEND && !many) return null
            val pictures = if (many) IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
            // Только content://: по file:// и через наши провайдеры чужое приложение могло бы подсунуть наши же файлы.
            val safe = pictures.filter { it.scheme == "content" && it.authority?.startsWith("$ownPackage.") != true }
            return if (text.isEmpty() && subject.isEmpty() && safe.isEmpty()) null else SharedContent(subject, text, safe)
        }
    }
}
