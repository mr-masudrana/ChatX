package com.chatx.app.data.crypto

import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.message.CiphertextMessage
import org.signal.libsignal.protocol.message.PreKeySignalMessage
import org.signal.libsignal.protocol.message.SignalMessage

/**
 * The encrypt and decrypt steps, without locking, storage choice or Android classes.
 * Callers hold [CryptoLock] and a state transaction around them.
 */
internal object SignalCipher {

    /** Returns the encrypted body, or null if there is no session with [peerId] yet. */
    fun encrypt(store: SecureSignalStore, peerId: String, plaintext: String): String? {
        val address = SignalProtocolAddress(peerId, 1)
        if (!store.containsSession(address)) return null
        val cipher = SessionCipher(store, store, store, store, store, address)
        val message = cipher.encrypt(plaintext.toByteArray(Charsets.UTF_8))
        return E2EE_PREFIX + message.type + ":" + encodeB64(message.serialize())
    }

    /**
     * Returns the plaintext. Throws if the body is malformed or cannot be decrypted (wrong
     * keys, a message already decrypted once, ...). The caller rolls its transaction back then.
     */
    fun decrypt(store: SecureSignalStore, senderId: String, body: String): String {
        require(body.startsWith(E2EE_PREFIX)) { "Not an encrypted body" }
        val parts = body.removePrefix(E2EE_PREFIX).split(":", limit = 2)
        require(parts.size == 2) { "Malformed encrypted body" }
        val type = parts[0].toInt()
        val bytes = decodeB64(parts[1])
        val address = SignalProtocolAddress(senderId, 1)
        val cipher = SessionCipher(store, store, store, store, store, address)
        val plain = when (type) {
            CiphertextMessage.PREKEY_TYPE -> cipher.decrypt(PreKeySignalMessage(bytes))
            CiphertextMessage.WHISPER_TYPE -> cipher.decrypt(SignalMessage(bytes))
            else -> throw IllegalArgumentException("Unknown message type $type")
        }
        return String(plain, Charsets.UTF_8)
    }
}
