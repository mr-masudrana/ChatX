package com.chatx.app.data.crypto

import android.content.Context
import android.util.Base64
import com.chatx.app.data.security.SecureStore
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.ecc.Curve
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import org.signal.libsignal.protocol.util.KeyHelper
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private const val FILE_NAME = "chatx_e2ee_keys"
private const val ONE_TIME_PREKEY_BATCH = 50

/**
 * Creates this device's encryption keys and publishes the public parts to the server.
 *
 * Private keys are stored only in [SecureStore] (Keystore-encrypted, on this device).
 * The server receives public keys and one-time pre-keys (see 0016_device_keys.sql).
 * Nothing is encrypted yet: messages still go through the plaintext path until the
 * session step is added.
 */
@Singleton
class DeviceKeyManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: SupabaseClient
) {
    private val store: SecureStore? by lazy { SecureStore.open(context, FILE_NAME) }

    /** Creates keys on first use, then publishes their public parts once per user. */
    suspend fun ensurePublished() {
        val userId = client.auth.currentUserOrNull()?.id ?: return
        val secure = store ?: throw IllegalStateException("Secure key storage is unavailable.")

        val deviceId = secure.getString("device_$userId") ?: UUID.randomUUID().toString().also {
            secure.putString("device_$userId", it)
        }
        if (secure.getString("identity_$userId") == null) {
            generateKeys(userId, secure)
        }
        if (secure.getString("published2_$userId") == "1") return

        publish(userId, deviceId, secure)
        secure.putString("published2_$userId", "1")
    }

    private fun generateKeys(userId: String, secure: SecureStore) {
        val identity = IdentityKeyPair.generate()
        val signedKeyPair = Curve.generateKeyPair()
        val signature = identity.privateKey.calculateSignature(signedKeyPair.publicKey.serialize())
        val signed = SignedPreKeyRecord(1, System.currentTimeMillis(), signedKeyPair, signature)
        val oneTime = (1..ONE_TIME_PREKEY_BATCH).map { PreKeyRecord(it, Curve.generateKeyPair()) }

        secure.putString("registration_$userId", KeyHelper.generateRegistrationId(false).toString())
        secure.putString("signed_$userId", encode(signed.serialize()))
        secure.putString("one_time_$userId", oneTime.joinToString(",") { encode(it.serialize()) })
        // Written last: if an earlier step failed, the next launch starts over cleanly.
        secure.putString("identity_$userId", encode(identity.serialize()))
    }

    private suspend fun publish(userId: String, deviceId: String, secure: SecureStore) {
        val identity = IdentityKeyPair(decode(secure.getString("identity_$userId")!!))
        val signed = SignedPreKeyRecord(decode(secure.getString("signed_$userId")!!))
        val oneTime = secure.getString("one_time_$userId")!!
            .split(",")
            .map { PreKeyRecord(decode(it)) }

        val oneTimeJson: JsonArray = buildJsonArray {
            oneTime.forEach { key ->
                add(
                    buildJsonObject {
                        put("id", key.id)
                        put("key", encode(key.keyPair.publicKey.serialize()))
                    }
                )
            }
        }

        client.postgrest.rpc(
            "publish_device_keys",
            buildJsonObject {
                put("p_device_id", deviceId)
                put("p_identity_key", encode(identity.publicKey.serialize()))
                put("p_signed_prekey_id", signed.id)
                put("p_signed_prekey", encode(signed.keyPair.publicKey.serialize()))
                put("p_signed_prekey_signature", encode(signed.signature))
                put("p_one_time_prekeys", oneTimeJson)
                put("p_registration_id", secure.getString("registration_$userId")!!.toInt())
            }
        )
    }

    private fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun decode(text: String): ByteArray = Base64.decode(text, Base64.NO_WRAP)
}
