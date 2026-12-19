package com.kamnder.mycyber.ps4

import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * First native-backed slice of the PS4 bridge.
 *
 * Discovery runs off the caller thread. Pairing, wake, controller input and Rest Mode
 * deliberately remain unavailable until their complete Chiaki flows are implemented.
 */
class ChiakiPs4Bridge(
    private val discoveryTimeoutMs: Int = 2500
) : Ps4Bridge {
    private val worker = Executors.newSingleThreadExecutor()

    override fun status(consoleId: String): Ps4BridgeStatus =
        Ps4BridgeStatus.NotImplemented

    override fun discover(callback: (Ps4OperationResult<List<Ps4Console>>) -> Unit) {
        worker.execute {
            val result = runCatching {
                val payload = JSONObject(NativePs4Engine.nativeDiscover(discoveryTimeoutMs))
                if (!payload.optBoolean("ok", false)) {
                    Ps4OperationResult<List<Ps4Console>>(
                        Ps4OperationState.FAILED,
                        message = payload.optString("error", "discovery_failed")
                    )
                } else {
                    val consolesJson = payload.optJSONArray("consoles")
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
                                        isStandby = item.optString("state") == "STANDBY"
                                    )
                                )
                            }
                        }
                    }
                    Ps4OperationResult(Ps4OperationState.SUCCEEDED, value = consoles)
                }
            }.getOrElse {
                Ps4OperationResult<List<Ps4Console>>(
                    Ps4OperationState.FAILED,
                    message = it.message ?: "native_discovery_unavailable"
                )
            }
            callback(result)
        }
    }

    override fun pair(
        console: Ps4Console,
        pin: String,
        callback: (Ps4OperationResult<Ps4PairedConsole>) -> Unit
    ) = callback(notImplemented("pairing_not_integrated"))

    override fun wake(consoleId: String, callback: (Ps4OperationResult<Unit>) -> Unit) =
        callback(notImplemented("wake_not_integrated"))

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
