package com.chatx.app.data.crypto

import com.chatx.app.data.security.KeyValueStore
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.ecc.Curve
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import org.signal.libsignal.protocol.util.KeyHelper

internal const val ONE_TIME_PREKEY_BATCH = 50

/** Creates key material. Pure logic, no Android classes, so it can be unit tested. */
internal object DeviceKeyGenerator {

    /** Creates a complete new set of keys for [userId], replacing anything stored before. */
    fun generate(userId: String, keys: KeyValueStore, state: SignalStateBackend) {
        val identity = IdentityKeyPair.generate()
        val signedKeyPair = Curve.generateKeyPair()
        val signature = identity.privateKey.calculateSignature(signedKeyPair.publicKey.serialize())
        val signed = SignedPreKeyRecord(1, System.currentTimeMillis(), signedKeyPair, signature)
        val oneTime = (1..ONE_TIME_PREKEY_BATCH).map { PreKeyRecord(it, Curve.generateKeyPair()) }

        // Old sessions, pre-keys and contact identities belong to the old identity.
        state.transaction {
            state.clearAll()
            oneTime.forEach { state.savePreKey(it.id, it.serialize()) }
        }

        // New keys must be published again, even if an older publish flag survived.
        keys.remove("published2_$userId")
        keys.putString("registration_$userId", KeyHelper.generateRegistrationId(false).toString())
        keys.putString("signed_$userId", encodeB64(signed.serialize()))
        keys.putString("otk_next_$userId", (ONE_TIME_PREKEY_BATCH + 1).toString())
        // Written last: if an earlier step failed, the next launch starts over cleanly.
        keys.putString("identity_$userId", encodeB64(identity.serialize()))
    }

    /** Creates and stores a new batch of one-time pre-keys with fresh ids. */
    fun newOneTimeKeys(userId: String, keys: KeyValueStore, state: SignalStateBackend): List<PreKeyRecord> {
        val first = keys.getString("otk_next_$userId")?.toIntOrNull() ?: (ONE_TIME_PREKEY_BATCH + 1)
        val batch = (first until first + ONE_TIME_PREKEY_BATCH).map { PreKeyRecord(it, Curve.generateKeyPair()) }
        // Stored before they are ever published, so a message that uses one can be decrypted.
        state.transaction { batch.forEach { state.savePreKey(it.id, it.serialize()) } }
        if (!keys.putString("otk_next_$userId", (first + ONE_TIME_PREKEY_BATCH).toString())) {
            throw IllegalStateException("Could not store the pre-key counter.")
        }
        return batch
    }
}
