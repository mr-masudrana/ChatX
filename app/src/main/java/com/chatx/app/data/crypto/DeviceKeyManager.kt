package com.chatx.app.data.crypto

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** When fewer one-time pre-keys than this are left on the server, a new batch is published. */
private const val LOW_WATERMARK = 10

/** Result of my_prekey_count() (0018). */
@Serializable
private data class PrekeyCountRow(
    @SerialName("available") val available: Int
)

/**
 * Creates this device's encryption keys and publishes the public parts to the server.
 *
 * Private keys never leave the device: the identity and signed pre-key stay in the
 * Keystore-backed store, one-time pre-keys in the encrypted database (see [SignalStoreProvider]).
 * The server receives public keys only (see 0016_device_keys.sql). One-time pre-keys are topped
 * up whenever the server's supply runs low (see 0018).
 */
@Singleton
class DeviceKeyManager @Inject constructor(
    private val client: SupabaseClient,
    private val provider: SignalStoreProvider
) {
    /** Creates keys on first use, publishes them once, and tops up one-time pre-keys. */
    suspend fun ensurePublished() = withContext(Dispatchers.IO) {
        val userId = client.auth.currentUserOrNull()?.id ?: return@withContext
        val access = provider.open(userId)
            ?: throw IllegalStateException("Secure key storage is unavailable.")
        val keys = access.keys

        val deviceId = synchronized(CryptoLock) {
            val id = keys.getString("device_$userId") ?: UUID.randomUUID().toString().also {
                keys.putString("device_$userId", it)
            }
            if (keys.getString("identity_$userId") == null) {
                DeviceKeyGenerator.generate(userId, keys, access.backend)
            }
            id
        }

        if (keys.getString("published2_$userId") != "1") {
            val all = synchronized(CryptoLock) { access.backend.allPreKeys().map { PreKeyRecord(it) } }
            publish(userId, deviceId, access, all)
            keys.putString("published2_$userId", "1")
        }
        replenishIfLow(userId, deviceId, access)
    }

    /**
     * Publishes a new batch when the server's supply of unused one-time pre-keys is low.
     * New keys get fresh ids and are stored on this device BEFORE they are published.
     */
    private suspend fun replenishIfLow(userId: String, deviceId: String, access: SignalAccess) {
        val available = client.postgrest
            .rpc("my_prekey_count", buildJsonObject { put("p_device_id", deviceId) })
            .decodeList<PrekeyCountRow>()
            .firstOrNull()?.available ?: return
        if (available >= LOW_WATERMARK) return

        val fresh = synchronized(CryptoLock) {
            DeviceKeyGenerator.newOneTimeKeys(userId, access.keys, access.backend)
        }
        publish(userId, deviceId, access, fresh)
    }

    private suspend fun publish(
        userId: String,
        deviceId: String,
        access: SignalAccess,
        oneTime: List<PreKeyRecord>
    ) {
        val keys = access.keys
        val identity = IdentityKeyPair(decodeB64(keys.getString("identity_$userId")!!))
        val signed = SignedPreKeyRecord(decodeB64(keys.getString("signed_$userId")!!))

        val oneTimeJson: JsonArray = buildJsonArray {
            oneTime.forEach { key ->
                add(
                    buildJsonObject {
                        put("id", key.id)
                        put("key", encodeB64(key.keyPair.publicKey.serialize()))
                    }
                )
            }
        }

        client.postgrest.rpc(
            "publish_device_keys",
            buildJsonObject {
                put("p_device_id", deviceId)
                put("p_identity_key", encodeB64(identity.publicKey.serialize()))
                put("p_signed_prekey_id", signed.id)
                put("p_signed_prekey", encodeB64(signed.keyPair.publicKey.serialize()))
                put("p_signed_prekey_signature", encodeB64(signed.signature))
                put("p_one_time_prekeys", oneTimeJson)
                put("p_registration_id", keys.getString("registration_$userId")!!.toInt())
            }
        )
    }
}
