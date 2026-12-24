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

    @Test
    fun `app call takes its name from a later notification, once`() {
        tracker.startAppCall(null)
        assertTrue(tracker.describeAppCall(CallNote("WhatsApp", "Rina", 0)))
        assertFalse(tracker.describeAppCall(CallNote("WhatsApp", "Second caller", 0)))
        assertFalse(tracker.describeAppCall(CallNote("Messenger", "Someone else", 0)))
        assertEquals("Rina", tracker.call?.name)
    }

    @Test
    fun `unanswered SIM call does not end an app call`() {
        tracker.startAppCall(CallNote("WhatsApp", "Rina", 0))
        tracker.update(RINGING, "123")
        tracker.update(IDLE, "123")
        assertEquals("Rina", tracker.call?.name)
    }

    @Test
    fun `SIM call answered during an app call is incoming`() {
        tracker.startAppCall(CallNote("WhatsApp", "Rina", 0))
        tracker.update(RINGING, "123")
        tracker.endAppCall()
        assertTrue(tracker.update(OFFHOOK, "123"))
        assertEquals(CallTracker.Call(incoming = true, number = "123"), tracker.call)
    }
}
