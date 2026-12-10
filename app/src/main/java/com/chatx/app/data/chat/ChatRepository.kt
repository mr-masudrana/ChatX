package com.chatx.app.data.chat

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Conversation and message operations. Access rules are enforced by RLS on the server.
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

    suspend fun listConversations(): List<ConversationSummary> {
        return client.postgrest.rpc("list_my_conversations", buildJsonObject { })
            .decodeList<ConversationSummary>()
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

    /**
     * Emits messages inserted into the given conversation.
     * The channel is subscribed while collecting and removed when collection stops.
     */
    fun observeNewMessages(conversationId: String): Flow<Message> = flow {
        val channel = client.realtime.channel("messages-$conversationId")
        val inserts = channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
            table = "messages"
        }
        channel.subscribe()
        try {
            emitAll(
                inserts
                    .map { Json.decodeFromJsonElement(Message.serializer(), it.record) }
                    .filter { it.conversationId == conversationId }
            )
        } finally {
            withContext(NonCancellable) {
                channel.unsubscribe()
            }
        }
    }
}
