package com.stickly.app.platform

import com.stickly.app.AppGraph
import com.stickly.app.SticklyApplication
import com.stickly.app.widget.HomeWidgets
import com.stickly.app.widget.UndoOffers
import com.stickly.core.data.ReminderRepository
import com.stickly.core.data.createReminderRepository
import com.stickly.core.engine.ReminderService
import com.stickly.core.model.Reminder
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

val UTC = TimeZone.UTC
val NOON = LocalDateTime(2026, 3, 10, 12, 0)

fun reminder(id: Long, at: LocalDateTime = NOON, title: String = "Напоминание $id", notes: String = "") = Reminder(
    id = id, title = title, notes = notes, startDate = at.date, time = at.time, next = at,
    createdAt = Instant.fromEpochMilliseconds(0),
)

class FakeClock(var now: Instant = NOON.toInstant(UTC)) : Clock {
    override fun now() = now
}

/** Настоящее хранилище, которое по команде перестаёт читаться. */
class FlakyRepository(private val real: ReminderRepository) : ReminderRepository by real {
    var failing = false
    override suspend fun getAll(): List<Reminder> {
        if (failing) throw IllegalStateException("база недоступна")
        return real.getAll()
    }
}

/** Приложение на настоящих движке и SQLite; подменены только часы и пояс. */
class TestApp : SticklyApplication() {
    override val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    val repository by lazy { FlakyRepository(createReminderRepository(this, Dispatchers.Unconfined)) }
    val clock = FakeClock()
    val offers = UndoOffers()

    fun stored(id: Long): Reminder? = runBlocking { repository.get(id) }

    override fun createGraph(): AppGraph {
        val platform = AndroidReminderPlatform(
            this, clock, { UTC }, Dispatchers.Unconfined, HomeWidgets(this, offers) { repository.getFolders() },
        )
        return AppGraph(ReminderService(repository, platform, clock) { UTC }, platform, offers)
    }
}
