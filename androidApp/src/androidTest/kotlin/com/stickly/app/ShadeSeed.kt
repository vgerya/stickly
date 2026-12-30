package com.stickly.app

import androidx.test.platform.app.InstrumentationRegistry
import com.stickly.core.model.*
import kotlin.time.Clock
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.*
import org.junit.Test

class ShadeSeed {
    @Test fun seed() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as SticklyApplication
        val service = app.graph.service
        val text = InstrumentationRegistry.getArguments().getString("words")!!.replace('_', ' ').split("|")
        fun r(title: String, day: Int, h: Int, m: Int, c: ReminderColor, notes: String = "", rec: Recurrence? = null) = Reminder(
            title = title, notes = notes, color = c, startDate = LocalDate(2026, 12, day), time = LocalTime(h, m), recurrence = rec, createdAt = Clock.System.now(), id = 0, next = null,
        )
        service.save(r(text[0], 24, 9, 0, ReminderColor.SKY, rec = Recurrence.Rule(Frequency.DAILY)))
        service.save(r(text[1], 26, 20, 6, ReminderColor.CORAL, text[2]))
        service.save(r(text[3], 26, 20, 16, ReminderColor.MINT))
        Unit
    }
}
// v2
// v3
// v4
