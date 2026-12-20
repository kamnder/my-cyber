package com.kamnder.mycyber.ps4

import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Native Chiaki bridge. Controller operations use a media-disabled Remote Play
 * session and are acknowledged only after the Connected event and native API call.
 */
class ChiakiPs4Bridge(
    private val discoveryTimeoutMs: Int = 2500,
    private val pairingService: Ps4PairingService? = null
) : Ps4Bridge {
    private val worker = Executors.newSingleThreadExecutor()
    private val remoteWorker = Executors.newSingleThreadExecutor()
    private val controllerState = Ps4ControllerState()

    @Volatile
    private var activeConsoleId: String? = null

    override fun status(consoleId: String): Ps4BridgeStatus {
        if (activeConsoleId == consoleId) {
            return if (NativePs4Engine.nativeSessionConnected()) {
                Ps4BridgeStatus.Awake
            } else {
                Ps4BridgeStatus.Connecting
            }
        }
        val record = runCatching { pairingService?.loadCredentials(consoleId) }.getOrNull()
        if (record == null) return Ps4BridgeStatus.NotPaired
        record.registrationKey.fill(0)
        record.rpKey.fill(0)
        return Ps4BridgeStatus.Offline
    }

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
    ) {
        remoteWorker.execute {
            val result = runCatching {
                ensureConnected(consoleId)
                val mask = if (pressed) controllerState.press(key) else controllerState.release(key)
                check(NativePs4Engine.nativeSendControllerMask(mask.toInt())) {
                    "ps4_controller_input_rejected"
                }
                Ps4OperationResult(Ps4OperationState.SUCCEEDED, Unit)
            }.getOrElse {
                stopNativeSession()
                Ps4OperationResult<Unit>(
                    Ps4OperationState.FAILED,
                    message = it.message?.takeIf { message -> message.matches(Regex("^[a-z0-9_]+$")) }
                        ?: "ps4_remote_play_failed"
                )
            }
            runCatching { callback(result) }
        }
    }

    override fun requestRestMode(
        consoleId: String,
        callback: (Ps4OperationResult<Unit>) -> Unit
    ) {
        remoteWorker.execute {
            val result = runCatching {
                ensureConnected(consoleId)
                check(NativePs4Engine.nativeRequestRestMode()) { "ps4_rest_mode_request_rejected" }
                stopNativeSession()
                Ps4OperationResult(
                    Ps4OperationState.SUCCEEDED,
                    Unit,
                    "rest_mode_request_accepted_console_standby_unconfirmed"
                )
            }.getOrElse {
                stopNativeSession()
                Ps4OperationResult<Unit>(
                    Ps4OperationState.FAILED,
                    message = it.message?.takeIf { message -> message.matches(Regex("^[a-z0-9_]+$")) }
                        ?: "ps4_rest_mode_failed"
                )
            }
            runCatching { callback(result) }
        }
    }

    /** Release every held key when the Android host loses foreground focus. */
    fun releaseControlsOnBackground() {
        remoteWorker.execute {
            val releasedMask = controllerState.releaseAll()
            if (activeConsoleId != null && NativePs4Engine.nativeSessionConnected()) {
                runCatching { NativePs4Engine.nativeSendControllerMask(releasedMask.toInt()) }
            }
        }
    }

    /** Stop transport and release held keys when the Android host is shutting down. */
    fun close() {
        remoteWorker.execute { stopNativeSession() }
        remoteWorker.shutdown()
        worker.shutdownNow()
    }

    private fun ensureConnected(consoleId: String) {
        if (activeConsoleId == consoleId && NativePs4Engine.nativeSessionConnected()) return
        stopNativeSession()

        val service = requireNotNull(pairingService) { "pairing_service_not_configured" }
        val record = requireNotNull(service.loadCredentials(consoleId)) { "ps4_console_not_paired" }
        val registrationKey = record.registrationKey.copyOf()
        val rpKey = record.rpKey.copyOf()
        try {
            check(NativePs4Engine.nativeStartControlSession(record.host, registrationKey, rpKey)) {
                "ps4_remote_play_start_rejected"
            }
            activeConsoleId = consoleId
        } finally {
            registrationKey.fill(0)
            rpKey.fill(0)
            record.registrationKey.fill(0)
            record.rpKey.fill(0)
        }

        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(25)
        while (System.nanoTime() < deadline) {
            if (NativePs4Engine.nativeSessionConnected()) return
            Thread.sleep(200)
        }
        stopNativeSession()
        error("ps4_remote_play_connection_timeout")
    }

    private fun stopNativeSession() {
        controllerState.releaseAll()
        if (activeConsoleId != null) {
            runCatching { NativePs4Engine.nativeStopControlSession() }
        }
        activeConsoleId = null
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
