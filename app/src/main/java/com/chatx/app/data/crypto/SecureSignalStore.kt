package com.chatx.app.data.crypto

import com.chatx.app.data.security.KeyValueStore
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.InvalidKeyIdException
import org.signal.libsignal.protocol.NoSessionException
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.state.IdentityKeyStore
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.KyberPreKeyStore
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.PreKeyStore
import org.signal.libsignal.protocol.state.SessionRecord
import org.signal.libsignal.protocol.state.SessionStore
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import org.signal.libsignal.protocol.state.SignedPreKeyStore

internal fun addressKey(address: SignalProtocolAddress) = "${address.name}_${address.deviceId}"

/**
 * Signal protocol state for this device.
 *
 * The private identity, the registration id and the signed pre-key are rarely written and stay
 * in the Keystore-backed [keys]. Everything that changes with every message (sessions,
 * one-time pre-keys, contact identities) lives in [state], the encrypted database, so that it
 * can be saved in the same transaction as the message text. Nothing here is sent to the server.
 *
 * Implements the store interfaces that SessionBuilder and SessionCipher need. Limitation for
 * now: one device per user (device id 1). Multi-device comes later.
 */
class SecureSignalStore(
    private val keys: KeyValueStore,
    private val state: SignalStateBackend,
    private val userId: String
) : IdentityKeyStore, PreKeyStore, SignedPreKeyStore, SessionStore, KyberPreKeyStore {

    // ---- identity ----

    override fun getIdentityKeyPair(): IdentityKeyPair =
        IdentityKeyPair(decodeB64(requireValue("identity_$userId")))

    override fun getLocalRegistrationId(): Int =
        requireValue("registration_$userId").toInt()

    // Trust on first use, like Signal's default: the first key seen for a contact is remembered.
    // A changed key (the contact reinstalled the app) is accepted, but remembered as "changed"
    // so the chat can tell the user (see identityChanged). Refusing it would leave the chat
    // permanently broken after a reinstall. Safety-number verification can make this stricter.
    override fun saveIdentity(address: SignalProtocolAddress, identityKey: IdentityKey): Boolean {
        val name = addressKey(address)
        val encoded = encodeB64(identityKey.serialize())
        val previous = state.identity(name)
        val changed = previous != null && previous.key != encoded
        state.saveIdentity(name, encoded, changed = changed || previous?.changed == true)
        return changed
    }

    override fun isTrustedIdentity(
        address: SignalProtocolAddress,
        identityKey: IdentityKey,
        direction: IdentityKeyStore.Direction
    ): Boolean = true

    override fun getIdentity(address: SignalProtocolAddress): IdentityKey? =
        state.identity(addressKey(address))?.let { IdentityKey(decodeB64(it.key)) }

    /** True if this contact's identity key changed since the user last saw the notice. */
    fun identityChanged(address: SignalProtocolAddress): Boolean =
        state.identity(addressKey(address))?.changed == true

    fun clearIdentityChanged(address: SignalProtocolAddress) {
        state.clearIdentityChanged(addressKey(address))
    }

    // ---- one-time pre-keys ----

    override fun loadPreKey(preKeyId: Int): PreKeyRecord =
        state.preKey(preKeyId)?.let { PreKeyRecord(it) }
            ?: throw InvalidKeyIdException("No pre-key with id $preKeyId")

    override fun storePreKey(preKeyId: Int, record: PreKeyRecord) {
        state.savePreKey(preKeyId, record.serialize())
    }

    override fun containsPreKey(preKeyId: Int): Boolean = state.preKey(preKeyId) != null

    override fun removePreKey(preKeyId: Int) {
        state.removePreKey(preKeyId)
    }

    // ---- signed pre-key ----

    override fun loadSignedPreKey(signedPreKeyId: Int): SignedPreKeyRecord {
        val record = SignedPreKeyRecord(decodeB64(requireValue("signed_$userId")))
        if (record.id != signedPreKeyId) throw InvalidKeyIdException("No signed pre-key $signedPreKeyId")
        return record
    }

    override fun loadSignedPreKeys(): List<SignedPreKeyRecord> = listOf(loadSignedPreKey(1))

    override fun storeSignedPreKey(signedPreKeyId: Int, record: SignedPreKeyRecord) {
        keys.putString("signed_$userId", encodeB64(record.serialize()))
    }

    override fun containsSignedPreKey(signedPreKeyId: Int): Boolean =
        keys.getString("signed_$userId")?.let { SignedPreKeyRecord(decodeB64(it)).id == signedPreKeyId } ?: false

    override fun removeSignedPreKey(signedPreKeyId: Int) {
        keys.remove("signed_$userId")
    }

    // ---- post-quantum pre-keys (none are published yet, so the store stays empty) ----

    override fun loadKyberPreKey(kyberPreKeyId: Int): KyberPreKeyRecord =
        throw InvalidKeyIdException("No Kyber pre-key $kyberPreKeyId")

    override fun loadKyberPreKeys(): List<KyberPreKeyRecord> = emptyList()

    override fun storeKyberPreKey(kyberPreKeyId: Int, record: KyberPreKeyRecord) {
    }

    override fun containsKyberPreKey(kyberPreKeyId: Int): Boolean = false

    override fun markKyberPreKeyUsed(kyberPreKeyId: Int) {
    }

    // ---- sessions ----

    override fun loadSession(address: SignalProtocolAddress): SessionRecord =
        state.session(addressKey(address))?.let { SessionRecord(it) } ?: SessionRecord()

    override fun loadExistingSessions(addresses: List<SignalProtocolAddress>): List<SessionRecord> =
        addresses.map { address ->
            state.session(addressKey(address))?.let { SessionRecord(it) }
                ?: throw NoSessionException("No session for ${address.name}")
        }

    override fun getSubDeviceSessions(name: String): List<Int> = emptyList()

    override fun storeSession(address: SignalProtocolAddress, record: SessionRecord) {
        state.saveSession(addressKey(address), record.serialize())
    }

    override fun containsSession(address: SignalProtocolAddress): Boolean =
        state.hasSession(addressKey(address))

    override fun deleteSession(address: SignalProtocolAddress) {
        state.deleteSession(addressKey(address))
    }

    override fun deleteAllSessions(name: String) {
        state.deleteSession(addressKey(SignalProtocolAddress(name, 1)))
    }

    // ---- helpers ----

    private fun requireValue(name: String): String =
        keys.getString(name) ?: throw IllegalStateException("Missing encryption key: $name")
}
