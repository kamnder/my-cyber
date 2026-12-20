package com.kamnder.mycyber.ps4

import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * First native-backed slice of the PS4 bridge.
 *
 * Discovery, local registration and the Chiaki PS4 wake packet are implemented.
 * Registration credentials remain in the Android Keystore-backed local vault.
 * Active Remote Play input and Rest Mode still require a live Remote Play session.
 */
class ChiakiPs4Bridge(
    private val discoveryTimeoutMs: Int = 2500,
    private val pairingService: Ps4PairingService? = null
) : Ps4Bridge {
    private val worker = Executors.newSingleThreadExecutor()

    override fun status(consoleId: String): Ps4BridgeStatus =
        Ps4BridgeStatus.NotImplemented

    override fun discover(callback: (Ps4OperationResult<List<Ps4Console>>) -> Unit) {
        worker.execute {
            val result = runCatching {
                parsePs4DiscoveryPayload(NativePs4Engine.nativeDiscover(discoveryTimeoutMs))
            }.getOrElse {
                Ps4OperationResult<List<Ps4Console>>(
                    Ps4OperationState.FAILED,
                    message = it.message ?: "native_discovery_unavailable"
                )
            }
            runCatching { callback(result) }
        }
    }

    override fun pair(
        console: Ps4Console,
        pin: String,
        accountIdHex: String,
        callback: (Ps4OperationResult<Ps4PairedConsole>) -> Unit
    ) {
        val service = pairingService
        if (service == null) {
            callback(notImplemented("pairing_service_not_configured"))
        } else {
            service.pair(console, accountIdHex, pin, callback)
        }
    }

    override fun wake(consoleId: String, callback: (Ps4OperationResult<Unit>) -> Unit) {
        val service = pairingService
        if (service == null) callback(notImplemented("pairing_service_not_configured"))
        else service.wake(consoleId, callback)
    }

    override fun sendKey(
        consoleId: String,
        key: Ps4RemoteKey,
        pressed: Boolean,
        callback: (Ps4OperationResult<Unit>) -> Unit
    ) = callback(notImplemented("remote_play_session_not_integrated"))

    override fun requestRestMode(
        consoleId: String,
        callback: (Ps4OperationResult<Unit>) -> Unit
    ) = callback(notImplemented("rest_mode_not_integrated"))

    fun close() {
        worker.shutdownNow()
    }

    private fun <T> notImplemented(reason: String) =
        Ps4OperationResult<T>(Ps4OperationState.NOT_IMPLEMENTED, message = reason)
}

/** Pure parser so native discovery responses can be validated without a physical console. */
internal fun parsePs4DiscoveryPayload(payload: String): Ps4OperationResult<List<Ps4Console>> {
    val root = JSONObject(payload)
    if (!root.optBoolean("ok", false)) {
        return Ps4OperationResult(
            Ps4OperationState.FAILED,
            message = root.optString("error").ifBlank { "discovery_failed" }
        )
    }

    val consolesJson = root.optJSONArray("consoles")
    val consoles = buildList {
        if (consolesJson != null) {
            for (index in 0 until consolesJson.length()) {
                val item = consolesJson.optJSONObject(index) ?: continue
                val host = item.optString("host").trim()
                if (host.isEmpty()) continue
                val hostId = item.optString("hostId").trim()
                val name = item.optString("name").trim().ifEmpty { "PlayStation 4" }
                add(
                    Ps4Console(
                        id = hostId.ifEmpty { host },
                        name = name,
                        host = host,
                        isStandby = item.optString("state").trim().equals("standby", ignoreCase = true),
                        target = item.optInt("target", 0)
                    )
                )
            }
        }
    }
    return Ps4OperationResult(Ps4OperationState.SUCCEEDED, value = consoles)
}
