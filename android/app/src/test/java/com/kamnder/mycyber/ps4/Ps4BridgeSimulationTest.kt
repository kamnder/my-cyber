package com.kamnder.mycyber.ps4

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Test-only deterministic PS4 transport. It never opens sockets or loads Chiaki JNI. */
private class FakePs4Bridge : Ps4Bridge {
    var poweredOn = false
        private set
    var connected = false
        private set
    val sentKeys = mutableListOf<Pair<Ps4RemoteKey, Boolean>>()
    var releasedKeysOnDisconnect = false
        private set

    override fun status(consoleId: String): Ps4BridgeStatus = when {
        connected -> Ps4BridgeStatus.Awake
        poweredOn -> Ps4BridgeStatus.Offline
        else -> Ps4BridgeStatus.Standby
    }

    override fun discover(callback: (Ps4OperationResult<List<Ps4Console>>) -> Unit) =
        callback(Ps4OperationResult(Ps4OperationState.SUCCEEDED, listOf(Ps4Console("sim-ps4", "Simulated PS4", "127.0.0.1", !poweredOn))))

    override fun pair(console: Ps4Console, pin: String, accountIdHex: String, callback: (Ps4OperationResult<Ps4PairedConsole>) -> Unit) =
        callback(Ps4OperationResult(Ps4OperationState.SUCCEEDED, Ps4PairedConsole(console.id, console.name)))

    override fun wake(consoleId: String, callback: (Ps4OperationResult<Unit>) -> Unit) {
        poweredOn = true
        callback(Ps4OperationResult(Ps4OperationState.SUCCEEDED, Unit, "simulated_wake_packet_accepted_not_hardware_verified"))
    }

    fun connect() {
        check(poweredOn) { "cannot connect while simulated console is in standby" }
        connected = true
    }

    override fun sendKey(consoleId: String, key: Ps4RemoteKey, pressed: Boolean, callback: (Ps4OperationResult<Unit>) -> Unit) {
        if (!connected) {
            callback(Ps4OperationResult(Ps4OperationState.FAILED, message = "remote_play_not_connected"))
            return
        }
        sentKeys += key to pressed
        callback(Ps4OperationResult(Ps4OperationState.SUCCEEDED, Unit))
    }

    override fun requestRestMode(consoleId: String, callback: (Ps4OperationResult<Unit>) -> Unit) {
        if (!connected) {
            callback(Ps4OperationResult(Ps4OperationState.FAILED, message = "remote_play_not_connected"))
            return
        }
        connected = false
        poweredOn = false
        releasedKeysOnDisconnect = true
        callback(Ps4OperationResult(Ps4OperationState.SUCCEEDED, Unit, "simulated_rest_mode_request_accepted_not_hardware_verified"))
    }

    fun disconnect() {
        connected = false
        releasedKeysOnDisconnect = true
    }
}

class Ps4BridgeSimulationTest {
    @Test
    fun wakeThenConnectThenTapAndRestModeFollowsRequiredOrder() {
        val bridge = FakePs4Bridge()
        var wakeState = Ps4OperationState.UNKNOWN
        bridge.wake("sim-ps4") { wakeState = it.state }
        assertEquals(Ps4OperationState.SUCCEEDED, wakeState)
        assertEquals(Ps4BridgeStatus.Offline, bridge.status("sim-ps4"))

        bridge.connect()
        assertEquals(Ps4BridgeStatus.Awake, bridge.status("sim-ps4"))
        var keyState = Ps4OperationState.UNKNOWN
        bridge.sendKey("sim-ps4", Ps4RemoteKey.ENTER, true) { keyState = it.state }
        bridge.sendKey("sim-ps4", Ps4RemoteKey.ENTER, false) { keyState = it.state }
        assertEquals(Ps4OperationState.SUCCEEDED, keyState)
        assertEquals(listOf(Ps4RemoteKey.ENTER to true, Ps4RemoteKey.ENTER to false), bridge.sentKeys)

        var restState = Ps4OperationState.UNKNOWN
        bridge.requestRestMode("sim-ps4") { restState = it.state }
        assertEquals(Ps4OperationState.SUCCEEDED, restState)
        assertEquals(Ps4BridgeStatus.Standby, bridge.status("sim-ps4"))
        assertTrue(bridge.releasedKeysOnDisconnect)
    }

    @Test
    fun rejectsControllerInputAndRestModeUntilConnectedEvent() {
        val bridge = FakePs4Bridge()
        var keyState = Ps4OperationState.UNKNOWN
        bridge.sendKey("sim-ps4", Ps4RemoteKey.UP, true) { keyState = it.state }
        assertEquals(Ps4OperationState.FAILED, keyState)

        var restState = Ps4OperationState.UNKNOWN
        bridge.requestRestMode("sim-ps4") { restState = it.state }
        assertEquals(Ps4OperationState.FAILED, restState)
    }

    @Test
    fun disconnectReleasesAllHeldInputState() {
        val bridge = FakePs4Bridge()
        bridge.wake("sim-ps4") {}
        bridge.connect()
        bridge.sendKey("sim-ps4", Ps4RemoteKey.LEFT, true) {}
        bridge.disconnect()
        assertTrue(bridge.releasedKeysOnDisconnect)
        var state = Ps4OperationState.UNKNOWN
        bridge.sendKey("sim-ps4", Ps4RemoteKey.LEFT, false) { state = it.state }
        assertEquals(Ps4OperationState.FAILED, state)
    }
}
