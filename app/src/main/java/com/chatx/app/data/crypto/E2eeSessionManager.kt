package com.chatx.app.data.crypto

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.signal.libsignal.protocol.SignalProtocolAddress
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** One device's public bundle, as returned by claim_prekey_bundles(). */
@Serializable
data class PreKeyBundleRow(
    @SerialName("device_id") val deviceId: String,
    @SerialName("registration_id") val registrationId: Int? = null,
    @SerialName("identity_key") val identityKey: String,
    @SerialName("signed_prekey_id") val signedPreKeyId: Int,
    @SerialName("signed_prekey") val signedPreKey: String,
    @SerialName("signed_prekey_signature") val signedPreKeySignature: String,
    @SerialName("one_time_prekey_id") val oneTimePreKeyId: Int? = null,
    @SerialName("one_time_prekey") val oneTimePreKey: String? = null
)

/** The other person's current public identity key, from peer_identity_key() (0018). */
@Serializable
private data class PeerIdentityRow(
    @SerialName("identity_key") val identityKey: String
)

/**
 * Starts an encrypted session with another user and keeps it in step with the server.
 *
 * Before reusing a stored session, the other person's current identity key is compared with the
 * one this session was built for. If they differ (the contact reinstalled the app or lost their
 * keys), the stale session is dropped and a new one is built from a fresh bundle. Without this,
 * messages would be encrypted for keys the contact no longer has and could never be read.
 *
 * All methods switch to a background thread themselves (the state lives in the database).
 */
@Singleton
class E2eeSessionManager @Inject constructor(
    private val client: SupabaseClient,
    private val provider: SignalStoreProvider
) {
    // When each contact was last compared with the server (in memory only).
    private val lastChecked = ConcurrentHashMap<String, Long>()

    /**
     * Makes sure a session with [otherUserId] exists and matches the contact's current keys.
     * With [maxAgeMs] > 0, a check done that recently is not repeated (used before every send).
     */
    suspend fun ensureSession(otherUserId: String, maxAgeMs: Long = 0L) = withContext(Dispatchers.IO) {
        val me = client.auth.currentUserOrNull()?.id ?: return@withContext
        val access = provider.open(me) ?: return@withContext
        val signal = access.store
        val address = SignalProtocolAddress(otherUserId, 1)

        val hasSession = synchronized(CryptoLock) { signal.containsSession(address) }
        val cacheKey = "$me:$otherUserId"
        val last = lastChecked[cacheKey]
        if (hasSession && maxAgeMs > 0 && last != null && System.currentTimeMillis() - last < maxAgeMs) {
            return@withContext
        }

        // 1. The contact's current identity key. Cheap: no pre-key is used up.
        val currentIdentity = client.postgrest
            .rpc("peer_identity_key", buildJsonObject { put("p_user_id", otherUserId) })
            .decodeList<PeerIdentityRow>()
            .firstOrNull()?.identityKey
            ?: return@withContext // the other user has no keys published yet

        if (hasSession) {
            val trusted = synchronized(CryptoLock) {
                signal.getIdentity(address)?.let { encodeB64(it.serialize()) }
            }
            if (trusted == null || trusted == currentIdentity) {
                lastChecked[cacheKey] = System.currentTimeMillis()
                return@withContext
            }
            // The contact's keys changed: the stored session is useless. Drop it and start over.
            synchronized(CryptoLock) { signal.deleteSession(address) }
        }

        // 2. Build a new session from a fresh bundle.
        val row = client.postgrest
            .rpc("claim_prekey_bundles", buildJsonObject { put("p_user_id", otherUserId) })
            .decodeList<PreKeyBundleRow>()
            .firstOrNull() ?: return@withContext

        val built = synchronized(CryptoLock) {
            access.backend.transaction {
                // A session may have been created meanwhile by the other person's first message.
                // Never replace a live one.
                if (signal.containsSession(address)) true else SessionBootstrap.process(signal, address, row)
            }
        }
        if (built) lastChecked[cacheKey] = System.currentTimeMillis()
    }

    /** True if the contact's identity key changed and the user has not been told yet. */
    suspend fun identityChanged(otherUserId: String): Boolean = withContext(Dispatchers.IO) {
        val me = client.auth.currentUserOrNull()?.id ?: return@withContext false
        val access = provider.open(me) ?: return@withContext false
        synchronized(CryptoLock) { access.store.identityChanged(SignalProtocolAddress(otherUserId, 1)) }
    }

    /** Call after the user has been shown the "security code changed" notice. */
    suspend fun acknowledgeIdentityChange(otherUserId: String) = withContext(Dispatchers.IO) {
        val me = client.auth.currentUserOrNull()?.id ?: return@withContext
        val access = provider.open(me) ?: return@withContext
        synchronized(CryptoLock) { access.store.clearIdentityChanged(SignalProtocolAddress(otherUserId, 1)) }
    }
}
