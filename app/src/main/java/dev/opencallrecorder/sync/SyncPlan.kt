package dev.opencallrecorder.sync

import dev.opencallrecorder.data.Person
import dev.opencallrecorder.data.Recording
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime

enum class SyncWhen { AFTER_CALL, EVERY, AT_TIME, MANUAL }

enum class SyncCalls { ALL, SIM, INTERNET }

/** When to sync by itself, and what. */
data class SyncPlan(
    val whenTo: SyncWhen = SyncWhen.AFTER_CALL,
    val hours: Int = 6,
    val time: LocalTime = LocalTime.of(2, 0),
    val days: Set<DayOfWeek> = DayOfWeek.entries.toSet(),
    val wifiOnly: Boolean = true,
    val chargingOnly: Boolean = false,
    val batteryOk: Boolean = true,
    val calls: SyncCalls = SyncCalls.ALL,
    val onlyPeople: Boolean = false,
    val people: List<Person> = emptyList(),
    val minSeconds: Int = 0,
    /** Recordings from before this moment stay on the phone only. */
    val since: Long = 0,
) {
    fun wants(recording: Recording): Boolean =
        recording.startedAt >= since &&
            recording.durationMs >= minSeconds * 1000L &&
            when (calls) {
                SyncCalls.ALL -> true
                SyncCalls.SIM -> recording.app == null && !recording.voice
                SyncCalls.INTERNET -> recording.app != null
            } &&
            (!onlyPeople || people.any { it.isOnCall(recording.number, recording.name) })

    /** Oldest first, so that an interrupted sync goes on where it stopped. */
    fun waiting(recordings: List<Recording>) = recordings.filter { it.syncedAt == null && wants(it) }.sortedBy { it.startedAt }

    /** How long to wait for the next automatic sync, in ms, or null if there is none. */
    fun delay(now: ZonedDateTime, lastRun: Long): Long? = when (whenTo) {
        SyncWhen.AFTER_CALL -> 0
        SyncWhen.EVERY -> (lastRun + hours * 3_600_000L - now.toInstant().toEpochMilli()).coerceIn(0, hours * 3_600_000L)
        SyncWhen.AT_TIME -> (0L..7L).map { now.toLocalDate().plusDays(it).atTime(time).atZone(now.zone) }
            .firstOrNull { it > now && it.dayOfWeek in days }
            ?.let { it.toInstant().toEpochMilli() - now.toInstant().toEpochMilli() }
        SyncWhen.MANUAL -> null
    }
}
