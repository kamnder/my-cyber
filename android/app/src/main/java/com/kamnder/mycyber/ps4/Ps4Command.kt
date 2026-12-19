package com.kamnder.mycyber.ps4

/**
 * The supported first-phase key vocabulary, documented for the UI contract.
 * This is a model only; no key can be transmitted by this version.
 */
enum class Ps4RemoteKey {
    UP, DOWN, LEFT, RIGHT, ENTER, BACK, OPTIONS, PS
}

enum class Ps4PowerAction {
    WAKE, STANDBY
}

enum class Ps4CommandState {
    NOT_AVAILABLE, PENDING, EXECUTED, FAILED, UNKNOWN
}

data class Ps4CommandResult(
    val commandId: String,
    val state: Ps4CommandState,
    val message: String? = null
)
