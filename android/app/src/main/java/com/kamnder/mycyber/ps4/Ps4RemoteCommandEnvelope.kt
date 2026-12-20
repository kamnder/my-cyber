package com.kamnder.mycyber.ps4

/**
 * Cloud envelope for an immediate remote-control request.
 *
 * This contains identifiers and intent only: never console registration keys,
 * PSN account IDs, PINs, passwords, or other pairing secrets.
 */
enum class Ps4RemoteCommandType { WAKE, REST_MODE, KEY_DOWN, KEY_UP, KEY_TAP }

enum class Ps4RemoteCommandStatus { QUEUED, RUNNING, SUCCEEDED, FAILED, EXPIRED, UNKNOWN }

data class Ps4RemoteCommandEnvelope(
    val commandId: String,
    val shopId: String,
    val deviceId: String,
    val agentUid: String,
    val requestedBy: String,
    val type: Ps4RemoteCommandType,
    val key: Ps4RemoteKey? = null,
    val issuedAtMillis: Long,
    val expiresAtMillis: Long
) {
    fun validate(nowMillis: Long): String? {
        if (commandId.isBlank() || shopId.isBlank() || deviceId.isBlank() ||
            agentUid.isBlank() || requestedBy.isBlank()) return "Missing command identity."
        if (expiresAtMillis <= issuedAtMillis) return "Expiry must be after issue time."
        if (expiresAtMillis <= nowMillis) return "Command has expired."
        if (expiresAtMillis - issuedAtMillis > MAX_COMMAND_LIFETIME_MS) {
            return "Command lifetime exceeds the allowed limit."
        }
        val keyRequired = type == Ps4RemoteCommandType.KEY_DOWN || type == Ps4RemoteCommandType.KEY_UP || type == Ps4RemoteCommandType.KEY_TAP
        if (keyRequired != (key != null)) return "Controller key does not match command type."
        return null
    }

    companion object {
        const val MAX_COMMAND_LIFETIME_MS = 2 * 60 * 1000L
    }
}
