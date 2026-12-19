package com.kamnder.mycyber.ps4

/**
 * Internal native build probe. This is deliberately not connected to the UI or
 * Ps4Bridge: linking the core is not proof that PS4 commands work.
 */
internal object NativePs4Engine {
    init {
        System.loadLibrary("mycyber-ps4")
    }

    external fun nativeCoreStatus(): String
}
