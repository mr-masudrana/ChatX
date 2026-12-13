package com.chatx.app.data.local

import androidx.room.Entity
import androidx.room.Index
import com.chatx.app.data.chat.ConversationSummary
import com.chatx.app.data.chat.Message

/**
 * A message stored on this device. Every row belongs to one signed-in user ([ownerId]),
 * so a second account on the same phone never sees another account's cache.
 */
@Entity(
    tableName = "messages",
    primaryKeys = ["ownerId", "id"],
    indices = [Index(value = ["ownerId", "conversationId", "createdAt"])]
)
data class LocalMessage(
    val ownerId: String,
    val id: String,
    val conversationId: String,
    val senderId: String,
    val body: String,
    val createdAt: String,
    val editedAt: String? = null,
    val deletedAt: String? = null,
    val replyToId: String? = null,
    val pinnedAt: String? = null,
    val isForwarded: Boolean = false,
    val attachmentPath: String? = null,
    val attachmentMime: String? = null,
    val attachmentName: String? = null,
    val attachmentKey: String? = null
)

/**
 * How far this device has synced a conversation: every server message up to [syncedUpTo]
 * (a `created_at` value) is stored locally. Catch-up starts from here, which prevents holes
 * in the history even if the app was closed or a sync was interrupted.
 */
@Entity(tableName = "sync_state", primaryKeys = ["ownerId", "conversationId"])
data class SyncState(
    val ownerId: String,
    val conversationId: String,
    val syncedUpTo: String
)

/**
 * A message the user wrote that the server has not confirmed yet. Kept on disk so it survives
 * the app being closed. [localId] doubles as the message id on the server (see 0012).
 */
@Entity(tableName = "pending_messages", primaryKeys = ["ownerId", "localId"])
data class PendingLocal(
    val ownerId: String,
    val localId: String,
    val conversationId: String,
    val body: String,
    val replyToId: String?,
    val queuedAt: Long
)

/** One row of the chat list as last seen from the server, so the list also opens offline. */
@Entity(tableName = "cached_conversations", primaryKeys = ["ownerId", "conversationId"])
data class CachedConversation(
    val ownerId: String,
    val conversationId: String,
    val otherUserId: String,
    val otherDisplayName: String,
    val otherUsername: String?,
    val lastBody: String?,
    val lastAt: String?,
    val lastHasAttachment: Boolean,
    val lastDeleted: Boolean,
    val unreadCount: Int,
    val position: Int
)

fun ConversationSummary.toCached(ownerId: String, position: Int) = CachedConversation(
    ownerId = ownerId,
    conversationId = conversationId,
    otherUserId = otherUserId,
    otherDisplayName = otherDisplayName,
    otherUsername = otherUsername,
    lastBody = lastBody,
    lastAt = lastAt,
    lastHasAttachment = lastHasAttachment,
    lastDeleted = lastDeleted,
    unreadCount = unreadCount,
    position = position
)

fun CachedConversation.toSummary() = ConversationSummary(
    conversationId = conversationId,
    otherUserId = otherUserId,
    otherDisplayName = otherDisplayName,
    otherUsername = otherUsername,
    lastBody = lastBody,
    lastAt = lastAt,
    lastHasAttachment = lastHasAttachment,
    lastDeleted = lastDeleted,
    unreadCount = unreadCount
)

fun Message.toLocal(ownerId: String) = LocalMessage(
    ownerId = ownerId,
    id = id,
    conversationId = conversationId,
    senderId = senderId,
    body = body,
    createdAt = createdAt,
    editedAt = editedAt,
    deletedAt = deletedAt,
    replyToId = replyToId,
    pinnedAt = pinnedAt,
    isForwarded = isForwarded,
    attachmentPath = attachmentPath,
    attachmentMime = attachmentMime,
    attachmentName = attachmentName,
    attachmentKey = attachmentKey
)

fun LocalMessage.toMessage() = Message(
    id = id,
    conversationId = conversationId,
    senderId = senderId,
    body = body,
    createdAt = createdAt,
    editedAt = editedAt,
    deletedAt = deletedAt,
    replyToId = replyToId,
    pinnedAt = pinnedAt,
    isForwarded = isForwarded,
    attachmentPath = attachmentPath,
    attachmentMime = attachmentMime,
    attachmentName = attachmentName,
    attachmentKey = attachmentKey
)
