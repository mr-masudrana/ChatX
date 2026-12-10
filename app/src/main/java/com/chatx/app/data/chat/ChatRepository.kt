package com.chatx.app.data.chat

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Conversation and message operations. All access rules are enforced by RLS on the server.
 */
@Singleton
class ChatRepository @Inject constructor(
    private val client: SupabaseClient
) {
    fun currentUserIdOrNull(): String? = client.auth.currentUserOrNull()?.id

    private fun currentUserId(): String =
        currentUserIdOrNull() ?: throw IllegalStateException("Not signed in")

    suspend fun getOrCreateConversation(otherUserId: String): String {
        val params = buildJsonObject {
            put("other_user", otherUserId)
        }
        return client.postgrest.rpc("get_or_create_direct_conversation", params)
            .decodeAs<String>()
    }

    suspend fun loadMessages(conversationId: String): List<Message> {
        return client.from("messages")
            .select {
                filter { eq("conversation_id", conversationId) }
                order("created_at", Order.ASCENDING)
                limit(200)
            }
            .decodeList<Message>()
    }

    suspend fun sendMessage(conversationId: String, body: String) {
        client.from("messages").insert(
            NewMessage(
                conversationId = conversationId,
                senderId = currentUserId(),
                body = body
            )
        )
    }
}
