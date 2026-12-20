package com.kamnder.mycyber.ps4

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypted local storage for Chiaki registration material.
 *
 * Only ciphertext and the random GCM IV are persisted in app-private preferences.
 * The AES key is non-exportable and held by Android Keystore. Never serialize this
 * record into Firestore, analytics, WebView messages, crash reports or logs.
 */
class Ps4CredentialVault(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    @Synchronized
    fun save(record: Ps4RegistrationRecord) {
        require(record.consoleId.isNotBlank()) { "console_id_required" }
        require(record.host.isNotBlank()) { "console_host_required" }
        require(isValidRegistrationCredential(record.registrationKey)) {
            "registration_credential_format_invalid"
        }
        require(record.registrationKeyType >= 0) { "registration_key_type_invalid" }
        require(record.rpKey.size == REGISTRATION_KEY_BYTES) { "rp_key_size_invalid" }

        val payload = JSONObject()
            .put("consoleId", record.consoleId)
            .put("host", record.host)
            .put("displayName", record.displayName)
            .put("registrationKey", Base64.encodeToString(record.registrationKey, Base64.NO_WRAP))
            .put("registrationKeyType", record.registrationKeyType)
            .put("rpKey", Base64.encodeToString(record.rpKey, Base64.NO_WRAP))
            .toString()
            .toByteArray(Charsets.UTF_8)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val ciphertext = cipher.doFinal(payload)
        val encoded = JSONObject()
            .put("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .put("data", Base64.encodeToString(ciphertext, Base64.NO_WRAP))
            .toString()

        check(preferences.edit().putString(record.consoleId, encoded).commit()) {
            "credential_storage_failed"
        }
    }

    @Synchronized
    fun load(consoleId: String): Ps4RegistrationRecord? {
        if (consoleId.isBlank()) return null
        val encoded = preferences.getString(consoleId, null) ?: return null
        val envelope = JSONObject(encoded)
        val iv = Base64.decode(envelope.getString("iv"), Base64.NO_WRAP)
        val ciphertext = Base64.decode(envelope.getString("data"), Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_LENGTH_BITS, iv))
        val payload = JSONObject(String(cipher.doFinal(ciphertext), Charsets.UTF_8))
        val storedId = payload.getString("consoleId")
        check(storedId == consoleId) { "credential_identity_mismatch" }
        val registrationKey = Base64.decode(payload.getString("registrationKey"), Base64.NO_WRAP)
        val rpKey = Base64.decode(payload.getString("rpKey"), Base64.NO_WRAP)
        val normalizedRegistrationKey = registrationKey.copyOfRange(
            0, registrationKey.indexOfLast { it.toInt() != 0 } + 1
        )
        check(isValidRegistrationCredential(normalizedRegistrationKey)) {
            "registration_credential_format_invalid"
        }
        check(rpKey.size == REGISTRATION_KEY_BYTES) { "rp_key_size_invalid" }
        return Ps4RegistrationRecord(
            consoleId = storedId,
            host = payload.getString("host"),
            displayName = payload.optString("displayName", "PlayStation 4"),
            registrationKey = normalizedRegistrationKey,
            registrationKeyType = payload.getInt("registrationKeyType"),
            rpKey = rpKey
        )
    }

    @Synchronized
    fun delete(consoleId: String) {
        if (consoleId.isNotBlank()) {
            check(preferences.edit().remove(consoleId).commit()) { "credential_delete_failed" }
        }
    }

    private fun isValidRegistrationCredential(value: ByteArray): Boolean {
        if (value.isEmpty() || value.size > 16) return false
        return value.all {
            val ch = it.toInt().toChar()
            ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F'
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        private const val PREFERENCES = "my_cyber_ps4_credentials"
        private const val KEY_ALIAS = "my_cyber_ps4_registration_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_LENGTH_BITS = 128
        private const val REGISTRATION_KEY_BYTES = 16
    }
}

data class Ps4RegistrationRecord(
    val consoleId: String,
    val host: String,
    val displayName: String,
    val registrationKey: ByteArray,
    val registrationKeyType: Int,
    val rpKey: ByteArray
)
