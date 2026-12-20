package com.kamnder.mycyber.ps4

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class Ps4NativePairingResponseTest {
    private val console = Ps4Console(
        id = "console-1",
        name = "PS4 Living Room",
        host = "192.168.1.50",
        isStandby = false,
        target = 1000
    )

    @Test
    fun parsesAndValidatesNativeCredentialMaterial() {
        val record = parseNativePairingRecord(
            """{"ok":true,"registrationKey":"0123456789abcdef","registrationKeyType":1,"rpKey":"ffeeddccbbaa99887766554433221100","serverNickname":"PS4"}""",
            console
        )
        assertEquals("console-1", record.consoleId)
        assertEquals("PS4", record.displayName)
        assertArrayEquals("0123456789abcdef".toByteArray(Charsets.US_ASCII), record.registrationKey)
        assertEquals(16, record.rpKey.size)
    }

    @Test
    fun rejectsNativeFailureAndMalformedKeys() {
        assertThrows(IllegalStateException::class.java) {
            parseNativePairingRecord("""{"ok":false,"error":"registration_failed"}""", console)
        }
        assertThrows(IllegalArgumentException::class.java) {
            parseNativePairingRecord(
                """{"ok":true,"registrationKey":"short","registrationKeyType":1,"rpKey":"ffeeddccbbaa99887766554433221100"}""",
                console
            )
        }
    }
}
