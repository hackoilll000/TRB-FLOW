package io.github.hackoilll000.trbflow.core.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class KeystoreSecretStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val memoryFallback = ConcurrentHashMap<String, String>()

    fun saveSecret(keyId: String, rawValue: String) {
        val trimmed = rawValue.trim()
        if (trimmed.isEmpty()) {
            deleteSecret(keyId)
            return
        }
        SecretRedactor.registerSecret(trimmed)
        memoryFallback[keyId] = trimmed
        runCatching {
            val encrypted = encrypt(trimmed)
            prefs.edit { putString(keyId, encrypted) }
        }
    }

    fun getSecret(keyId: String): String? {
        val stored = prefs.getString(keyId, null)
        val decrypted = if (stored != null) {
            runCatching { decrypt(stored) }.getOrNull()
        } else {
            null
        } ?: memoryFallback[keyId] ?: return null
        SecretRedactor.registerSecret(decrypted)
        return decrypted
    }

    fun hasSecret(keyId: String): Boolean = !getSecret(keyId).isNullOrBlank()

    fun deleteSecret(keyId: String) {
        memoryFallback.remove(keyId)
        prefs.edit { remove(keyId) }
    }

    fun maskedPreview(keyId: String): String {
        val raw = getSecret(keyId) ?: return "Not set"
        return if (raw.length <= 8) "Configured (••••)" else "${raw.take(4)}••••${raw.takeLast(4)}"
    }

    private fun getOrCreateAesKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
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

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateAesKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return "${Base64.encodeToString(iv, Base64.NO_WRAP)}:${Base64.encodeToString(cipherBytes, Base64.NO_WRAP)}"
    }

    private fun decrypt(payload: String): String {
        val parts = payload.split(":")
        require(parts.size == 2) { "Malformed encrypted payload" }
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateAesKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "freefall_aes_vault_key_v1"
        private const val PREFS_NAME = "freefall_secure_keys"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        const val KEY_OPENAI = "api_key_openai"
        const val KEY_ANTHROPIC = "api_key_anthropic"
        const val KEY_OPENROUTER = "api_key_openrouter"
        const val KEY_CUSTOM = "api_key_custom"
        const val KEY_HUGGINGFACE = "api_key_huggingface"
    }
}
