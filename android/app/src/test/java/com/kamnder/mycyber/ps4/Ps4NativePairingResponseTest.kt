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
            """{"ok":true,"registrationKey":"00112233445566778899aabbccddeeff","registrationKeyType":1,"rpKey":"ffeeddccbbaa99887766554433221100","serverNickname":"PS4"}""",
            console
        )
        assertEquals("console-1", record.consoleId)
        assertEquals("PS4", record.displayName)
        assertArrayEquals(
            byteArrayOf(0x00, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77,
                0x88.toByte(), 0x99.toByte(), 0xaa.toByte(), 0xbb.toByte(),
                0xcc.toByte(), 0xdd.toByte(), 0xee.toByte(), 0xff.toByte()),
            record.registrationKey
        )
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
