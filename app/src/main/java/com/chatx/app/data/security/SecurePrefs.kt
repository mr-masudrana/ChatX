package com.chatx.app.data.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Opens EncryptedSharedPreferences (key held in the Android Keystore). */
object SecurePrefs {

    /**
     * Returns the encrypted preferences file, or null if it cannot be opened.
     * A file that cannot be decrypted (for example after a Keystore reset) is deleted once and
     * recreated empty. Never falls back to plain-text storage.
     */
    fun open(context: Context, fileName: String): SharedPreferences? {
        val app = context.applicationContext
        return create(app, fileName) ?: run {
            app.deleteSharedPreferences(fileName)
            create(app, fileName)
        }
    }

    private fun create(context: Context, fileName: String): SharedPreferences? = try {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            fileName,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (e: Exception) {
        null
    }
}
