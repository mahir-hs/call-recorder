package dev.opencallrecorder.data

import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

fun call(
    id: Long = 0, name: String? = "Rina", number: String? = null, app: String? = null, note: String? = null,
    starred: Boolean = false, bookmarks: List<Bookmark> = emptyList(), syncedAt: Long? = null, seconds: Int = 60,
) = Recording(id, File("x"), id, seconds * 1000L, number, name, true, app, 1, true, null, emptyList(), note, starred, bookmarks, syncedAt)

class CallFilterTest {
    private fun CallFilter.has(recording: Recording) = fits(recording, ZoneOffset.UTC)

    @Test fun findsByPersonAppAndStar() {
        assertTrue(CallFilter(person = "Rina").has(call()))
        assertFalse(CallFilter(person = "Rina").has(call(name = "Arif")))
        assertTrue(CallFilter(person = "0171").has(call(name = null, number = "0171")))
        assertTrue(CallFilter(app = CallFilter.SIM).has(call()))
        assertFalse(CallFilter(app = CallFilter.SIM).has(call(app = "")))
        assertTrue(CallFilter(app = "").has(call(app = "")))
        assertFalse(CallFilter(app = "WhatsApp", starred = true).has(call(app = "WhatsApp")))
    }

    @Test fun datesIncludeBothEnds() {
        val filter = CallFilter(from = LocalDate.of(2026, 1, 2), to = LocalDate.of(2026, 1, 3))
        val day = 86_400_000L
        val second = LocalDate.of(2026, 1, 2).toEpochDay() * day
        assertFalse(filter.has(call(second - 1)))
        assertTrue(filter.has(call(second)))
        assertTrue(filter.has(call(second + 2 * day - 1)))
        assertFalse(filter.has(call(second + 2 * day)))
    }

    @Test fun searchLooksInNotesAndBookmarks() {
        assertTrue(CallFilter("rent").has(call(note = "About the Rent")))
        assertTrue(CallFilter("price").has(call(bookmarks = listOf(Bookmark(5, "Price agreed")))))
        assertTrue(CallFilter("017-11").has(call(number = "+880 1711 2")))
        assertFalse(CallFilter("zzz").has(call()))
    }

    @Test fun bookmarksSurviveSavingInOrder() {
        val saved = Bookmark.toJson(listOf(Bookmark(900, "b \"q\""), Bookmark(100, "")))
        assertEquals(listOf(Bookmark(100, ""), Bookmark(900, "b \"q\"")), Bookmark.fromJson(saved))
    }
}
