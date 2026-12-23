package com.example.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed Android Keystore AES-256-GCM secret storage.
 * Keeps provider API keys and Hugging Face tokens encrypted at rest without extra deprecated deps.
 */
class KeystoreSecretStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val keyStore: KeyStore? = runCatching {
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    }.getOrNull()

    private fun getOrCreateKey(): SecretKey {
        val ks = keyStore ?: throw IllegalStateException("Android Keystore unavailable")
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun putSecret(name: String, value: String) {
        val clean = value.trim()
        if (clean.isEmpty()) {
            deleteSecret(name)
            return
        }
        val secretKey = getOrCreateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
        val buffer = ByteBuffer.allocate(4 + iv.size + ciphertext.size)
        buffer.putInt(iv.size)
        buffer.put(iv)
        buffer.put(ciphertext)
        val encoded = Base64.encodeToString(buffer.array(), Base64.NO_WRAP)
        prefs.edit().putString(name, encoded).apply()
        SecretRedactor.registerSecret(clean)
    }

    fun getSecret(name: String): String? {
        val encoded = prefs.getString(name, null) ?: return null
        return runCatching {
            val raw = Base64.decode(encoded, Base64.NO_WRAP)
            val buffer = ByteBuffer.wrap(raw)
            val ivLen = buffer.int
            if (ivLen <= 0 || ivLen > 32) return null
            val iv = ByteArray(ivLen)
            buffer.get(iv)
            val ciphertext = ByteArray(buffer.remaining())
            buffer.get(ciphertext)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            val plain = String(cipher.doFinal(ciphertext), Charsets.UTF_8)
            SecretRedactor.registerSecret(plain)
            plain
        }.getOrNull()
    }

    fun deleteSecret(name: String) {
        val old = getSecret(name)
        SecretRedactor.unregisterSecret(old)
        prefs.edit().remove(name).apply()
    }

    fun hasSecret(name: String): Boolean = !prefs.getString(name, null).isNullOrBlank()

    fun maskedSecret(name: String): String = SecretRedactor.maskForDisplay(getSecret(name))

    fun clearAll() {
        SecretRedactor.clearRegistered()
        prefs.edit().clear().apply()
    }

    companion object {
        const val PREFS_NAME = "freefall_secure_keys"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "freefall_master_aes_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        const val KEY_OPENAI = "api_key_openai"
        const val KEY_ANTHROPIC = "api_key_anthropic"
        const val KEY_OPENROUTER = "api_key_openrouter"
        const val KEY_OLLAMA = "api_key_ollama"
        const val KEY_CUSTOM = "api_key_custom"
        const val KEY_HUGGINGFACE = "token_huggingface"
    }
}
