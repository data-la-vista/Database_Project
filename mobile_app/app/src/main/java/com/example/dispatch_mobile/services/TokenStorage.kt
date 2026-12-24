package com.example.dispatch_mobile.services

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.dispatch_mobile.models.AuthSession
import com.example.dispatch_mobile.models.UserSummary
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Persists JWT + minimal user summary securely across app restarts using
 * Android Keystore AES-256-GCM encrypted SharedPreferences.
 */
class TokenStorage(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    @Volatile
    private var cachedToken: String? = null

    fun saveSession(session: AuthSession) {
        cachedToken = session.token
        val editor = prefs.edit()
            .putString(KEY_TOKEN, encrypt(session.token))
            .putString(KEY_USER, encrypt(session.user.toJson().toString()))
        if (session.expiresInMs != null) {
            editor.putString(KEY_EXPIRES_IN, encrypt(session.expiresInMs.toString()))
        } else {
            editor.remove(KEY_EXPIRES_IN)
        }
        editor.apply()
    }

    fun readToken(): String? {
        cachedToken?.let { return it }
        val token = readDecrypted(KEY_TOKEN)
        cachedToken = token
        return token
    }

    fun readSession(): AuthSession? {
        val token = readDecrypted(KEY_TOKEN)
        val rawUser = readDecrypted(KEY_USER)
        if (token.isNullOrEmpty() || rawUser.isNullOrEmpty()) return null

        return try {
            val decoded = JSONObject(rawUser)
            val expiresRaw = readDecrypted(KEY_EXPIRES_IN)
            cachedToken = token
            AuthSession(
                token = token,
                user = UserSummary.fromJson(decoded),
                expiresInMs = expiresRaw?.toIntOrNull(),
            )
        } catch (_: Exception) {
            clear()
            null
        }
    }

    fun clear() {
        cachedToken = null
        prefs.edit()
            .remove(KEY_TOKEN)
            .remove(KEY_USER)
            .remove(KEY_EXPIRES_IN)
            .apply()
    }

    private fun readDecrypted(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        return try {
            decrypt(stored)
        } catch (_: Exception) {
            null
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE,
        )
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
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + cipherBytes.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(cipherBytes, 0, combined, 1 + iv.size, cipherBytes.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLength = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivLength)
        val cipherBytes = combined.copyOfRange(1 + ivLength, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
    }

    companion object {
        private const val PREFS_NAME = "dispatch_secure_prefs"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "dispatch_token_storage_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        private const val KEY_TOKEN = "dispatch_jwt_token"
        private const val KEY_USER = "dispatch_user_summary"
        private const val KEY_EXPIRES_IN = "dispatch_token_expires_in"
    }
}
