package com.stickly.core.model

/** Встроенные звуки. Имена хранятся в БД и в id каналов: не переименовывать. */
enum class BuiltInSound { BELL, CRYSTAL, MARIMBA, HARP, DROP, BIRD, KNOCK, GONG, SIGNAL }

/** Чем звенит напоминание. У самого напоминания null значит «как в настройках». */
sealed interface ReminderSound {
    /** Звук уведомлений телефона. */
    data object Phone : ReminderSound

    /** Без мелодии; вибрация и всплытие остаются. */
    data object Silent : ReminderSound

    data class BuiltIn(val sound: BuiltInSound) : ReminderSound

    /** Мелодия, скопированная в приложение: [file] — имя файла, [title] — как она называлась. */
    data class Custom(val file: String, val title: String) : ReminderSound

    fun encode(): String = when (this) {
        Phone -> "phone"
        Silent -> "silent"
        is BuiltIn -> "built:${sound.name}"
        is Custom -> "file:$file|$title"
    }

    companion object {
        /** null — не задан или записан более новой версией. */
        fun decode(text: String?): ReminderSound? = when {
            text == "phone" -> Phone
            text == "silent" -> Silent
            text == null -> null
            text.startsWith("built:") -> BuiltInSound.entries.firstOrNull { it.name == text.removePrefix("built:") }?.let(::BuiltIn)
            text.startsWith("file:") -> text.removePrefix("file:").let { rest ->
                val file = rest.substringBefore('|')
                // Имя уходит в путь: ничего, кроме букв, цифр и точки.
                if (file.isEmpty() || !file.all { it in 'a'..'z' || it in '0'..'9' || it == '.' } || ".." in file) null
                else Custom(file, rest.substringAfter('|', ""))
            }
            else -> null
        }
    }
}
