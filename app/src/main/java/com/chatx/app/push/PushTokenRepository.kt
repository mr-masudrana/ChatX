package com.chatx.app.push

import com.google.firebase.messaging.FirebaseMessaging
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.Serializable
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class PushTokenRow(
    val user_id: String,
    val token: String,
    val platform: String = "android"
)

/** Saves this device's FCM token for the signed-in user. Each user may have several devices. */
@Singleton
class PushTokenRepository @Inject constructor(
    private val client: SupabaseClient
) {
    suspend fun registerCurrentToken() {
        val userId = client.auth.currentUserOrNull()?.id ?: return
        val token = PushTokenStore.pending ?: FirebaseMessaging.getInstance().token.await()
        PushTokenStore.pending = token
        client.from("push_tokens").upsert(PushTokenRow(user_id = userId, token = token))
    }
}
