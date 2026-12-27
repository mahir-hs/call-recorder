package dev.opencallrecorder.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    @Test fun comparesNumbersNotLetters() {
        assertTrue(Updates.isNewer("0.10.0", "0.9.3"))
        assertTrue(Updates.isNewer("1.0", "0.9.3"))
        assertTrue(Updates.isNewer("0.4.1", "0.4"))
        assertFalse(Updates.isNewer("0.4.0", "0.4.0"))
        assertFalse(Updates.isNewer("0.3.9", "0.4.0"))
    }

    @Test fun readsARelease() {
        val release = Updates.parse(
            """{"tag_name":"v0.5.0","body":"New","assets":[
                {"name":"SHA256SUMS.txt","browser_download_url":"s"},{"name":"open-call-recorder.apk","browser_download_url":"a"}]}""",
        )
        assertEquals(Release("0.5.0", "New", "a", "s"), release)
    }
}
