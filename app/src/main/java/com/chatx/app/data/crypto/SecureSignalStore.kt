package com.chatx.app.data.crypto

import android.util.Base64
import com.chatx.app.data.security.SecureStore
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

/**
 * Signal protocol state for this device, kept in the Keystore-backed [SecureStore].
 * Every value is encrypted at rest. Nothing here is sent to the server.
 *
 * Implements the four store interfaces that SessionBuilder needs. Limitation for now:
 * one device per user (device id 1). Multi-device comes later.
 */
class SecureSignalStore(
    private val secure: SecureStore,
    private val userId: String
) : IdentityKeyStore, PreKeyStore, SignedPreKeyStore, SessionStore, KyberPreKeyStore {

    // ---- identity ----

    override fun getIdentityKeyPair(): IdentityKeyPair =
        IdentityKeyPair(decodeB64(requireValue("identity_$userId")))

    override fun getLocalRegistrationId(): Int =
        requireValue("registration_$userId").toInt()

    // Trust on first use: the first key seen for a contact is trusted. A changed key is reported.
    override fun saveIdentity(address: SignalProtocolAddress, identityKey: IdentityKey): Boolean {
        val name = trustKey(address)
        val encoded = encodeB64(identityKey.serialize())
        val previous = secure.getString(name)
        secure.putString(name, encoded)
        return previous != null && previous != encoded
    }

    override fun isTrustedIdentity(
        address: SignalProtocolAddress,
        identityKey: IdentityKey,
        direction: IdentityKeyStore.Direction
    ): Boolean {
        val stored = secure.getString(trustKey(address)) ?: return true
        return stored == encodeB64(identityKey.serialize())
    }

    override fun getIdentity(address: SignalProtocolAddress): IdentityKey? =
        secure.getString(trustKey(address))?.let { IdentityKey(decodeB64(it)) }

    // ---- one-time pre-keys ----

    override fun loadPreKey(preKeyId: Int): PreKeyRecord =
        oneTimeKeys().firstOrNull { it.id == preKeyId }
            ?: throw InvalidKeyIdException("No pre-key with id $preKeyId")

    override fun storePreKey(preKeyId: Int, record: PreKeyRecord) {
        saveOneTimeKeys(oneTimeKeys().filter { it.id != preKeyId } + record)
    }

    override fun containsPreKey(preKeyId: Int): Boolean =
        oneTimeKeys().any { it.id == preKeyId }

    override fun removePreKey(preKeyId: Int) {
        saveOneTimeKeys(oneTimeKeys().filter { it.id != preKeyId })
    }

    // ---- signed pre-key ----

    override fun loadSignedPreKey(signedPreKeyId: Int): SignedPreKeyRecord {
        val record = SignedPreKeyRecord(decodeB64(requireValue("signed_$userId")))
        if (record.id != signedPreKeyId) throw InvalidKeyIdException("No signed pre-key $signedPreKeyId")
        return record
    }

    override fun loadSignedPreKeys(): List<SignedPreKeyRecord> = listOf(loadSignedPreKey(1))

    override fun storeSignedPreKey(signedPreKeyId: Int, record: SignedPreKeyRecord) {
        secure.putString("signed_$userId", encodeB64(record.serialize()))
    }

    override fun containsSignedPreKey(signedPreKeyId: Int): Boolean =
        secure.getString("signed_$userId")?.let { SignedPreKeyRecord(decodeB64(it)).id == signedPreKeyId } ?: false

    override fun removeSignedPreKey(signedPreKeyId: Int) {
        secure.remove("signed_$userId")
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
        secure.getString(sessionKey(address))?.let { SessionRecord(decodeB64(it)) } ?: SessionRecord()

    override fun loadExistingSessions(addresses: List<SignalProtocolAddress>): List<SessionRecord> =
        addresses.map { address ->
            secure.getString(sessionKey(address))?.let { SessionRecord(decodeB64(it)) }
                ?: throw NoSessionException("No session for ${address.name}")
        }

    override fun getSubDeviceSessions(name: String): List<Int> = emptyList()

    override fun storeSession(address: SignalProtocolAddress, record: SessionRecord) {
        secure.putString(sessionKey(address), encodeB64(record.serialize()))
    }

    override fun containsSession(address: SignalProtocolAddress): Boolean =
        secure.getString(sessionKey(address)) != null

    override fun deleteSession(address: SignalProtocolAddress) {
        secure.remove(sessionKey(address))
    }

    override fun deleteAllSessions(name: String) {
        secure.remove(sessionKey(SignalProtocolAddress(name, 1)))
    }

    // ---- helpers ----

    private fun oneTimeKeys(): List<PreKeyRecord> =
        secure.getString("one_time_$userId")
            ?.split(",")
            ?.filter { it.isNotBlank() }
            ?.map { PreKeyRecord(decodeB64(it)) }
            ?: emptyList()

    private fun saveOneTimeKeys(keys: List<PreKeyRecord>) {
        secure.putString("one_time_$userId", keys.joinToString(",") { encodeB64(it.serialize()) })
    }

    private fun trustKey(address: SignalProtocolAddress) = "trusted_${userId}_${address.name}_${address.deviceId}"

    private fun sessionKey(address: SignalProtocolAddress) = "session_${userId}_${address.name}_${address.deviceId}"

    private fun requireValue(name: String): String =
        secure.getString(name) ?: throw IllegalStateException("Missing encryption key: $name")
}

internal fun encodeB64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

internal fun decodeB64(text: String): ByteArray = Base64.decode(text, Base64.NO_WRAP)
