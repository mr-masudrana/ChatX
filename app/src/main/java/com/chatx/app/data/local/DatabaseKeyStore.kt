package com.chatx.app.data.local

import android.content.Context
import android.util.Base64
import com.chatx.app.data.security.SecureStore
import java.security.SecureRandom

/** Result of looking up the passphrase for the encrypted database. */
sealed interface DatabaseKey {
    /** [isNew] is true when the key was just generated, so any existing database file is unreadable. */
    class Available(val bytes: ByteArray, val isNew: Boolean) : DatabaseKey

    /** Encrypted key storage cannot be used; history must not be written to disk. */
    data object Unavailable : DatabaseKey
}

/**
 * Keeps a random 256-bit database passphrase, encrypted with a key held in the Android Keystore.
 * The passphrase never leaves the device and is never derived from user input.
 */
object DatabaseKeyStore {
    private const val FILE_NAME = "chatx_db_key"
    private const val KEY_PASSPHRASE = "passphrase"
    private const val KEY_SIZE_BYTES = 32

    fun load(context: Context): DatabaseKey {
        val store = SecureStore.open(context, FILE_NAME) ?: return DatabaseKey.Unavailable

        // Also finds a passphrase saved by older app versions and moves it over, so the existing
        // database stays readable after the update.
        store.getString(KEY_PASSPHRASE)?.let { stored ->
            val bytes = try {
                Base64.decode(stored, Base64.NO_WRAP)
            } catch (e: IllegalArgumentException) {
                null
            }
            if (bytes != null && bytes.size == KEY_SIZE_BYTES) {
                return DatabaseKey.Available(bytes, isNew = false)
            }
        }

        val fresh = ByteArray(KEY_SIZE_BYTES).also { SecureRandom().nextBytes(it) }
        val saved = store.putString(KEY_PASSPHRASE, Base64.encodeToString(fresh, Base64.NO_WRAP))
        // If the key could not be persisted, a database created with it would be unreadable next launch.
        return if (saved) DatabaseKey.Available(fresh, isNew = true) else DatabaseKey.Unavailable
    }
}
