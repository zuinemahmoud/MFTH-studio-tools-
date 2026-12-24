package com.example.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Coffre-fort chiffré basé sur Android Keystore (AES-256-GCM).
 * Les clés API ne sont jamais écrites en clair, jamais journalisées et jamais exportées.
 */
interface ApiKeyVault {
    fun saveKey(providerId: String, rawKey: String)
    fun loadKey(providerId: String): String?
    fun deleteKey(providerId: String)
    fun hasKey(providerId: String): Boolean
    fun maskedPreview(providerId: String): String?
}

class AndroidKeyStoreVault(context: Context) : ApiKeyVault {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val keyStore: KeyStore? by lazy {
        runCatching {
            KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        }.getOrNull()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val ks = keyStore ?: error("Android Keystore indisponible sur cet appareil.")
        val existing = ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    override fun saveKey(providerId: String, rawKey: String) {
        val clean = rawKey.trim()
        if (clean.isEmpty()) {
            deleteKey(providerId)
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv // 12 octets GCM
        val encrypted = cipher.doFinal(clean.toByteArray(Charsets.UTF_8))

        val payload = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, payload, 0, iv.size)
        System.arraycopy(encrypted, 0, payload, iv.size, encrypted.size)
        val encoded = Base64.encodeToString(payload, Base64.NO_WRAP)

        // Stocke également un aperçu masqué (4 derniers caractères uniquement)
        val masked = if (clean.length > 6) "••••${clean.takeLast(4)}" else "••••••"
        prefs.edit()
            .putString(blobKey(providerId), encoded)
            .putString(maskKey(providerId), masked)
            .apply()
    }

    override fun loadKey(providerId: String): String? {
        val encoded = prefs.getString(blobKey(providerId), null) ?: return null
        return try {
            val payload = Base64.decode(encoded, Base64.NO_WRAP)
            if (payload.size <= GCM_IV_LENGTH) return null
            val iv = payload.copyOfRange(0, GCM_IV_LENGTH)
            val ct = payload.copyOfRange(GCM_IV_LENGTH, payload.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (_: Throwable) {
            null
        }
    }

    override fun deleteKey(providerId: String) {
        prefs.edit()
            .remove(blobKey(providerId))
            .remove(maskKey(providerId))
            .apply()
    }

    override fun hasKey(providerId: String): Boolean = prefs.contains(blobKey(providerId))

    override fun maskedPreview(providerId: String): String? = prefs.getString(maskKey(providerId), null)

    private fun blobKey(id: String) = "enc_key_$id"
    private fun maskKey(id: String) = "mask_key_$id"

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "pulseforge_ai_vault_aes256"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFS_NAME = "pulseforge_secure_keys"
        private const val GCM_IV_LENGTH = 12
        private const val GCM_TAG_BITS = 128
    }
}
