package com.stickly.core

import com.stickly.core.engine.ReminderEngine
import com.stickly.core.model.Frequency
import com.stickly.core.model.GeoPoint
import com.stickly.core.model.Place
import com.stickly.core.model.PlaceTrigger
import com.stickly.core.model.Recurrence
import com.stickly.core.model.Reminder
import com.stickly.core.shade.RingState
import com.stickly.core.shade.ShadePlanner
import com.stickly.core.shade.ShadeSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone

class NagAndPlaceTest {
    private val zone = TimeZone.UTC
    private fun at(s: String) = Instant.parse("${s}Z")
    private fun reminder(start: String, nag: Int = 0, trigger: PlaceTrigger? = null, rule: Recurrence? = null) = LocalDateTime.parse(start).let {
        ReminderEngine.schedule(
            Reminder(1, "Т", startDate = it.date, time = it.time, nagMinutes = nag, placeTrigger = trigger, recurrence = rule,
                place = Place("Магазин", "", GeoPoint(50.0, 30.0)), createdAt = at("2027-01-01T00:00:00")),
            null, at("2027-01-01T00:00:00"), zone,
        )
    }

    private var rings = emptyMap<Long, RingState>()
    private fun ring(r: Reminder, now: Instant) = ShadePlanner.plan(listOf(r), ShadeSnapshot.of(listOf(r), now, zone), rings, now, 45).also { rings = it.rings }

    @Test fun ringsAgainUntilDone() {
        val r = reminder("2027-01-01T09:00", nag = 10)
        val start = at("2027-01-01T09:00:00")
        val rang = (0..35 step 5).filter { m -> ring(r, start + m.minutes).posts.single().alert }
        assertEquals(listOf(0, 10, 20, 30), rang)
        assertEquals(start + 40.minutes, ring(r, start + 36.minutes).nextNag)
        val done = ReminderEngine.complete(r, start + 37.minutes, zone).reminder
        ring(done, start + 37.minutes).let { assertTrue(it.posts.isEmpty()); assertNull(it.nextNag) }
    }

    @Test fun withoutNagRingsOnce() {
        val r = reminder("2027-01-01T09:00")
        val start = at("2027-01-01T09:00:00")
        assertTrue(ring(r, start).posts.single().alert)
        ring(r, start + 600.minutes).let { assertFalse(it.posts.single().alert); assertNull(it.nextNag) }
    }

    /** Включили у висящего: не сразу, а через выбранный срок. Перевод часов назад не глушит надолго. */
    @Test fun nagTurnedOnLaterAndClockMovedBack() {
        val start = at("2027-01-01T09:00:00")
        ring(reminder("2027-01-01T09:00"), start)
        val r = reminder("2027-01-01T09:00", nag = 15)
        assertFalse(ring(r, start + 60.minutes).posts.single().alert)
        assertTrue(ring(r, start + 75.minutes).posts.single().alert)
        val back = ReminderEngine.hold(r, start, zone)
        assertFalse(ring(back, start + 5.minutes).posts.single().alert)
        assertTrue(ring(back, start + 20.minutes).posts.single().alert)
    }

    @Test fun arrivalPinsBeforeDeadlineAndRings() {
        val now = at("2027-01-02T12:00:00")
        val r = reminder("2027-01-08T09:00", trigger = PlaceTrigger.ARRIVE)
        assertTrue(ReminderEngine.awaitsPlace(r, now, zone))
        assertFalse(ReminderEngine.isPinned(r, now, zone))
        val here = ReminderEngine.reachPlace(r, now, zone)
        assertNotNull(ReminderEngine.pinned(here, now, zone))
        assertTrue(ring(here, now).posts.single().alert)
        assertFalse(ReminderEngine.awaitsPlace(here, now, zone))
        assertNull(ReminderEngine.complete(here, now, zone).reminder.next)
        // Отложили: до срока отсрочки повторный приход не мешает.
        val snoozed = ReminderEngine.snooze(here, now + 60.minutes, now, zone)
        assertFalse(ReminderEngine.awaitsPlace(snoozed, now, zone))
        assertTrue(ReminderEngine.isPinned(snoozed, now + 61.minutes, zone))
    }

    @Test fun neverArrivedStillPinsOnTime() =
        assertTrue(ReminderEngine.isPinned(reminder("2027-01-08T09:00", trigger = PlaceTrigger.ARRIVE), at("2027-01-08T09:00:00"), zone))

    @Test fun repeatingWaitsOnlyOnItsDay() {
        val r = reminder("2027-01-04T18:00", trigger = PlaceTrigger.ARRIVE, rule = Recurrence.Rule(Frequency.WEEKLY))
        assertFalse(ReminderEngine.awaitsPlace(r, at("2027-01-03T12:00:00"), zone))
        assertTrue(ReminderEngine.awaitsPlace(r, at("2027-01-04T08:00:00"), zone))
    }

    @Test fun triggerWithoutPointIsDropped() {
        val r = reminder("2027-01-08T09:00", trigger = PlaceTrigger.LEAVE)
        val now = at("2027-01-02T12:00:00")
        assertNull(ReminderEngine.schedule(r.copy(place = Place("Словами")), r, now, zone).placeTrigger)
    }
}
