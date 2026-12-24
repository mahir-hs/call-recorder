package dev.opencallrecorder.data

import android.content.Context
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.PhoneLookup

/** Looks up who a call was with. Returns null when the permission was not given. */
object CallInfo {
    fun contactName(context: Context, number: String): String? = runCatching {
        val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        context.contentResolver.query(uri, arrayOf(PhoneLookup.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()

    /** Everyone in the contacts with a phone number, by name. */
    fun people(context: Context): List<Person> = runCatching {
        context.contentResolver.query(
            Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null,
        )?.use { rows ->
            val numbers = sortedMapOf<String, MutableSet<String>>(String.CASE_INSENSITIVE_ORDER)
            while (rows.moveToNext()) {
                val name = rows.getString(0)?.takeIf(String::isNotBlank) ?: continue
                val number = rows.getString(1) ?: continue
                numbers.getOrPut(name) { mutableSetOf() }.add(number)
            }
            numbers.map { (name, all) -> Person(name, all.toList()) }
        }
    }.getOrNull().orEmpty()

    /**
     * Some phones leave the number out of the call broadcast, but it is in the call log afterwards.
     * Naming the wrong person is worse than naming nobody, so only an entry that must be this call counts:
     * the right direction, about the right time, and later than [previousStart], when the last recording began.
     */
    fun numberFromCallLog(context: Context, startedAt: Long, incoming: Boolean, previousStart: Long): String? = runCatching {
        // An incoming call is logged from when it began to ring, before we started recording.
        val earliest = maxOf(startedAt - if (incoming) 90_000 else 5_000, previousStart + 1)
        val type = if (incoming) CallLog.Calls.INCOMING_TYPE else CallLog.Calls.OUTGOING_TYPE
        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls.NUMBER),
            "${CallLog.Calls.DATE} BETWEEN ? AND ? AND ${CallLog.Calls.TYPE} = ?",
            arrayOf(earliest.toString(), (startedAt + 5_000).toString(), type.toString()),
            "${CallLog.Calls.DATE} DESC",
        )?.use { if (it.moveToFirst()) it.getString(0)?.takeIf(String::isNotBlank) else null }
    }.getOrNull()
}
