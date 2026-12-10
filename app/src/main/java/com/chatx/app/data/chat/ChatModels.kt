package com.chatx.app.data.chat

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Message(
    val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    val body: String,
    @SerialName("created_at") val createdAt: String
)

@Serializable
data class NewMessage(
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    val body: String
)

/** One row of the chat list, returned by list_my_conversations(). */
@Serializable
data class ConversationSummary(
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("other_user_id") val otherUserId: String,
    @SerialName("other_display_name") val otherDisplayName: String = "",
    @SerialName("other_username") val otherUsername: String? = null,
    @SerialName("last_body") val lastBody: String? = null,
    @SerialName("last_at") val lastAt: String? = null
)

val ConversationSummary.title: String
    get() = otherDisplayName.ifBlank { "@${otherUsername.orEmpty()}" }
