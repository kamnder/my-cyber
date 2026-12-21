package com.kamnder.mycyber.ps4

import android.content.Context
import com.kamnder.mycyber.firebase.MyCyberFirebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

/**
 * Composition root for the on-site Android host.
 *
 * Firebase carries short-lived command envelopes only. Pairing credentials remain in
 * the Keystore-backed vault and are never included in cloud documents or WebView APIs.
 */
class Ps4LocalRuntime(
    context: Context,
    private val shopId: String
) : AutoCloseable {
    private val appContext = context.applicationContext
    private val vault = Ps4CredentialVault(appContext)
    private val pairing = Ps4PairingService(vault)
    val bridge: ChiakiPs4Bridge = ChiakiPs4Bridge(pairingService = pairing)

    private val auth: FirebaseAuth = MyCyberFirebase.auth(appContext)
    private val firestore: FirebaseFirestore = MyCyberFirebase.firestore(appContext)
    private val store = FirebasePs4RemoteCommandStore(firestore, auth)
    private val executor = Ps4RemoteCommandExecutor(store, bridge)
    private var commandListener: ListenerRegistration? = null

    /** Starts the on-site listener only for an authenticated member. */
    @Synchronized
    fun startCommandListener(onError: (Exception) -> Unit): Boolean {
        if (shopId.isBlank() || auth.currentUser == null) return false
        commandListener?.remove()
        commandListener = store.listen(
            shopId = shopId,
            onCommand = executor::execute,
            onError = onError
        )
        return commandListener != null
    }

    fun signIn(email: String, password: String, onComplete: (Exception?) -> Unit) {
        MyCyberFirebase.signIn(appContext, email, password)
            .addOnSuccessListener {
                val started = startCommandListener { onComplete(it) }
                if (started) onComplete(null)
                else onComplete(IllegalStateException("تعذر تشغيل مستمع أوامر المحل."))
            }
            .addOnFailureListener(onComplete)
    }

    fun discoverConsoles(callback: (Ps4OperationResult<List<Ps4Console>>) -> Unit) {
        bridge.discover(callback)
    }

    /**
     * Pair locally first, then register minimal metadata only after verifying that the
     * signed-in UID has a real membership document. No availability or price is inferred.
     */
    fun pairConsole(
        discovered: Ps4Console,
        pin: String,
        accountIdHex: String,
        callback: (Ps4OperationResult<Ps4PairedConsole>) -> Unit
    ) {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank() || shopId.isBlank()) {
            callback(Ps4OperationResult(Ps4OperationState.FAILED, message = "shop_member_sign_in_required"))
            return
        }
        if (discovered.id.isBlank() || discovered.id == discovered.host) {
            callback(Ps4OperationResult(Ps4OperationState.FAILED, message = "stable_console_identity_unavailable"))
            return
        }

        val shopRef = firestore.collection("shops").document(shopId)
        val memberRef = shopRef.collection("members").document(uid)
        val agentRef = shopRef.collection("remoteAgents").document(uid)
        val deviceId = stableDeviceId(discovered.id)
        val deviceRef = shopRef.collection("devices").document(deviceId)
        val localIdentity = discovered.copy(id = deviceId)

        // The shop owner authorizes the on-site Android bridge before local pairing.
        firestore.runTransaction { transaction ->
            val shop = transaction.get(shopRef)
            val member = transaction.get(memberRef)
            if (!shop.exists() || shop.getString("ownerId") != uid || !member.exists()) {
                throw IllegalStateException("shop_owner_membership_required")
            }
            val agent = transaction.get(agentRef)
            if (agent.exists() && agent.getBoolean("enabled") != true) {
                throw IllegalStateException("android_agent_disabled_by_owner")
            }
            if (!agent.exists()) {
                transaction.set(agentRef, mapOf(
                    "agentUid" to uid,
                    "label" to "MY CYBER Android Bridge",
                    "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
                    "enabled" to true
                ))
            }
            true
        }.addOnSuccessListener {
            bridge.pair(localIdentity, pin, accountIdHex) { paired ->
                if (paired.state != Ps4OperationState.SUCCEEDED) {
                    callback(paired)
                    return@pair
                }
                firestore.runTransaction { transaction ->
                    val shop = transaction.get(shopRef)
                    val member = transaction.get(memberRef)
                    val agent = transaction.get(agentRef)
                    if (!shop.exists() || shop.getString("ownerId") != uid ||
                        !member.exists() || !agent.exists() || agent.getBoolean("enabled") != true) {
                        throw IllegalStateException("shop_agent_authorization_required")
                    }
                    val existing = transaction.get(deviceRef)
                    if (existing.exists() &&
                        (existing.getString("deviceType") != "PS4" ||
                            existing.getString("ps4PairingState") != "paired" ||
                            existing.getString("ps4PairedByUid") != uid)) {
                        throw IllegalStateException("untrusted_existing_ps4_record")
                    }
                    if (!existing.exists()) {
                        val now = com.google.firebase.firestore.FieldValue.serverTimestamp()
                        transaction.set(deviceRef, mapOf(
                            "name" to (paired.value?.displayName ?: discovered.name.ifBlank { "PlayStation 4" }),
                            "deviceType" to "PS4",
                            "ps4PairingState" to "paired",
                            "ps4PairedByUid" to uid,
                            "ps4PairedAt" to now,
                            "createdAt" to now,
                            "updatedAt" to now
                        ))
                    }
                    true
                }.addOnSuccessListener {
                    // Reattach now that the Android bridge has been authorized in Firestore.
                    startCommandListener { error ->
                        android.util.Log.e("MY_CYBER_PS4", "Could not restart PS4 command listener after pairing", error)
                    }
                    callback(paired.copy(value = Ps4PairedConsole(
                        deviceId,
                        paired.value?.displayName ?: discovered.name.ifBlank { "PlayStation 4" }
                    )))
                }.addOnFailureListener {
                    callback(Ps4OperationResult(Ps4OperationState.FAILED, message = "ps4_device_registration_failed"))
                }
            }
        }.addOnFailureListener {
            callback(Ps4OperationResult(Ps4OperationState.FAILED, message = "shop_agent_authorization_failed"))
        }
    }

    private fun stableDeviceId(consoleIdentity: String): String {
        require(consoleIdentity.isNotBlank()) { "console_identity_required" }
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(consoleIdentity.toByteArray(Charsets.UTF_8))
        return "ps4_" + digest.take(16).joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    fun hasAuthenticatedMember(): Boolean = auth.currentUser != null

    fun releaseControlsOnBackground() = bridge.releaseControlsOnBackground()

    fun isShopConfigured(): Boolean = shopId.isNotBlank()

    @Synchronized
    override fun close() {
        commandListener?.remove()
        commandListener = null
        bridge.close()
        pairing.close()
    }
}
