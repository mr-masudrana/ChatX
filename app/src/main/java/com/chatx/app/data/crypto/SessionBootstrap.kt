package com.chatx.app.data.crypto

import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.SessionBuilder
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.ecc.Curve
import org.signal.libsignal.protocol.state.PreKeyBundle

internal object SessionBootstrap {

    /**
     * Builds a session with [address] from the contact's public bundle. Returns false if the
     * bundle cannot be used (published by an older app version without a registration id).
     * The caller holds [CryptoLock] and a state transaction.
     */
    fun process(store: SecureSignalStore, address: SignalProtocolAddress, row: PreKeyBundleRow): Boolean {
        val registrationId = row.registrationId ?: return false
        val bundle = PreKeyBundle(
            registrationId,
            1,
            row.oneTimePreKeyId ?: PreKeyBundle.NULL_PRE_KEY_ID,
            row.oneTimePreKey?.let { Curve.decodePoint(decodeB64(it), 0) },
            row.signedPreKeyId,
            Curve.decodePoint(decodeB64(row.signedPreKey), 0),
            decodeB64(row.signedPreKeySignature),
            IdentityKey(decodeB64(row.identityKey))
        )
        SessionBuilder(store, store, store, store, address).process(bundle)
        return true
    }
}
