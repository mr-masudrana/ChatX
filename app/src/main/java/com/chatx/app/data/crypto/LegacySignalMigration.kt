package com.chatx.app.data.crypto

import com.chatx.app.data.security.KeyValueStore
import org.signal.libsignal.protocol.state.PreKeyRecord

/**
 * Copies Signal state saved by older app versions (sessions, contact identities and one-time
 * pre-keys as encrypted key-value entries) into the database. Runs once per account.
 *
 * Order matters: copy first, then set the "done" flag, then delete the old entries. If the app
 * dies in between, the worst case is a harmless repeat of the copy before the flag was set.
 */
internal object LegacySignalMigration {

    private fun doneFlag(userId: String) = "signal_db_$userId"

    fun migrate(userId: String, keys: KeyValueStore, state: SignalStateBackend) {
        if (keys.getString(doneFlag(userId)) == "1") return

        val sessionPrefix = "session_${userId}_"
        val trustedPrefix = "trusted_${userId}_"
        val changedPrefix = "identity_changed_${userId}_"
        val oneTimeName = "one_time_$userId"

        // Old sessions are named session_<me>_<peer>_<device>. A short "1" value under
        // session_<me>_<peer> was only a "session exists" marker, not a session.
        val sessionNames = keys.namesWithPrefix(sessionPrefix)
        val sessions = sessionNames.mapNotNull { name ->
            if (!name.endsWith("_1")) return@mapNotNull null
            val value = keys.getString(name) ?: return@mapNotNull null
            if (value == "1") return@mapNotNull null
            Triple(name, name.removePrefix(sessionPrefix).removeSuffix("_1") + "_1", decodeB64(value))
        }
        val identities = keys.namesWithPrefix(trustedPrefix).mapNotNull { name ->
            if (!name.endsWith("_1")) return@mapNotNull null
            val value = keys.getString(name) ?: return@mapNotNull null
            val peer = name.removePrefix(trustedPrefix).removeSuffix("_1")
            Triple(name, "${peer}_1", value) to (keys.getString("$changedPrefix${peer}_1") == "1")
        }
        val preKeys = keys.getString(oneTimeName)
            ?.split(",")
            ?.filter { it.isNotBlank() }
            ?.map { decodeB64(it) }
            ?: emptyList()

        state.transaction {
            sessions.forEach { (_, address, record) -> state.saveSession(address, record) }
            identities.forEach { (entry, changed) -> state.saveIdentity(entry.second, entry.third, changed) }
            preKeys.forEach { record -> state.savePreKey(PreKeyRecord(record).id, record) }
        }

        if (!keys.putString(doneFlag(userId), "1")) {
            throw IllegalStateException("Could not mark the Signal state as moved.")
        }

        sessionNames.forEach { keys.remove(it) } // sessions and the old "exists" markers
        identities.forEach { (entry, _) ->
            keys.remove(entry.first)
            keys.remove("$changedPrefix${entry.second}")
        }
        keys.remove(oneTimeName)
    }
}
