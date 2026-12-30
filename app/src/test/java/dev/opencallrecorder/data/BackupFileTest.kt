package dev.opencallrecorder.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupFileTest {
    private fun sound(text: String) = File.createTempFile("sound", ".m4a").apply {
        deleteOnExit()
        writeText(text)
    }

    private fun backup(vararg recordings: Recording) = ByteArrayOutputStream().also { BackupFile.write(it, recordings.toList()) }.toByteArray()

    private fun read(backup: ByteArray) = buildList {
        BackupFile.read(ByteArrayInputStream(backup)) { recording, sound -> add(recording to String(sound.readBytes())) }
    }

    @Test fun keepsEverythingAboutARecording() {
        val call = call(id = 5, note = "Rent", number = "+880", app = "WhatsApp", starred = true, bookmarks = listOf(Bookmark(1200, "Price")), syncedAt = 9)
            .copy(file = sound("one"), name = "About the rent", bars = listOf(0, 128, 255))
        val voice = call(id = 6, name = null).copy(file = sound("two"), voice = true)
        val back = read(backup(call, voice))
        assertEquals(listOf("one", "two"), back.map { it.second })
        // The cloud of this phone may not be the cloud of the next.
        assertEquals(call.copy(file = File("5.m4a"), syncedAt = null), back[0].first)
        assertEquals(voice.copy(file = File("6.m4a")), back[1].first)
    }

    @Test fun sameNameAndTimeDoNotCollide() {
        val back = read(backup(call(id = 1).copy(file = sound("a")), call(id = 2).copy(file = sound("b"))))
        assertEquals(listOf(1L to "a", 2L to "b"), back.map { it.first.id to it.second })
    }

    @Test fun leavesOutADeletedRecording() {
        assertEquals(emptyList<Any>(), read(backup(call())))
    }

    @Test fun refusesOtherFiles() {
        assertThrows(NotABackup::class.java) { read("not a zip".toByteArray()) }
        val other = ByteArrayOutputStream()
        ZipOutputStream(other).use { it.putNextEntry(ZipEntry("photo.jpg")) }
        assertThrows(NotABackup::class.java) { read(other.toByteArray()) }
    }

    @Test fun noticesAFileThatWasCutOff() {
        val whole = backup(call().copy(file = sound("x".repeat(5000))))
        assertThrows(java.io.IOException::class.java) { read(whole.copyOf(whole.size / 2)) }
    }
}
