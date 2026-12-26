package com.stickly.core.model

/** Группа напоминаний («Группа» в интерфейсе; слово group в коде занято историей, см. [Completion.groupId]). */
data class Folder(
    val id: Long = 0,
    val name: String,
    val color: ReminderColor = ReminderColor.CORAL,
    val position: Int = 0,
)
