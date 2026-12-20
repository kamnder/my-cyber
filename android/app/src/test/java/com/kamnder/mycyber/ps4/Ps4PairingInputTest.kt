package com.kamnder.mycyber.ps4

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class Ps4PairingInputTest {
    @Test
    fun decodesAccountIdToExactlyEightBytes() {
        val input = Ps4PairingInput.create("001122334455aAbB", "00123456")
        assertArrayEquals(
            byteArrayOf(0x00, 0x11, 0x22, 0x33, 0x44, 0x55, 0xaa.toByte(), 0xbb.toByte()),
            input.accountIdBytes
        )
        assertEquals("00123456", input.pin)
    }

    @Test
    fun rejectsWrongAccountIdLengthAndCharacters() {
        assertThrows(IllegalArgumentException::class.java) {
            Ps4PairingInput.create("001122334455", "12345678")
        }
        assertThrows(IllegalArgumentException::class.java) {
            Ps4PairingInput.create("001122334455aAqZ", "12345678")
        }
    }

    @Test
    fun rejectsPinUnlessItIsEightAsciiDigits() {
        listOf("1234567", "123456789", "1234 678", "１２３４５６７８", "1234abcd").forEach { pin ->
            assertThrows(IllegalArgumentException::class.java) {
                Ps4PairingInput.create("0011223344556677", pin)
            }
        }
    }

    @Test
    fun preservesLeadingZeroesInPin() {
        assertEquals("00001234", Ps4PairingInput.create("0011223344556677", "00001234").pin)
    }
}
