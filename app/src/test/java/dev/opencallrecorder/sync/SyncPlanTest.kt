package dev.opencallrecorder.sync

import dev.opencallrecorder.data.Person
import dev.opencallrecorder.data.call
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SyncPlanTest {
    private val friday = ZonedDateTime.of(2026, 1, 2, 22, 0, 0, 0, ZoneOffset.UTC)
    private val hour = 3_600_000L

    @Test fun waitsForTheChosenTimeAndDay() {
        val plan = SyncPlan(SyncWhen.AT_TIME, time = LocalTime.of(23, 30))
        assertEquals(hour * 3 / 2, plan.delay(friday, 0))
        assertEquals(23 * hour, plan.copy(time = LocalTime.of(21, 0)).delay(friday, 0))
        assertEquals(73 * hour + hour / 2, plan.copy(days = setOf(DayOfWeek.MONDAY)).delay(friday, 0))
        // The time has passed today, so the same day next week.
        assertEquals(167 * hour, plan.copy(time = LocalTime.of(21, 0), days = setOf(DayOfWeek.FRIDAY)).delay(friday, 0))
        assertNull(plan.copy(days = emptySet()).delay(friday, 0))
    }

    @Test fun countsHoursFromTheLastRun() {
        val plan = SyncPlan(SyncWhen.EVERY, hours = 6)
        val now = friday.toInstant().toEpochMilli()
        assertEquals(4 * hour, plan.delay(friday, now - 2 * hour))
        assertEquals(0L, plan.delay(friday, 0))
        assertEquals(6 * hour, plan.delay(friday, now + 100 * hour)) // The clock was set back.
        assertNull(SyncPlan(SyncWhen.MANUAL).delay(friday, 0))
    }

    @Test fun picksWhatToSync() {
        val rina = call(5)
        val all = listOf(call(9, name = "Arif", app = "WhatsApp"), rina, call(7, syncedAt = 1), call(3, seconds = 4))
        fun ids(plan: SyncPlan) = plan.waiting(all).map { it.id }
        assertEquals(listOf(3L, 5L, 9L), ids(SyncPlan()))
        assertEquals(listOf(5L, 9L), ids(SyncPlan(minSeconds = 10)))
        assertEquals(listOf(9L), ids(SyncPlan(calls = SyncCalls.INTERNET)))
        assertEquals(listOf(9L), ids(SyncPlan(since = 6)))
        assertEquals(listOf(5L), ids(SyncPlan(onlyPeople = true, minSeconds = 10, people = listOf(Person("Rina", emptyList())))))
    }
}
