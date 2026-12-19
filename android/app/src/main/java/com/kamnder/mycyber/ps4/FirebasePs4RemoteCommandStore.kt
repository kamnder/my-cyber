package com.kamnder.mycyber.ps4

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import java.util.Date

/**
 * On-site agent adapter for short-lived PS4 commands.
 *
 * The authenticated Firebase UID is the agent identity. The listener is scoped to one
 * shop and only queries documents addressed to that UID, matching the Firestore rules.
 * This class does not execute PS4 operations; callers must claim, execute through the
 * native bridge, then finish only after receiving a real native result.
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
        fun toEnvelope(): Ps4RemoteCommandEnvelope = Ps4RemoteCommandEnvelope(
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
            .orderBy("issuedAt", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(error)
                    return@addSnapshotListener
                }
                snapshot?.documents.orEmpty().forEach { doc ->
                    if (doc.getString("status") != "QUEUED") return@forEach
                    val type = doc.getString("type")?.let {
                        runCatching { Ps4RemoteCommandType.valueOf(it) }.getOrNull()
                    } ?: return@forEach
                    val key = doc.getString("key")?.let {
                        runCatching { Ps4RemoteKey.valueOf(it) }.getOrNull()
                    }
                    val issuedAt = doc.getTimestamp("issuedAt")?.toDate()?.time ?: return@forEach
                    val expiresAt = doc.getTimestamp("expiresAt")?.toDate()?.time ?: return@forEach
                    val command = PendingCommand(
                        id = doc.id,
                        shopId = shopId,
                        deviceId = doc.getString("deviceId") ?: return@forEach,
                        agentUid = doc.getString("agentUid") ?: return@forEach,
                        requestedBy = doc.getString("requestedBy") ?: return@forEach,
                        type = type,
                        key = key,
                        issuedAtMillis = issuedAt,
                        expiresAtMillis = expiresAt
                    )
                    if (command.toEnvelope().validate(System.currentTimeMillis()) == null) {
                        onCommand(command)
                    } else {
                        expire(command)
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

    fun finish(command: PendingCommand, status: Ps4RemoteCommandStatus, message: String? = null) {
        require(status in setOf(
            Ps4RemoteCommandStatus.SUCCEEDED,
            Ps4RemoteCommandStatus.FAILED,
            Ps4RemoteCommandStatus.EXPIRED,
            Ps4RemoteCommandStatus.UNKNOWN
        )) { "A command must finish in a terminal state." }

        val updates = mutableMapOf<String, Any>(
            "status" to status.name,
            "completedAt" to FieldValue.serverTimestamp()
        )
        message?.take(240)?.let { updates["resultMessage"] = it }
        firestore.collection("shops").document(command.shopId)
            .collection("remoteCommands").document(command.id)
            .update(updates)
    }

    private fun expire(command: PendingCommand) {
        if (command.expiresAtMillis <= System.currentTimeMillis()) {
            finish(command, Ps4RemoteCommandStatus.EXPIRED, "انتهت صلاحية الأمر قبل التنفيذ.")
        }
    }
}
