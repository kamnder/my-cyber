package com.kamnder.mycyber.ps4

/**
 * Executes claimed cloud envelopes through the first-party bridge contract.
 *
 * Store failures are surfaced to the host instead of being silently discarded. A failed
 * claim is not treated as a console failure and is never followed by a native operation.
 */
class Ps4RemoteCommandExecutor(
    private val store: FirebasePs4RemoteCommandStore,
    private val bridge: Ps4Bridge,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val onStoreError: (Exception) -> Unit = { error ->
        android.util.Log.e("MY_CYBER_PS4", "Remote command state persistence failed", error)
    }
) {
    fun execute(command: FirebasePs4RemoteCommandStore.PendingCommand) {
        val validationError = command.toEnvelope().validate(nowMillis())
        if (validationError != null) {
            finish(
                command,
                if (command.expiresAtMillis <= nowMillis()) {
                    Ps4RemoteCommandStatus.EXPIRED
                } else {
                    Ps4RemoteCommandStatus.FAILED
                },
                validationError
            )
            return
        }

        store.claim(command)
            .addOnSuccessListener { claimed ->
                if (claimed) dispatch(command)
            }
            .addOnFailureListener(onStoreError)
    }

    private fun dispatch(command: FirebasePs4RemoteCommandStore.PendingCommand) {
        if (command.expiresAtMillis <= nowMillis()) {
            finish(command, Ps4RemoteCommandStatus.EXPIRED, "انتهت صلاحية الأمر قبل التنفيذ.")
            return
        }

        val callbackCompleted = java.util.concurrent.atomic.AtomicBoolean(false)
        val callback: (Ps4OperationResult<Unit>) -> Unit = callback@{ result ->
            if (result.state == Ps4OperationState.PENDING) return@callback
            if (!callbackCompleted.compareAndSet(false, true)) {
                android.util.Log.w("MY_CYBER_PS4", "Ignoring duplicate native callback for ${command.id}")
                return@callback
            }
            when (result.state) {
                Ps4OperationState.SUCCEEDED ->
                    finish(command, Ps4RemoteCommandStatus.SUCCEEDED, result.message)
                Ps4OperationState.FAILED, Ps4OperationState.NOT_IMPLEMENTED ->
                    finish(
                        command,
                        Ps4RemoteCommandStatus.FAILED,
                        result.message ?: "وظيفة التحكم غير متاحة حالياً."
                    )
                Ps4OperationState.UNKNOWN ->
                    finish(
                        command,
                        Ps4RemoteCommandStatus.UNKNOWN,
                        result.message ?: "لم يصل تأكيد نهائي من محرك PS4."
                    )
                Ps4OperationState.PENDING -> Unit
            }
        }

        try {
            when (command.type) {
                Ps4RemoteCommandType.WAKE -> bridge.wake(command.deviceId, callback)
                Ps4RemoteCommandType.REST_MODE -> bridge.requestRestMode(command.deviceId, callback)
                Ps4RemoteCommandType.KEY_DOWN, Ps4RemoteCommandType.KEY_UP -> {
                    val key = command.key ?: run {
                        finish(command, Ps4RemoteCommandStatus.FAILED, "زر التحكم غير محدد.")
                        return
                    }
                    bridge.sendKey(
                        command.deviceId,
                        key,
                        command.type == Ps4RemoteCommandType.KEY_DOWN,
                        callback
                    )
                }
                Ps4RemoteCommandType.KEY_TAP -> {
                    val key = command.key ?: run {
                        finish(command, Ps4RemoteCommandStatus.FAILED, "زر التحكم غير محدد.")
                        return
                    }
                    bridge.sendKey(command.deviceId, key, true) { downResult ->
                        if (downResult.state == Ps4OperationState.SUCCEEDED) {
                            bridge.sendKey(command.deviceId, key, false, callback)
                        } else {
                            callback(downResult)
                        }
                    }
                }
            }
        } catch (error: Exception) {
            if (callbackCompleted.compareAndSet(false, true)) {
                finish(
                    command,
                    Ps4RemoteCommandStatus.FAILED,
                    error.message ?: "تعذر بدء عملية التحكم."
                )
            }
        }
    }

    private fun finish(
        command: FirebasePs4RemoteCommandStore.PendingCommand,
        status: Ps4RemoteCommandStatus,
        message: String?
    ) {
        store.finish(command, status, message).addOnFailureListener(onStoreError)
    }
}
