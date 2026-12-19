package com.kamnder.mycyber.ps4

/**
 * Contract for the future phone-local PS4 transport.
 *
 * This interface intentionally has no command methods yet: registration and
 * command delivery have not passed the unrooted Android feasibility gate.
 */
interface Ps4Bridge {
    fun status(): Ps4BridgeStatus
}

sealed interface Ps4BridgeStatus {
    data object NotImplemented : Ps4BridgeStatus
    data object NotPaired : Ps4BridgeStatus
    data object Offline : Ps4BridgeStatus
    data object Connecting : Ps4BridgeStatus
    data object Awake : Ps4BridgeStatus
    data object Standby : Ps4BridgeStatus
    data class Error(val reason: String) : Ps4BridgeStatus
}

/** Safe placeholder: never claims a console is paired or reachable. */
class UnavailablePs4Bridge : Ps4Bridge {
    override fun status(): Ps4BridgeStatus = Ps4BridgeStatus.NotImplemented
}
