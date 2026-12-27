package dev.opencallrecorder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CallAppsTest {
    @Test fun takesNamesButNotDescriptions() {
        assertEquals("Rina Das", CallApps.nameIn(" ${0x200E.toChar()}Rina Das ", "WhatsApp"))
        assertEquals("Callum", CallApps.nameIn("Callum", "WhatsApp"))
        assertNull(CallApps.nameIn("whatsapp", "WhatsApp"))
        assertNull(CallApps.nameIn("Ongoing voice call", "WhatsApp"))
        assertNull(CallApps.nameIn("Calling…", "Messenger"))
        assertNull(CallApps.nameIn(null, "Messenger"))
    }
}
