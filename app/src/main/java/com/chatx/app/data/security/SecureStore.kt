package com.chatx.app.data.security

import android.content.Context
import android.content.SharedPreferences
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Small encrypted key-value store built directly on the Android Keystore.
 *
 * One AES-256-GCM key lives in the Keystore and never leaves it. Each value is stored as
 * Base64(iv + ciphertext) and is bound to its own name, so a value cannot be swapped for another.
 * If a value cannot be decrypted (for example after a Keystore reset) it reads as missing.
 * Nothing is ever stored in plain text.
 */
class SecureStore private constructor(
    private val context: Context,
    private val prefs: SharedPreferences,
    private val secretKey: SecretKey,
    private val legacyFileName: String
) : KeyValueStore {

    override fun getString(name: String): String? {
        val stored = prefs.getString(name, null)
        if (stored != null) {
            // A failure right after boot can be brief, so try again before calling the value lost.
            // Never wait on the main thread: that would freeze the screen. There the value just
            // reads as missing this time and the caller tries again later.
            val canWait = !onMainThread()
            repeat(3) { attempt ->
                decrypt(name, stored)?.let { return it }
                if (canWait && attempt < 2) Thread.sleep(300)
            }
        }
        return migrateFromLegacy(name)
    }

    /** Returns true only if the value is safely written. */
    override fun putString(name: String, value: String): Boolean = try {
        prefs.edit().putString(name, encrypt(name, value)).commit()
    } catch (e: Exception) {
        false
    }

    override fun remove(name: String) {
        prefs.edit().remove(name).apply()
    }

    override fun namesWithPrefix(prefix: String): List<String> =
        prefs.all.keys.filter { it.startsWith(prefix) }

    private fun onMainThread(): Boolean = Looper.myLooper() == Looper.getMainLooper()

    private fun encrypt(name: String, value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        cipher.updateAAD(name.toByteArray(Charsets.UTF_8))
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(name: String, stored: String?): String? {
        if (stored == null) return null
        return try {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            if (bytes.size <= IV_BYTES) return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey,
                GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES)
            )
            cipher.updateAAD(name.toByteArray(Charsets.UTF_8))
            String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    /** Copies a value written by an older app version, then removes it from the old file. */
    private fun migrateFromLegacy(name: String): String? {
        val legacy = LegacySecurePrefs.open(context, legacyFileName) ?: return null
        val value = try {
            legacy.getString(name, null)
        } catch (e: Exception) {
            null
        } ?: return null
        if (!putString(name, value)) return null
        legacy.edit().remove(name).commit()
        if (legacy.all.isEmpty()) LegacySecurePrefs.delete(context, legacyFileName)
        return value
    }

    companion object {
        private const val KEY_ALIAS = "chatx_secure_store_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128

        /**
         * Opens the store named [name]. [legacyFileName] is the old EncryptedSharedPreferences
         * file whose values are moved over on first read. Returns null if the Keystore cannot be
         * used; callers must then keep data off the disk instead of falling back to plain text.
         */
        fun open(context: Context, name: String, legacyFileName: String = name): SecureStore? {
            val app = context.applicationContext
            // Keystore access can fail briefly (for example right after boot), so try a few times.
            repeat(3) { attempt ->
                try {
                    val prefs = app.getSharedPreferences("${name}_v2", Context.MODE_PRIVATE)
                    return SecureStore(app, prefs, loadOrCreateKey(), legacyFileName)
                } catch (e: Exception) {
                    if (attempt < 2) Thread.sleep(300)
                }
            }
            return null
        }

        private fun loadOrCreateKey(): SecretKey {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            try {
                (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
            } catch (e: UnrecoverableKeyException) {
                // The key was invalidated (for example after a lock screen reset): start a new one.
                keyStore.deleteEntry(KEY_ALIAS)
            }
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            generator.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            return generator.generateKey()
        }
    }
}
