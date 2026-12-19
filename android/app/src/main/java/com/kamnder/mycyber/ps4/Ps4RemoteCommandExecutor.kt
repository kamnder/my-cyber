package com.kamnder.mycyber.ps4

/**
 * Executes claimed cloud envelopes through the first-party bridge contract.
 *
 * This deliberately does not mark a command successful when the bridge is unavailable,
 * pending, or ambiguous. The currently shipped UnavailablePs4Bridge therefore records
 * a truthful FAILED result and performs no LAN operation.
 */
class Ps4RemoteCommandExecutor(
    private val store: FirebasePs4RemoteCommandStore,
    private val bridge: Ps4Bridge,
    private val nowMillis: () -> Long = System::currentTimeMillis
) {
    fun execute(command: FirebasePs4RemoteCommandStore.PendingCommand) {
        val envelope = command.toEnvelope()
        val validationError = envelope.validate(nowMillis())
        if (validationError != null) {
            store.finish(command, Ps4RemoteCommandStatus.EXPIRED, validationError)
            return
        }

        store.claim(command)
            .addOnSuccessListener { claimed ->
                if (!claimed) return@addOnSuccessListener
                dispatch(command)
            }
            .addOnFailureListener { error ->
                // A failed claim is not an execution failure; do not touch the console.
                store.finish(
                    command,
                    Ps4RemoteCommandStatus.UNKNOWN,
                    "تعذر تأكيد حجز الأمر بأمان: ${error.message.orEmpty()}"
                )
            }
    }

    private fun dispatch(command: FirebasePs4RemoteCommandStore.PendingCommand) {
        if (command.expiresAtMillis <= nowMillis()) {
            store.finish(command, Ps4RemoteCommandStatus.EXPIRED, "انتهت صلاحية الأمر قبل التنفيذ.")
            return
        }

        val callback: (Ps4OperationResult<Unit>) -> Unit = { result ->
            when (result.state) {
                Ps4OperationState.SUCCEEDED ->
                    store.finish(command, Ps4RemoteCommandStatus.SUCCEEDED, result.message)
                Ps4OperationState.FAILED, Ps4OperationState.NOT_IMPLEMENTED ->
                    store.finish(
                        command,
                        Ps4RemoteCommandStatus.FAILED,
                        result.message ?: "وظيفة التحكم غير متاحة حالياً."
                    )
                Ps4OperationState.UNKNOWN, Ps4OperationState.PENDING ->
                    store.finish(
                        command,
                        Ps4RemoteCommandStatus.UNKNOWN,
                        result.message ?: "لم يصل تأكيد نهائي من محرك PS4."
                    )
            }
        }

        when (command.type) {
            Ps4RemoteCommandType.WAKE -> bridge.wake(command.deviceId, callback)
            Ps4RemoteCommandType.REST_MODE -> bridge.requestRestMode(command.deviceId, callback)
            Ps4RemoteCommandType.KEY_DOWN, Ps4RemoteCommandType.KEY_UP -> {
                val key = command.key ?: run {
                    store.finish(command, Ps4RemoteCommandStatus.FAILED, "زر التحكم غير محدد.")
                    return
                }
                bridge.sendKey(
                    command.deviceId,
                    key,
                    command.type == Ps4RemoteCommandType.KEY_DOWN,
                    callback
                )
            }
        }
    }
}
