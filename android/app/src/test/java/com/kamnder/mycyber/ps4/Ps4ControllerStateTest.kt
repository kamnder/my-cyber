package com.kamnder.mycyber.ps4

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Ps4ControllerStateTest {
    @Test
    fun everyRemoteKeyMatchesPinnedChiakiControllerStateBit() {
        val expected = linkedMapOf(
            Ps4RemoteKey.ENTER to (1U shl 0),   // BUTTON_CROSS
            Ps4RemoteKey.BACK to (1U shl 1),    // BUTTON_MOON / Circle
            Ps4RemoteKey.LEFT to (1U shl 4),    // BUTTON_DPAD_LEFT
            Ps4RemoteKey.RIGHT to (1U shl 5),   // BUTTON_DPAD_RIGHT
            Ps4RemoteKey.UP to (1U shl 6),      // BUTTON_DPAD_UP
            Ps4RemoteKey.DOWN to (1U shl 7),    // BUTTON_DPAD_DOWN
            Ps4RemoteKey.OPTIONS to (1U shl 12),// BUTTON_OPTIONS
            Ps4RemoteKey.PS to (1U shl 15)      // BUTTON_PS
        )

        expected.forEach { (key, mask) ->
            val state = Ps4ControllerState()
            assertEquals("wrong bit for $key", mask, state.press(key))
            assertEquals("release failed for $key", 0U, state.release(key))
        }
    }

    @Test
    fun multipleHeldKeysComposeAndReleaseIndependently() {
        val state = Ps4ControllerState()
        val upAndCross = (1U shl 6) or (1U shl 0)

        assertEquals(1U shl 6, state.press(Ps4RemoteKey.UP))
        assertEquals(upAndCross, state.press(Ps4RemoteKey.ENTER))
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
