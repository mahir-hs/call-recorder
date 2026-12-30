package dev.opencallrecorder.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Which recordings to list. Everything that is set must fit. */
data class CallFilter(
    val query: String = "",
    /** An app's name, [SIM], [VOICE], or empty for unknown apps. */
    val app: String? = null,
    val starred: Boolean = false,
    val from: LocalDate? = null,
    val to: LocalDate? = null,
) {
    val isEmpty get() = this == CallFilter()

    fun fits(recording: Recording, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val day = Instant.ofEpochMilli(recording.startedAt).atZone(zone).toLocalDate()
        return (app == null || recording.madeWith == app) &&
            (!starred || recording.starred) &&
            (from == null || day >= from) && (to == null || day <= to) &&
            matches(recording)
    }

    private fun matches(recording: Recording): Boolean {
        val text = query.trim()
        val words = listOfNotNull(recording.name, recording.caller, recording.app, recording.note) + recording.bookmarks.map { it.text }
        if (text.isEmpty() || words.any { it.contains(text, ignoreCase = true) }) return true
        val digits = text.filter { it.isDigit() }
        return digits.isNotEmpty() && recording.number?.filter { it.isDigit() }?.contains(digits) == true
    }

    companion object {
        const val SIM = "SIM"
        const val VOICE = "VOICE"
    }
}

/** What to filter by: an app's name, [CallFilter.SIM], [CallFilter.VOICE], or empty for unknown apps. */
val Recording.madeWith: String get() = if (voice) CallFilter.VOICE else app ?: CallFilter.SIM

/** Who the call was with: a name, or the number of someone without one. Null if nobody knows. */
val Recording.person: String? get() = if (voice) null else caller ?: number ?: name

/** With seconds, so that two recordings never share a name. */
val Recording.fileName: String
    get() = PhoneFolder.fileName(name ?: number ?: if (voice) "Voice recording" else app?.ifEmpty { null } ?: "Call", startedAt, "yyyy-MM-dd HH-mm-ss")
