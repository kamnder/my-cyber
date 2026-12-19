package com.kamnder.mycyber.ps4

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.android.gms.tasks.Task

/**
 * On-site agent adapter for short-lived PS4 commands.
 *
 * The authenticated Firebase UID is the agent identity. Invalid queued envelopes are
 * terminally rejected instead of being silently left in the queue.
 */
class FirebasePs4RemoteCommandStore(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    data class PendingCommand(
        val id: String,
        val shopId: String,
        val deviceId: String,
        val agentUid: String,
        val requestedBy: String,
        val type: Ps4RemoteCommandType,
        val key: Ps4RemoteKey?,
        val issuedAtMillis: Long,
        val expiresAtMillis: Long
    ) {
        fun toEnvelope() = Ps4RemoteCommandEnvelope(
            commandId = id,
            shopId = shopId,
            deviceId = deviceId,
            agentUid = agentUid,
            requestedBy = requestedBy,
            type = type,
            key = key,
            issuedAtMillis = issuedAtMillis,
            expiresAtMillis = expiresAtMillis
        )
    }

    fun listen(
        shopId: String,
        onCommand: (PendingCommand) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration? {
        val uid = auth.currentUser?.uid ?: run {
            onError(IllegalStateException("يجب تسجيل دخول جهاز MY CYBER أولاً."))
            return null
        }
        if (shopId.isBlank()) {
            onError(IllegalArgumentException("معرّف المحل غير صالح."))
            return null
        }

        return firestore.collection("shops").document(shopId)
            .collection("remoteCommands")
            .whereEqualTo("agentUid", uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(error)
                    return@addSnapshotListener
                }
                snapshot?.documents.orEmpty().forEach { doc ->
                    if (doc.getString("status") != "QUEUED") return@forEach

                    val type = doc.getString("type")?.let {
                        runCatching { Ps4RemoteCommandType.valueOf(it) }.getOrNull()
                    }
                    if (type == null) {
                        rejectQueued(shopId, doc.id, "نوع الأمر غير معروف.", onError)
                        return@forEach
                    }

                    val rawKey = doc.get("key")
                    val key = if (rawKey == null) null else (rawKey as? String)?.let {
                        runCatching { Ps4RemoteKey.valueOf(it) }.getOrNull()
                    }
                    if (rawKey != null && key == null) {
                        rejectQueued(shopId, doc.id, "زر التحكم غير صالح.", onError)
                        return@forEach
                    }

                    val issuedAt = doc.getTimestamp("issuedAt")?.toDate()?.time
                    val expiresAt = doc.getTimestamp("expiresAt")?.toDate()?.time
                    val deviceId = doc.getString("deviceId")
                    val requestedBy = doc.getString("requestedBy")
                    if (issuedAt == null || expiresAt == null ||
                        deviceId.isNullOrBlank() || requestedBy.isNullOrBlank()) {
                        rejectQueued(shopId, doc.id, "بيانات الأمر ناقصة أو غير صالحة.", onError)
                        return@forEach
                    }

                    val command = PendingCommand(
                        id = doc.id,
                        shopId = shopId,
                        deviceId = deviceId,
                        agentUid = uid,
                        requestedBy = requestedBy,
                        type = type,
                        key = key,
                        issuedAtMillis = issuedAt,
                        expiresAtMillis = expiresAt
                    )
                    val validationError = command.toEnvelope().validate(System.currentTimeMillis())
                    if (validationError == null) {
                        onCommand(command)
                    } else {
                        val status = if (expiresAt <= System.currentTimeMillis()) {
                            Ps4RemoteCommandStatus.EXPIRED
                        } else {
                            Ps4RemoteCommandStatus.FAILED
                        }
                        finish(command, status, validationError).addOnFailureListener(onError)
                    }
                }
            }
    }

    /** Atomically claims a queued command so duplicate listeners cannot execute it twice. */
    fun claim(command: PendingCommand) =
        firestore.collection("shops").document(command.shopId)
            .collection("remoteCommands").document(command.id)
            .let { reference ->
                firestore.runTransaction { transaction ->
                    val current = transaction.get(reference)
                    val now = System.currentTimeMillis()
                    val expires = current.getTimestamp("expiresAt")?.toDate()?.time ?: 0L
                    val canClaim = current.exists() &&
                        current.getString("agentUid") == auth.currentUser?.uid &&
                        current.getString("status") == "QUEUED" &&
                        expires > now
                    if (canClaim) transaction.update(reference, "status", "RUNNING")
                    canClaim
                }
            }

    fun finish(
        command: PendingCommand,
        status: Ps4RemoteCommandStatus,
        message: String? = null
    ): Task<Void> {
        require(status in setOf(
            Ps4RemoteCommandStatus.SUCCEEDED,
            Ps4RemoteCommandStatus.FAILED,
            Ps4RemoteCommandStatus.EXPIRED,
            Ps4RemoteCommandStatus.UNKNOWN
        )) { "A command must finish in a terminal state." }

        val reference = firestore.collection("shops").document(command.shopId)
            .collection("remoteCommands").document(command.id)
        return firestore.runTransaction<Void> { transaction ->
            val current = transaction.get(reference)
            val currentUid = auth.currentUser?.uid
            val currentStatus = current.getString("status")
            val canFinish = current.exists() &&
                current.getString("agentUid") == currentUid &&
                currentUid == command.agentUid &&
                currentStatus in listOf("QUEUED", "RUNNING")
            if (canFinish) {
                val updates = mutableMapOf<String, Any>(
                    "status" to status.name,
                    "completedAt" to FieldValue.serverTimestamp()
                )
                message?.take(240)?.let { updates["resultMessage"] = it }
                transaction.update(reference, updates)
            }
            null
        }
    }

    private fun rejectQueued(
        shopId: String,
        commandId: String,
        reason: String,
        onError: (Exception) -> Unit
    ) {
        firestore.collection("shops").document(shopId)
            .collection("remoteCommands").document(commandId)
            .update(
                mapOf(
                    "status" to Ps4RemoteCommandStatus.FAILED.name,
                    "completedAt" to FieldValue.serverTimestamp(),
                    "resultMessage" to reason.take(240)
                )
            )
            .addOnFailureListener(onError)
    }
}
