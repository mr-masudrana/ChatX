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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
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
     * Collection starts before subscribing, so no insert event is missed.
     * The channel is unsubscribed when the flow is cancelled.
     */
    fun observeNewMessages(conversationId: String): Flow<Message> = channelFlow {
        val channel = client.realtime.channel("messages-$conversationId")
        val inserts = channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
            table = "messages"
        }

        // UNDISPATCHED: the listener is registered right away, before subscribe() runs
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            inserts.collect { action ->
                val message = Json.decodeFromJsonElement(Message.serializer(), action.record)
                if (message.conversationId == conversationId) {
                    send(message)
                }
            }
        }

        channel.subscribe()

        awaitClose {
            collector.cancel()
            CoroutineScope(Dispatchers.IO).launch {
                channel.unsubscribe()
            }
        }
    }
}