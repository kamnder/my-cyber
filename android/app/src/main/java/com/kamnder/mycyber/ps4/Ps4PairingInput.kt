package com.kamnder.mycyber.ps4

/**
 * Validated, short-lived input for Chiaki's local PS4 registration flow.
 *
 * Account IDs are accepted as 16 hexadecimal characters and decoded to the exact
 * eight bytes required by Chiaki. PIN remains a String until native invocation so
 * leading zeroes are preserved during validation and never written to logs/storage.
 */
data class Ps4PairingInput private constructor(
    val accountIdBytes: ByteArray,
    val pin: String
) {
    companion object {
        private val ACCOUNT_ID_PATTERN = Regex("^[0-9a-fA-F]{16}$")
        private val PIN_PATTERN = Regex("^[0-9]{8}$")

        fun create(accountIdHex: String, pin: String): Ps4PairingInput {
            require(ACCOUNT_ID_PATTERN.matches(accountIdHex)) {
                "psn_account_id_must_be_16_hex_characters"
            }
            require(PIN_PATTERN.matches(pin)) {
                "ps4_pin_must_be_exactly_8_ascii_digits"
            }
            val bytes = ByteArray(8) { index ->
                accountIdHex.substring(index * 2, index * 2 + 2).toInt(16).toByte()
            }
            return Ps4PairingInput(bytes, pin)
        }
    }
}
