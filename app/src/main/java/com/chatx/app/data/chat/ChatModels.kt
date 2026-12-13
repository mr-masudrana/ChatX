package com.chatx.app.data.chat

import com.chatx.app.data.crypto.E2EE_PREFIX
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Message(
    val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    val body: String,
    @SerialName("created_at") val createdAt: String,
    @SerialName("edited_at") val editedAt: String? = null,
    @SerialName("deleted_at") val deletedAt: String? = null,
    @SerialName("reply_to_id") val replyToId: String? = null,
    @SerialName("pinned_at") val pinnedAt: String? = null,
    @SerialName("is_forwarded") val isForwarded: Boolean = false,
    @SerialName("attachment_path") val attachmentPath: String? = null,
    @SerialName("attachment_mime") val attachmentMime: String? = null,
    @SerialName("attachment_name") val attachmentName: String? = null,
    /** Photo key after decryption. Not a server column. */
    val attachmentKey: String? = null
)

@Serializable
data class NewMessage(
    /** Chosen by the app, so that a retried send is recognised by the server as the same message. */
    val id: String? = null,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    val body: String,
    @SerialName("reply_to_id") val replyToId: String? = null,
    @SerialName("is_forwarded") val isForwarded: Boolean = false,
    @SerialName("attachment_path") val attachmentPath: String? = null,
    @SerialName("attachment_mime") val attachmentMime: String? = null,
    @SerialName("attachment_name") val attachmentName: String? = null
)

@Serializable
data class Reaction(
    @SerialName("message_id") val messageId: String,
    @SerialName("user_id") val userId: String,
    val emoji: String
)

@Serializable
data class NewReaction(
    @SerialName("message_id") val messageId: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("user_id") val userId: String,
    val emoji: String
)

/** One row of user_blocks (only your own blocks are readable). */
@Serializable
data class BlockRow(
    val blocker: String,
    val blocked: String
)

/** Reactions offered in the message menu. */
val QUICK_REACTIONS = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")

/** One row of the chat list, returned by list_my_conversations(). */
@Serializable
data class ConversationSummary(
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("other_user_id") val otherUserId: String,
    @SerialName("other_display_name") val otherDisplayName: String = "",
    @SerialName("other_username") val otherUsername: String? = null,
    @SerialName("last_body") val lastBody: String? = null,
    @SerialName("last_at") val lastAt: String? = null,
    @SerialName("last_has_attachment") val lastHasAttachment: Boolean = false,
    @SerialName("last_deleted") val lastDeleted: Boolean = false,
    @SerialName("unread_count") val unreadCount: Int = 0
)

val ConversationSummary.title: String
    get() = otherDisplayName.ifBlank { "@${otherUsername.orEmpty()}" }

/** One user's delivery and read cursors in a conversation (see 0008_delivery_read_receipts.sql). */
@Serializable
data class ReadState(
    @SerialName("user_id") val userId: String,
    @SerialName("delivered_up_to") val deliveredUpTo: String? = null,
    @SerialName("read_up_to") val readUpTo: String? = null
)

/** File types that can be sent (must match the bucket list in 0015). */
val ALLOWED_FILE_TYPES: Set<String> = setOf(
    "video/mp4",
    "audio/mp4",
    "audio/mpeg",
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "text/plain"
)

const val MAX_FILE_BYTES = 50L * 1024 * 1024

/** File extension used in storage paths, so viewers can tell the type. */
fun extensionFor(mime: String): String = when (mime) {
    "image/jpeg" -> "jpg"
    "video/mp4" -> "mp4"
    "audio/mp4" -> "m4a"
    "audio/mpeg" -> "mp3"
    "application/pdf" -> "pdf"
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
    "text/plain" -> "txt"
    else -> "bin"
}

/**
 * True for an encrypted message this device could not decrypt (the body is still the encrypted
 * text). Like a deleted message, nothing can be done with it: no reply, forward, copy, pin or reaction.
 */
val Message.isUndecryptable: Boolean
    get() = deletedAt == null && body.startsWith(E2EE_PREFIX)
