package com.chatx.app.data.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Reads values written by earlier app versions with EncryptedSharedPreferences, so they can be
 * moved into [SecureStore]. Google deprecated that library (April 2025); nothing new is written
 * here. Remove this file and the security-crypto dependency once old installs have updated.
 */
internal object LegacySecurePrefs {

    /** Opens the old file, or null if it cannot be opened. Never deletes or creates anything. */
    fun open(context: Context, fileName: String): SharedPreferences? {
        val app = context.applicationContext
        // Nothing to migrate on a fresh install: do not create the old key and file for nothing.
        if (!app.getSharedPreferences(fileName, Context.MODE_PRIVATE).all.isNotEmpty()) return null
        return try {
            val masterKey = MasterKey.Builder(app)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                app,
                fileName,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            null
        }
    }

    /** Removes the old file once its content has been copied. */
    fun delete(context: Context, fileName: String) {
        context.applicationContext.deleteSharedPreferences(fileName)
    }
}
