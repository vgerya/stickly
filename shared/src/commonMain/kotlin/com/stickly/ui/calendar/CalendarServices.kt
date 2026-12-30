package com.stickly.ui.calendar

import com.stickly.core.model.Reminder
import kotlinx.coroutines.flow.StateFlow

data class PhoneCalendar(val id: Long, val name: String, val account: String, val argb: Int, val selected: Boolean)

data class CalendarLink(val connected: Boolean = false, val calendars: List<PhoneCalendar> = emptyList())

/** Календарь телефона: в нём и Google Календарь, и всё, что с ним синхронизируется. */
interface CalendarServices {
    val link: StateFlow<CalendarLink>
    /** Попросит доступ и заберёт события. false — доступа не дали. */
    suspend fun connect(): Boolean
    fun disconnect()
    fun select(calendarId: Long, on: Boolean)
    /** Открыть в календаре готовое событие; сохраняет его сам пользователь. false — календаря нет. */
    fun export(reminder: Reminder): Boolean
}
