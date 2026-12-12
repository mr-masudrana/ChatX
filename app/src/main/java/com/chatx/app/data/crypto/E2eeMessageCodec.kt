package com.chatx.app.data.crypto

import android.content.Context
import com.chatx.app.data.security.SecureStore
import dagger.hilt.android.qualifiers.ApplicationContext
import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.message.CiphertextMessage
import org.signal.libsignal.protocol.message.PreKeySignalMessage
import org.signal.libsignal.protocol.message.SignalMessage
import javax.inject.Inject
import javax.inject.Singleton

/** Marks an encrypted message body. Anything without it is treated as plaintext. */
const val E2EE_PREFIX = "e2ee1:"

/**
 * Turns plaintext into the encrypted body that is sent, and back again.
 *
 * Body format: `e2ee1:<message type>:<base64 ciphertext>`.
 * Encrypt needs an existing session with the peer. Decrypt works only once per message:
 * the ratchet refuses the same message twice, so callers must keep the plaintext they get.
 */
@Singleton
class E2eeMessageCodec @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val store: SecureStore? by lazy { SecureStore.open(context, FILE_NAME) }

    fun isEncrypted(body: String): Boolean = body.startsWith(E2EE_PREFIX)

    /** Returns the encrypted body, or null if there is no session with [peerId] yet. */
    fun encrypt(me: String, peerId: String, plaintext: String): String? {
        val secure = store ?: return null
        return try {
            val signal = SecureSignalStore(secure, me)
            val address = SignalProtocolAddress(peerId, 1)
            if (!signal.containsSession(address)) return null
            val cipher = SessionCipher(signal, signal, signal, signal, signal, address)
            val message = cipher.encrypt(plaintext.toByteArray(Charsets.UTF_8))
            E2EE_PREFIX + message.type + ":" + encodeB64(message.serialize())
        } catch (e: Exception) {
            null
        }
    }

    /** Returns the plaintext, or null if the body is not encrypted or cannot be decrypted. */
    fun decrypt(me: String, senderId: String, body: String): String? {
        if (!isEncrypted(body)) return null
        val secure = store ?: return null
        return try {
            val parts = body.removePrefix(E2EE_PREFIX).split(":", limit = 2)
            if (parts.size != 2) return null
            val type = parts[0].toInt()
            val bytes = decodeB64(parts[1])
            val signal = SecureSignalStore(secure, me)
            val address = SignalProtocolAddress(senderId, 1)
            val cipher = SessionCipher(signal, signal, signal, signal, signal, address)
            val plain = when (type) {
                CiphertextMessage.PREKEY_TYPE -> cipher.decrypt(PreKeySignalMessage(bytes))
                CiphertextMessage.WHISPER_TYPE -> cipher.decrypt(SignalMessage(bytes))
                else -> return null
            }
            String(plain, Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    private companion object {
        const val FILE_NAME = "chatx_e2ee_keys"
    }
}
