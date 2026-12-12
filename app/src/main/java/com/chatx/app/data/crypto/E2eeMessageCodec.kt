package com.chatx.app.data.crypto

import javax.inject.Inject
import javax.inject.Singleton

/** Marks an encrypted message body. Anything without it is treated as plaintext. */
const val E2EE_PREFIX = "e2ee1:"

/**
 * Turns plaintext into the encrypted body that is sent, and back again.
 *
 * Body format: `e2ee1:<message type>:<base64 ciphertext>`.
 * Encrypt needs an existing session with the peer. A message can be decrypted only once: the
 * ratchet refuses it a second time. That is why [decryptAndStore] saves the plaintext in the
 * same database transaction as the key update. If the app dies in between, both are undone and
 * the message is simply decrypted again next time.
 *
 * Every call takes [CryptoLock] first and the database transaction second, always in that order.
 * These methods block and may create the database: call them off the main thread.
 */
@Singleton
class E2eeMessageCodec @Inject constructor(
    private val provider: SignalStoreProvider
) {
    fun isEncrypted(body: String): Boolean = body.startsWith(E2EE_PREFIX)

    /** Returns the encrypted body, or null if there is no session with [peerId] yet. */
    fun encrypt(me: String, peerId: String, plaintext: String): String? {
        val access = open(me) ?: return null
        return try {
            synchronized(CryptoLock) {
                access.backend.transaction { SignalCipher.encrypt(access.store, peerId, plaintext) }
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Returns the plaintext, or null if the body is not encrypted or cannot be decrypted.
     * [persist] receives the plaintext and runs inside the same transaction as the key update;
     * if it throws, the key update is undone and null is returned.
     */
    fun decryptAndStore(me: String, senderId: String, body: String, persist: (String) -> Unit): String? {
        if (!isEncrypted(body)) return null
        val access = open(me) ?: return null
        return try {
            synchronized(CryptoLock) {
                access.backend.transaction {
                    val plain = SignalCipher.decrypt(access.store, senderId, body)
                    persist(plain)
                    plain
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    fun decrypt(me: String, senderId: String, body: String): String? =
        decryptAndStore(me, senderId, body) { }

    private fun open(me: String): SignalAccess? = try {
        provider.open(me)
    } catch (e: Exception) {
        null
    }
}
