package com.kamnder.mycyber.ps4

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Ps4ControllerStateTest {
    @Test
    fun pressAndReleaseMapToDualShockBits() {
        val state = Ps4ControllerState()
        assertEquals(1U shl 6, state.press(Ps4RemoteKey.UP))
        assertEquals((1U shl 6) or (1U shl 0), state.press(Ps4RemoteKey.ENTER))
        assertEquals(1U shl 0, state.release(Ps4RemoteKey.UP))
        assertEquals(0U, state.release(Ps4RemoteKey.ENTER))
    }

    @Test
    fun repeatedPressIsIdempotentAndReleaseAllClearsHeldKeys() {
        val state = Ps4ControllerState()
        state.press(Ps4RemoteKey.LEFT)
        assertEquals(1U shl 4, state.press(Ps4RemoteKey.LEFT))
        state.press(Ps4RemoteKey.RIGHT)
        assertEquals(0U, state.releaseAll())
        assertEquals(0U, state.currentMask())
    }

    @Test
    fun pairingPinMustBeEightAsciiDigitsAndPreserveLeadingZeroes() {
        assertTrue(Ps4PairingPin.isValid("00012345"))
        assertFalse(Ps4PairingPin.isValid("1234567"))
        assertFalse(Ps4PairingPin.isValid("123456789"))
        assertFalse(Ps4PairingPin.isValid("1234 678"))
        assertFalse(Ps4PairingPin.isValid("١٢٣٤٥٦٧٨"))
    }
}
