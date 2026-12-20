package com.kamnder.mycyber.ps4

/**
 * JNI boundary for the pinned Chiaki protocol core.
 *
 * nativeDiscover() performs a bounded PS4 SRCH broadcast/listen cycle and returns
 * a JSON result. Pairing and wake are exposed separately; controller input still
 * requires an active Remote Play session.
 */
internal object NativePs4Engine {
    init {
        System.loadLibrary("mycyber-ps4")
    }

    external fun nativeCoreStatus(): String

    /** timeoutMs is clamped natively to 500..5000 ms. Call from a worker thread. */
    external fun nativeDiscover(timeoutMs: Int = 2500): String

    /** Performs Chiaki local PS4 registration. Call only from a worker thread. */
    external fun nativePair(host: String, target: Int, accountId: ByteArray, pin: String): String

    /** Sends Chiaki's PS4 wake-up packet using the original ASCII hexadecimal credential. */
    external fun nativeWake(host: String, registrationKey: String): String
}
