package com.chatx.app.data.crypto

/** A contact's stored identity key (Base64) and whether it changed since the user was told. */
data class StoredIdentity(val key: String, val changed: Boolean)

/**
 * Where the changing parts of the Signal state live: sessions, one-time pre-keys and the
 * identity keys of contacts. Addresses are strings like `<userId>_<deviceId>`.
 *
 * The real implementation is a table in the encrypted on-device database, so a single
 * [transaction] can cover both the key update of a decrypted message and the saving of its
 * text. All methods block: call them off the main thread.
 */
interface SignalStateBackend {
    fun hasSession(address: String): Boolean
    fun session(address: String): ByteArray?
    fun saveSession(address: String, record: ByteArray)
    fun deleteSession(address: String)

    fun preKey(id: Int): ByteArray?
    fun savePreKey(id: Int, record: ByteArray)
    fun removePreKey(id: Int)
    fun allPreKeys(): List<ByteArray>

    fun identity(address: String): StoredIdentity?
    fun saveIdentity(address: String, key: String, changed: Boolean)
    fun clearIdentityChanged(address: String)

    /** Removes all sessions, pre-keys and contact identities of this account. */
    fun clearAll()

    /** Runs [block] so that all its writes happen together or not at all. */
    fun <T> transaction(block: () -> T): T
}
