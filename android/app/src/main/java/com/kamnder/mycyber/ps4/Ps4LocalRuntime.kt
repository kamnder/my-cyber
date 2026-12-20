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

    /**
     * Starts the on-site listener only for an already authenticated Firebase member.
     * The caller must complete native member sign-in first when no session exists.
     */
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

    fun listPs4Devices(onComplete: (List<Pair<String, String>>, Exception?) -> Unit) {
        firestore.collection("shops").document(shopId).collection("devices")
            .whereEqualTo("deviceType", "PS4")
            .get()
            .addOnSuccessListener { snapshot ->
                onComplete(snapshot.documents.map { it.id to (it.getString("name") ?: "PS4") }, null)
            }
            .addOnFailureListener { error -> onComplete(emptyList(), error) }
    }

    fun discoverConsoles(callback: (Ps4OperationResult<List<Ps4Console>>) -> Unit) {
        bridge.discover(callback)
    }

    /** Pair a discovered console under the Firestore device ID used by remote commands. */
    fun pairConsole(
        deviceId: String,
        discovered: Ps4Console,
        pin: String,
        accountIdHex: String,
        callback: (Ps4OperationResult<Ps4PairedConsole>) -> Unit
    ) {
        require(deviceId.isNotBlank()) { "ps4_device_id_required" }
        val localIdentity = discovered.copy(id = deviceId)
        bridge.pair(localIdentity, pin, accountIdHex) { result ->
            if (result.state == Ps4OperationState.SUCCEEDED) {
                callback(result.copy(value = Ps4PairedConsole(deviceId, result.value?.displayName ?: discovered.name)))
            } else {
                callback(result)
            }
        }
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
