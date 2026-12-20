package com.kamnder.mycyber.ps4

import android.content.Context

/**
 * Activity-owned composition root for the on-site PS4 transport.
 *
 * Pairing material is stored only by Ps4CredentialVault. This runtime deliberately
 * does not sign in to Firebase or expose credentials to the WebView; the authenticated
 * remote-command host is wired in a separate, explicitly configured step.
 */
class Ps4LocalRuntime(context: Context) : AutoCloseable {
    private val vault = Ps4CredentialVault(context.applicationContext)
    private val pairing = Ps4PairingService(vault)
    val bridge: Ps4Bridge = ChiakiPs4Bridge(pairingService = pairing)

    override fun close() {
        (bridge as? ChiakiPs4Bridge)?.close()
        pairing.close()
    }
}
