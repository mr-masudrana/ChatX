package com.chatx.app.data.crypto

import android.content.Context
import com.chatx.app.data.security.SecureStore
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.SessionBuilder
import org.signal.libsignal.protocol.ecc.Curve
import org.signal.libsignal.protocol.state.PreKeyBundle
import javax.inject.Inject
import javax.inject.Singleton

private const val FILE_NAME = "chatx_e2ee_keys"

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

/**
 * Starts an encrypted session with another user, once. The first session claims one
 * one-time pre-key from the server. Later messages reuse the stored session.
 */
@Singleton
class E2eeSessionManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: SupabaseClient
) {
    private val store: SecureStore? by lazy { SecureStore.open(context, FILE_NAME) }

    suspend fun ensureSession(otherUserId: String) {
        val me = client.auth.currentUserOrNull()?.id ?: return
        val secure = store ?: return
        val flag = "session_${me}_$otherUserId"
        if (secure.getString(flag) == "1") return
        // A session may already exist from the other person's first message. Never replace it.
        if (SecureSignalStore(secure, me).containsSession(SignalProtocolAddress(otherUserId, 1))) {
            secure.putString(flag, "1")
            return
        }

        val row = client.postgrest
            .rpc("claim_prekey_bundles", buildJsonObject { put("p_user_id", otherUserId) })
            .decodeList<PreKeyBundleRow>()
            .firstOrNull() ?: return // the other user has no keys published yet
        val registrationId = row.registrationId ?: return // published by an older app version

        val address = SignalProtocolAddress(otherUserId, 1)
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

        val store = SecureSignalStore(secure, me)
        SessionBuilder(store, store, store, store, address).process(bundle)
        secure.putString(flag, "1")
    }
}
