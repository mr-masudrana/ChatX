package com.chatx.app.data.local

import androidx.room.Entity
import androidx.room.Index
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
    val attachmentMime: String? = null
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
    attachmentMime = attachmentMime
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
    attachmentMime = attachmentMime
)
