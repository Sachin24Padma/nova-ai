package com.nova.ai.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores API keys encrypted with AES-256-GCM. The AES key lives inside the Android
 * Keystore (hardware-backed where the device supports it) and never leaves it, so the
 * ciphertext in app storage is useless if copied off the device.
 */
@Singleton
class SecureKeyStore @Inject constructor(@ApplicationContext context: Context) {

    private val prefs = context.getSharedPreferences("nova_secure_store", Context.MODE_PRIVATE)
    private val _version = MutableStateFlow(0)

    /** Bumps whenever a secret is added or removed so UI can refresh "configured" states. */
    val version: StateFlow<Int> = _version.asStateFlow()

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    @Synchronized
    fun put(name: String, value: String) {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) {
            remove(name)
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val cipherText = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
        val blob = ByteArray(1 + iv.size + cipherText.size)
        blob[0] = iv.size.toByte()
        iv.copyInto(blob, 1)
        cipherText.copyInto(blob, 1 + iv.size)
        prefs.edit().putString(name, Base64.encodeToString(blob, Base64.NO_WRAP)).apply()
        _version.value = _version.value + 1
    }

    @Synchronized
    fun get(name: String): String? {
        val encoded = prefs.getString(name, null) ?: return null
        return try {
            val blob = Base64.decode(encoded, Base64.NO_WRAP)
            val ivLength = blob[0].toInt()
            val iv = blob.copyOfRange(1, 1 + ivLength)
            val cipherText = blob.copyOfRange(1 + ivLength, blob.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherText), Charsets.UTF_8)
        } catch (e: Exception) {
            // Key invalidated (e.g. device restored) — the secret is unrecoverable by design.
            null
        }
    }

    fun has(name: String): Boolean = prefs.contains(name)

    fun masked(name: String): String? = get(name)?.let {
        if (it.length <= 10) "••••••" else it.take(4) + "••••••" + it.takeLast(4)
    }

    @Synchronized
    fun remove(name: String) {
        prefs.edit().remove(name).apply()
        _version.value = _version.value + 1
    }

    @Synchronized
    fun clearAll() {
        prefs.edit().clear().apply()
        _version.value = _version.value + 1
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "nova_master_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        const val OPENAI = "openai_api_key"
        const val GEMINI = "gemini_api_key"
        const val CUSTOM = "custom_api_key"
        const val BRAVE = "brave_search_key"
    }
}
