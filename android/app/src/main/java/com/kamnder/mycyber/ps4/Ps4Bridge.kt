package com.kamnder.mycyber.ps4

/**
 * First-party MY CYBER PS4 transport contract.
 *
 * The Android adapter implements bounded discovery, local Chiaki registration and
 * the PS4 wake packet when its Android Keystore-backed pairing service is configured.
 * Controller input and Rest Mode require an active Remote Play session. Never infer
 * success from a queued command or a packet send alone.
 */
interface Ps4Bridge {
    fun status(consoleId: String): Ps4BridgeStatus

    fun discover(callback: (Ps4OperationResult<List<Ps4Console>>) -> Unit)

    fun pair(
        console: Ps4Console,
        pin: String,
        accountIdHex: String,
        callback: (Ps4OperationResult<Ps4PairedConsole>) -> Unit
    )

    fun wake(consoleId: String, callback: (Ps4OperationResult<Unit>) -> Unit)

    /**
     * Controller input is transported inside an active Remote Play session, not as a
     * standalone LAN key packet. Every press must have a matching release; the native
     * adapter must release held keys on backgrounding, timeout, disconnect and disposal.
     */
    fun sendKey(
        consoleId: String,
        key: Ps4RemoteKey,
        pressed: Boolean,
        callback: (Ps4OperationResult<Unit>) -> Unit
    )

    /**
     * Chiaki's implementation may establish a short background Remote Play session,
     * wait for ConnectedEvent, request Rest Mode, then disconnect. Success means the
     * request was accepted, not that physical standby was independently verified.
     */
    fun requestRestMode(consoleId: String, callback: (Ps4OperationResult<Unit>) -> Unit)
}

data class Ps4Console(
    val id: String,
    val name: String,
    val host: String,
    val isStandby: Boolean,
    /** ChiakiTarget enum value reported by the console; 0 means unknown. */
    val target: Int = 0
)

data class Ps4PairedConsole(
    val consoleId: String,
    val displayName: String
)

enum class Ps4OperationState {
    NOT_IMPLEMENTED, PENDING, SUCCEEDED, FAILED, UNKNOWN
}

data class Ps4OperationResult<T>(
    val state: Ps4OperationState,
    val value: T? = null,
    val message: String? = null
)

sealed interface Ps4BridgeStatus {
    data object NotImplemented : Ps4BridgeStatus
    data object NotPaired : Ps4BridgeStatus
    data object Offline : Ps4BridgeStatus
    data object Connecting : Ps4BridgeStatus
    data object Awake : Ps4BridgeStatus
    data object Standby : Ps4BridgeStatus
    data class Error(val reason: String) : Ps4BridgeStatus
}

/** Safe placeholder: every operation reports unavailable and sends no network traffic. */
class UnavailablePs4Bridge : Ps4Bridge {
    override fun status(consoleId: String): Ps4BridgeStatus = Ps4BridgeStatus.NotImplemented

    override fun discover(callback: (Ps4OperationResult<List<Ps4Console>>) -> Unit) =
        callback(unavailable())

    override fun pair(
        console: Ps4Console,
        pin: String,
        accountIdHex: String,
        callback: (Ps4OperationResult<Ps4PairedConsole>) -> Unit
    ) = callback(unavailable())

    override fun wake(consoleId: String, callback: (Ps4OperationResult<Unit>) -> Unit) =
        callback(unavailable())

    override fun sendKey(
        consoleId: String,
        key: Ps4RemoteKey,
        pressed: Boolean,
        callback: (Ps4OperationResult<Unit>) -> Unit
    ) = callback(unavailable())

    override fun requestRestMode(consoleId: String, callback: (Ps4OperationResult<Unit>) -> Unit) =
        callback(unavailable())

    private fun <T> unavailable() = Ps4OperationResult<T>(
        state = Ps4OperationState.NOT_IMPLEMENTED,
        message = "Chiaki native transport is not integrated"
    )
}
