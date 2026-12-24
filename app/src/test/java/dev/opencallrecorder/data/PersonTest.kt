package dev.opencallrecorder.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonTest {
    private val rina = Person("Rina Das", listOf("+880 1712-345678"))

    @Test
    fun `matches a number with or without the country code`() {
        assertTrue(rina.isOnCall("01712345678", null))
        assertFalse(rina.isOnCall("01712345679", null))
    }

    @Test
    fun `short numbers must match exactly`() {
        val service = Person("Service", listOf("121"))
        assertTrue(service.isOnCall("121", null))
        assertFalse(service.isOnCall("01712000121", null))
    }

    @Test
    fun `matches the name an app gives`() {
        val directionMark = Char(0x200E)
        assertTrue(rina.isOnCall(null, directionMark + "rina das "))
        assertTrue(rina.isOnCall(null, "+880 1712-345678"))
        assertFalse(rina.isOnCall(null, "Rina"))
    }

    @Test
    fun `an unknown caller matches nobody`() = assertFalse(rina.isOnCall(null, null))
}
