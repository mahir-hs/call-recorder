package dev.opencallrecorder

import dev.opencallrecorder.CallTracker.State.IDLE
import dev.opencallrecorder.CallTracker.State.OFFHOOK
import dev.opencallrecorder.CallTracker.State.RINGING
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallTrackerTest {
    private val tracker = CallTracker()

    @Test
    fun `answered call is incoming and keeps the ringing number`() {
        assertFalse(tracker.update(RINGING, null))
        assertFalse(tracker.update(RINGING, "123"))
        assertTrue(tracker.update(OFFHOOK, null))
        assertEquals(CallTracker.Call(incoming = true, number = "123"), tracker.call)
    }

    @Test
    fun `dialled call is outgoing and starts once`() {
        assertTrue(tracker.update(OFFHOOK, null))
        assertFalse(tracker.update(OFFHOOK, "456"))
        assertEquals(CallTracker.Call(incoming = false, number = "456"), tracker.call)
    }

    @Test
    fun `second caller does not start or rename the call`() {
        tracker.update(OFFHOOK, "456")
        assertFalse(tracker.update(RINGING, "789"))
        assertFalse(tracker.update(OFFHOOK, "789"))
        assertEquals("456", tracker.call?.number)
    }

    @Test
    fun `resumed call is not started twice`() {
        tracker.resume(CallTracker.Call(incoming = true, number = "123"))
        assertFalse(tracker.update(OFFHOOK, "123"))
        assertEquals(CallTracker.Call(incoming = true, number = "123"), tracker.call)
    }

    @Test
    fun `missed call leaves nothing behind`() {
        tracker.update(RINGING, "123")
        tracker.update(IDLE, "123")
        assertNull(tracker.call)
        tracker.update(OFFHOOK, null)
        assertEquals(CallTracker.Call(incoming = false, number = null), tracker.call)
    }
}
