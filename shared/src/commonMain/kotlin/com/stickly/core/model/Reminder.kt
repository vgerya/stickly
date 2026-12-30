package com.stickly.core.model

import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime

/** Цвет-метка. Порядок и имена стабильны: имя хранится в БД. */
enum class ReminderColor { CORAL, AMBER, LIME, MINT, SKY, INDIGO, VIOLET, GRAPHITE }

/** Имена хранятся в БД. */
enum class PlaceTrigger { ARRIVE, LEAVE }

/**
 * Напоминание. Дата и время «плавающие» (местные): 9:00 остаётся 9:00 в любом часовом поясе.
 *
 * Жизненный цикл: [next] — самое раннее ещё не обработанное повторение, null — всё выполнено (архив).
 * Напоминание «висит» (закреплено), когда наступил [com.stickly.core.engine.ReminderEngine.triggerAt].
 */
data class Reminder(
    val id: Long = 0,
    val title: String,
    val notes: String = "",
    val color: ReminderColor = ReminderColor.CORAL,
    val startDate: LocalDate,
    /** Для [allDay] это время, в которое всплывает уведомление. */
    val time: LocalTime,
    val allDay: Boolean = false,
    /** За сколько минут до события закрепить уведомление (0 — в момент события). */
    val leadMinutes: Int = 0,
    val recurrence: Recurrence? = null,
    val next: LocalDateTime? = null,
    /** Явно отложено до этого момента. */
    val snoozedUntil: Instant? = null,
    /**
     * Самое позднее повторение, которое уже закрепилось и ещё не закрыто. Не null — висит безусловно, что бы ни стало
     * с часами или поясом; снять может только «Выполнено», «Отложить» или перенос.
     * Пишет только ReminderService (см. ReminderEngine.hold).
     */
    val heldThrough: LocalDateTime? = null,
    val createdAt: Instant,
    /** Группа ([Folder]); null — «Без группы». На расписание и шторку не влияет. */
    val folderId: Long? = null,
    /** Где; на расписание и шторку не влияет. */
    val place: Place? = null,
    /** Чем звенеть; null — как в настройках. */
    val sound: ReminderSound? = null,
    /** Пока висит, звенеть снова каждые столько минут; 0 — один раз. */
    val nagMinutes: Int = 0,
    /** Имена файлов с фотографиями, скопированных в приложение. */
    val photos: List<String> = emptyList(),
    /** Повесить раньше срока, когда человек придёт в [place] или уйдёт оттуда. Срок остаётся страховкой. */
    val placeTrigger: PlaceTrigger? = null,
    /** Откуда взялось, см. [com.stickly.core.calendar.EventOrigin]; null — создано в Stickly. */
    val origin: String? = null,
)

/**
 * Запись истории: повторение [occurrence] закрыто пользователем.
 * Одно «Выполнено» закрывает всё накопившееся: по записи на повторение с общим [groupId], «Отменить» возвращает группу.
 */
data class Completion(
    val id: Long = 0,
    val reminderId: Long,
    val occurrence: LocalDateTime,
    val completedAt: Instant,
    /** true — пропущено, false — выполнено. */
    val skipped: Boolean = false,
    /** До какого момента повторение было отложено, когда его закрыли, — чтобы «Отменить» вернуло и это. */
    val snoozedUntil: Instant? = null,
    /** [Reminder.heldThrough] до закрытия — тоже для «Отменить». */
    val heldThrough: LocalDateTime? = null,
    val groupId: Long = 0,
)

/** Снимок удалённого напоминания вместе с историей — для «Отменить». */
data class DeletedReminder(val reminder: Reminder, val history: List<Completion>)
