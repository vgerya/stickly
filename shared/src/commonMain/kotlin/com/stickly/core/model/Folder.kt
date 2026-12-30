package com.stickly.core.model

/** Группа напоминаний («Группа» в интерфейсе; слово group в коде занято историей, см. [Completion.groupId]). */
data class Folder(
    val id: Long = 0,
    val name: String,
    val color: ReminderColor = ReminderColor.CORAL,
    val position: Int = 0,
    /** Чем звенят напоминания группы, у которых нет своего звука; null — как в настройках. */
    val sound: ReminderSound? = null,
) {
    companion object {
        const val MAX_NAME_LENGTH = 40

        /** Имя в том виде, в каком оно хранится: без пробелов по краям и переносов строк. */
        fun cleanName(raw: String): String = raw.trim().replace(Regex("\\s+"), " ")

        fun sameName(a: String, b: String): Boolean = cleanName(a).lowercase() == cleanName(b).lowercase()
    }
}

/** Снимок удалённой группы и её состава — для «Отменить». */
data class DeletedFolder(val folder: Folder, val reminderIds: List<Long>)
