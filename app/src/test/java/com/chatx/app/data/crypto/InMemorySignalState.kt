package com.chatx.app.data.crypto

import com.chatx.app.data.security.KeyValueStore

/** Plain in-memory key-value store for tests. */
class InMemoryKeyValueStore : KeyValueStore {
    val values = linkedMapOf<String, String>()
    override fun getString(name: String): String? = values[name]
    override fun putString(name: String, value: String): Boolean {
        values[name] = value
        return true
    }
    override fun remove(name: String) {
        values.remove(name)
    }
    override fun namesWithPrefix(prefix: String): List<String> = values.keys.filter { it.startsWith(prefix) }
}

/** In-memory Signal state with a real rollback, to test transaction behaviour. */
class InMemorySignalState : SignalStateBackend {
    private var sessions = mutableMapOf<String, ByteArray>()
    private var preKeys = sortedMapOf<Int, ByteArray>()
    private var identities = mutableMapOf<String, StoredIdentity>()

    override fun hasSession(address: String) = sessions.containsKey(address)
    override fun session(address: String) = sessions[address]
    override fun saveSession(address: String, record: ByteArray) {
        sessions[address] = record
    }
    override fun deleteSession(address: String) {
        sessions.remove(address)
    }

    override fun preKey(id: Int) = preKeys[id]
    override fun savePreKey(id: Int, record: ByteArray) {
        preKeys[id] = record
    }
    override fun removePreKey(id: Int) {
        preKeys.remove(id)
    }
    override fun allPreKeys(): List<ByteArray> = preKeys.values.toList()

    override fun identity(address: String) = identities[address]
    override fun saveIdentity(address: String, key: String, changed: Boolean) {
        identities[address] = StoredIdentity(key, changed)
    }
    override fun clearIdentityChanged(address: String) {
        identities[address]?.let { identities[address] = it.copy(changed = false) }
    }

    override fun clearAll() {
        sessions.clear()
        preKeys.clear()
        identities.clear()
    }

    override fun <T> transaction(block: () -> T): T {
        val s = HashMap(sessions)
        val p = java.util.TreeMap(preKeys)
        val i = HashMap(identities)
        return try {
            block()
        } catch (e: Throwable) {
            sessions = s
            preKeys = p
            identities = i
            throw e
        }
    }

    fun preKeyCount() = preKeys.size
}
