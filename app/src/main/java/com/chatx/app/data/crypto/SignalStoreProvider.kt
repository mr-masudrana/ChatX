package com.chatx.app.data.crypto

import android.content.Context
import com.chatx.app.data.local.ChatDatabase
import com.chatx.app.data.local.ChatDatabaseFactory
import com.chatx.app.data.local.RoomSignalBackend
import com.chatx.app.data.security.KeyValueStore
import com.chatx.app.data.security.SecureStore
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

private const val KEYS_FILE_NAME = "chatx_e2ee_keys"

/** Everything the encryption code needs for one account. */
class SignalAccess internal constructor(
    val keys: KeyValueStore,
    val backend: SignalStateBackend,
    val store: SecureSignalStore
)

/**
 * Opens the Signal state of an account: private keys from the Keystore-backed store, changing
 * state from the encrypted database. Blocking (it may create the database): call it off the
 * main thread. Returns null when no secure, persistent storage exists, in which case nothing
 * is encrypted or decrypted rather than keeping keys where they could be lost.
 */
@Singleton
class SignalStoreProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: Lazy<ChatDatabase>
) {
    private val keys: SecureStore? by lazy { SecureStore.open(context, KEYS_FILE_NAME) }

    private val migrationLock = Any()
    private val migrated = HashSet<String>()

    fun open(userId: String): SignalAccess? {
        val kv = keys ?: return null
        val db = database.get()
        if (!ChatDatabaseFactory.isPersistent) return null
        val backend = RoomSignalBackend(userId, db)

        synchronized(migrationLock) {
            if (userId !in migrated) {
                try {
                    LegacySignalMigration.migrate(userId, kv, backend)
                } catch (e: Exception) {
                    return null // tried again the next time
                }
                migrated.add(userId)
            }
        }
        return SignalAccess(kv, backend, SecureSignalStore(kv, backend, userId))
    }
}
