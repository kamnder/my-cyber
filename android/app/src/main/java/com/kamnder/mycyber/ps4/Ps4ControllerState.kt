package com.kamnder.mycyber.ps4

/**
 * Converts MY CYBER's remote-panel actions into the DualShock 4 button bitset
 * used by the pinned Chiaki Kotlin API's ControllerState.
 *
 * This class does not send network traffic. The native adapter must pass the
 * returned full state to an active Remote Play Session.setControllerState().
 */
class Ps4ControllerState {
    private val held = linkedSetOf<Ps4RemoteKey>()

    @Synchronized
    fun press(key: Ps4RemoteKey): UInt {
        held += key
        return currentMask()
    }

    @Synchronized
    fun release(key: Ps4RemoteKey): UInt {
        held -= key
        return currentMask()
    }

    /** Call on touch cancellation, app background, timeout, disconnect and session disposal. */
    @Synchronized
    fun releaseAll(): UInt {
        held.clear()
        return 0U
    }

    @Synchronized
    fun currentMask(): UInt = held.fold(0U) { mask, key -> mask or bitFor(key) }

    private fun bitFor(key: Ps4RemoteKey): UInt = when (key) {
        Ps4RemoteKey.UP -> 1U shl 6
        Ps4RemoteKey.DOWN -> 1U shl 7
        Ps4RemoteKey.LEFT -> 1U shl 4
        Ps4RemoteKey.RIGHT -> 1U shl 5
        Ps4RemoteKey.ENTER -> 1U shl 0  // DualShock 4 Cross
        Ps4RemoteKey.BACK -> 1U shl 1   // DualShock 4 Circle
        Ps4RemoteKey.OPTIONS -> 1U shl 12
        Ps4RemoteKey.PS -> 1U shl 15
    }
}

/**
 * PS4 registration PINs are exactly eight decimal digits. Keep the value as a
 * String until the Chiaki adapter boundary so a leading zero is not lost.
 */
object Ps4PairingPin {
    fun isValid(pin: String): Boolean =
        pin.length == 8 && pin.all { it in '0'..'9' }
}
