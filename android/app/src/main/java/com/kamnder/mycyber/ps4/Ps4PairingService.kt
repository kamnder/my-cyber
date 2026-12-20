package com.kamnder.mycyber.ps4

import org.json.JSONObject
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Executes the local Chiaki registration flow and persists returned credentials
 * only in the Android Keystore-backed vault. Never forward this response to Firebase.
 */
class Ps4PairingService(
    private val vault: Ps4CredentialVault,
    private val worker: ExecutorService = Executors.newSingleThreadExecutor()
) {
    fun pair(
        console: Ps4Console,
        accountIdHex: String,
        pin: String,
        callback: (Ps4OperationResult<Ps4PairedConsole>) -> Unit
    ) {
        worker.execute {
            val result = runCatching {
                require(console.host.isNotBlank()) { "console_host_required" }
                require(console.target in SUPPORTED_PS4_TARGETS) { "unsupported_ps4_system_version" }
                val input = Ps4PairingInput.create(accountIdHex, pin)
                val payload = try {
                    NativePs4Engine.nativePair(console.host, console.target, input.accountIdBytes, input.pin)
                } finally {
                    input.accountIdBytes.fill(0)
                }
                val record = parseNativePairingRecord(payload, console)
                vault.save(record)
                Ps4OperationResult(
                    Ps4OperationState.SUCCEEDED,
                    value = Ps4PairedConsole(console.id, record.displayName)
                )
            }.getOrElse {
                Ps4OperationResult<Ps4PairedConsole>(
                    Ps4OperationState.FAILED,
                    message = it.message?.takeIf { message -> message.matches(Regex("^[a-z0-9_]+$")) }
                        ?: "ps4_pairing_failed"
                )
            }
            runCatching { callback(result) }
        }
    }

    fun wake(
        consoleId: String,
        callback: (Ps4OperationResult<Unit>) -> Unit
    ) {
        worker.execute {
            val result = runCatching {
                val record = requireNotNull(vault.load(consoleId)) { "ps4_console_not_paired" }
                val credential = record.registrationKey.toString(Charsets.US_ASCII).trimEnd('\u0000')
                require(credential.isNotBlank() && credential.length <= 16 &&
                    credential.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
                    "ps4_wake_credential_invalid"
                }
                parseNativeWakeResponse(NativePs4Engine.nativeWake(record.host, credential))
            }.getOrElse {
                Ps4OperationResult<Unit>(
                    Ps4OperationState.FAILED,
                    message = it.message?.takeIf { message -> message.matches(Regex("^[a-z0-9_]+$")) }
                        ?: "ps4_wake_failed"
                )
            }
            runCatching { callback(result) }
        }
    }

    /** Loads locally decrypted registration material for the native session only. */
    fun loadCredentials(consoleId: String): Ps4RegistrationRecord? = vault.load(consoleId)

    fun close() {
        worker.shutdownNow()
    }

    companion object {
        private val SUPPORTED_PS4_TARGETS = setOf(800, 900, 1000)
    }
}

/**
 * A successful Chiaki wake result confirms that the wake packet was sent successfully.
 * It does not prove that the physical PS4 has completed waking; discovery/session state
 * must confirm that separately.
 */
internal fun parseNativeWakeResponse(payload: String): Ps4OperationResult<Unit> {
    val root = JSONObject(payload)
    check(root.optBoolean("ok", false)) {
        root.optString("error").ifBlank { "ps4_wake_failed" }
    }
    return Ps4OperationResult(
        Ps4OperationState.SUCCEEDED,
        value = Unit,
        message = "wake_packet_sent_console_state_unconfirmed"
    )
}

/** Converts native registration output into a validated local-only credential record. */
internal fun parseNativePairingRecord(payload: String, console: Ps4Console): Ps4RegistrationRecord {
    val root = JSONObject(payload)
    check(root.optBoolean("ok", false)) {
        root.optString("error").ifBlank { "ps4_registration_failed" }
    }
    val registrationCredential = root.getString("registrationKey")
    require(registrationCredential.isNotBlank() && registrationCredential.length <= 16 &&
        registrationCredential.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
        "registration_credential_format_invalid"
    }
    val registrationKey = registrationCredential.toByteArray(Charsets.US_ASCII)
    val rpKey = decodeHexKey(root.getString("rpKey"))
    val keyType = root.getInt("registrationKeyType")
    check(keyType >= 0) { "registration_key_type_invalid" }
    return Ps4RegistrationRecord(
        consoleId = console.id,
        host = console.host,
        displayName = root.optString("serverNickname")
            .trim().ifEmpty { console.name.ifBlank { "PlayStation 4" } },
        registrationKey = registrationKey,
        registrationKeyType = keyType,
        rpKey = rpKey
    )
}

private fun decodeHexKey(value: String): ByteArray {
    require(value.length == 32 && value.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
        "registration_key_format_invalid"
    }
    return ByteArray(16) { index ->
        value.substring(index * 2, index * 2 + 2).toInt(16).toByte()
    }
}
