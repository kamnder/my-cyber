package com.kamnder.mycyber.ps4

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Test

class Ps4WakeAcknowledgementTest {
    @Test
    fun successfulNativeWakeOnlyConfirmsPacketSend() {
        val result = parseNativeWakeResponse("""{"ok":true}""")

        assertEquals(Ps4OperationState.SUCCEEDED, result.state)
        assertEquals("wake_packet_sent_console_state_unconfirmed", result.message)
        assertNotNull(result.value)
    }

    @Test
    fun failedNativeWakeDoesNotBecomeSuccess() {
        val error = assertThrows(IllegalStateException::class.java) {
            parseNativeWakeResponse("""{"ok":false,"error":"wake_send_failed"}""")
        }

        assertEquals("wake_send_failed", error.message)
    }
}
