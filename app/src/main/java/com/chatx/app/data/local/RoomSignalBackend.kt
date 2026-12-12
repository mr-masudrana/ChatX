package com.chatx.app.data.local

import com.chatx.app.data.crypto.SignalStateBackend
import com.chatx.app.data.crypto.StoredIdentity
import java.util.concurrent.Callable

/** Keeps the Signal state of one account in the encrypted on-device database. */
class RoomSignalBackend(
    private val ownerId: String,
    private val db: ChatDatabase
) : SignalStateBackend {

    private val dao: SignalStateDao get() = db.signalDao()

    override fun hasSession(address: String): Boolean = dao.sessionCount(ownerId, address) > 0

    override fun session(address: String): ByteArray? = dao.session(ownerId, address)

    override fun saveSession(address: String, record: ByteArray) {
        dao.putSession(SignalSessionRow(ownerId, address, record))
    }

    override fun deleteSession(address: String) {
        dao.deleteSession(ownerId, address)
    }

    override fun preKey(id: Int): ByteArray? = dao.preKey(ownerId, id)

    override fun savePreKey(id: Int, record: ByteArray) {
        dao.putPreKey(SignalPreKeyRow(ownerId, id, record))
    }

    override fun removePreKey(id: Int) {
        dao.deletePreKey(ownerId, id)
    }

    override fun allPreKeys(): List<ByteArray> = dao.allPreKeys(ownerId)

    override fun identity(address: String): StoredIdentity? =
        dao.identity(ownerId, address)?.let { StoredIdentity(it.identityKey, it.changed) }

    override fun saveIdentity(address: String, key: String, changed: Boolean) {
        dao.putIdentity(SignalIdentityRow(ownerId, address, key, changed))
    }

    override fun clearIdentityChanged(address: String) {
        dao.clearIdentityChanged(ownerId, address)
    }

    override fun clearAll() {
        transaction {
            dao.deleteAllSessions(ownerId)
            dao.deleteAllPreKeys(ownerId)
            dao.deleteAllIdentities(ownerId)
        }
    }

    // Room joins nested calls on the same thread, so message writes made inside [block]
    // belong to the same transaction. An exception rolls everything back.
    override fun <T> transaction(block: () -> T): T = db.runInTransaction(Callable { block() })
}
