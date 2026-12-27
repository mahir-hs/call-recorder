package dev.opencallrecorder.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Which recordings to list. Everything that is set must fit. */
data class CallFilter(
    val query: String = "",
    /** A name, or the number of someone without one. */
    val person: String? = null,
    /** An app's name, [SIM], or empty for unknown apps. */
    val app: String? = null,
    val starred: Boolean = false,
    val from: LocalDate? = null,
    val to: LocalDate? = null,
) {
    val isEmpty get() = this == CallFilter()

    fun fits(recording: Recording, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val day = Instant.ofEpochMilli(recording.startedAt).atZone(zone).toLocalDate()
        return (person == null || recording.person == person) &&
            (app == null || (recording.app ?: SIM) == app) &&
            (!starred || recording.starred) &&
            (from == null || day >= from) && (to == null || day <= to) &&
            matches(recording)
    }

    private fun matches(recording: Recording): Boolean {
        val text = query.trim()
        val words = listOfNotNull(recording.name, recording.app, recording.note) + recording.bookmarks.map { it.text }
        if (text.isEmpty() || words.any { it.contains(text, ignoreCase = true) }) return true
        val digits = text.filter { it.isDigit() }
        return digits.isNotEmpty() && recording.number?.filter { it.isDigit() }?.contains(digits) == true
    }

    companion object {
        const val SIM = "SIM"
    }
}

val Recording.person: String? get() = name ?: number
