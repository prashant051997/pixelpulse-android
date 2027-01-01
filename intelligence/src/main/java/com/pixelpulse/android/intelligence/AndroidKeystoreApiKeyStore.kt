package com.pixelpulse.android.intelligence

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.aiSecretsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pixelpulse_secure_ai_store"
)

interface ApiKeyStore {
    val hasKeyFlow: Flow<Boolean>
    suspend fun hasKey(): Boolean
    suspend fun saveKey(apiKey: String)
    suspend fun readKeyOrNull(): String?
    suspend fun clearKey()
}

/**
 * Encrypts a user-supplied Gemini API key using Android Keystore AES-256-GCM.
 *
 * Only the random IV and ciphertext (Base64-encoded) are stored in DataStore.
 * Keys are never committed to source control, backed up, or printed in logs.
 */
class AndroidKeystoreApiKeyStore(
    private val context: Context
) : ApiKeyStore {

    private val encryptedKeyPref = stringPreferencesKey("gemini_api_key_ciphertext")
    private val ivPref = stringPreferencesKey("gemini_api_key_iv")

    override val hasKeyFlow: Flow<Boolean> =
        context.aiSecretsDataStore.data.map { prefs ->
            !prefs[encryptedKeyPref].isNullOrBlank() && !prefs[ivPref].isNullOrBlank()
        }

    override suspend fun hasKey(): Boolean = hasKeyFlow.first()

    override suspend fun saveKey(apiKey: String) {
        val trimmed = apiKey.trim()
        require(trimmed.isNotEmpty()) { "API key must not be blank" }

        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val ciphertext = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv

        context.aiSecretsDataStore.edit { prefs ->
            prefs[encryptedKeyPref] = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
            prefs[ivPref] = Base64.encodeToString(iv, Base64.NO_WRAP)
        }
    }

    override suspend fun readKeyOrNull(): String? {
        val prefs = context.aiSecretsDataStore.data.first()
        val encodedCiphertext = prefs[encryptedKeyPref] ?: return null
        val encodedIv = prefs[ivPref] ?: return null
        return try {
            val ciphertext = Base64.decode(encodedCiphertext, Base64.NO_WRAP)
            val iv = Base64.decode(encodedIv, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateSecretKey(),
                GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
            )
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: Throwable) {
            null
        }
    }

    override suspend fun clearKey() {
        context.aiSecretsDataStore.edit { prefs ->
            prefs.remove(encryptedKeyPref)
            prefs.remove(ivPref)
        }
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "pixelpulse_gemini_api_key_v1"
        const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_LENGTH_BITS = 128
    }
}
