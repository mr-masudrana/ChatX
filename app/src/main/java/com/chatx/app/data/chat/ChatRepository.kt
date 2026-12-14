package com.chatx.app.data.chat

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Duration.Companion.hours
import java.time.Instant
import com.chatx.app.data.profile.Profile
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import com.chatx.app.data.crypto.E2eeMessageCodec
import com.chatx.app.data.crypto.E2eeSessionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import com.chatx.app.data.local.LocalMessageStore
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import android.util.Base64
import com.chatx.app.data.crypto.MediaCrypto
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.chatx.app.data.local.LocalMessage

const val MESSAGE_PAGE_SIZE = 50
private const val SUBSCRIBE_TIMEOUT_MS = 8_000L
private const val SESSION_CHECK_INTERVAL_MS = 60_000L
private const val DECRYPT_CACHE_SIZE = 500

// A column added on the server later must not break live updates in older app versions.
private val realtimeJson = Json { ignoreUnknownKeys = true }

/**
 * Conversation and message operations. Access rules are enforced by RLS on the server.
 */
@Singleton
/** Type the server sees for an encrypted file. The real type is inside the encrypted text. */
private const val SEALED_MIME = "application/octet-stream"

class ChatRepository @Inject constructor(
    private val client: SupabaseClient,
    private val codec: E2eeMessageCodec,
    private val sessions: E2eeSessionManager,
    private val store: LocalMessageStore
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
        val rows = client.postgrest.rpc("list_my_conversations", buildJsonObject { })
            .decodeList<ConversationSummary>()
        val me = currentUserIdOrNull() ?: return rows
        return rows.map { resolvePreview(me, it) }
    }

    /** The newest [MESSAGE_PAGE_SIZE] messages, oldest first. */
    suspend fun loadLatestMessages(conversationId: String): List<Message> =
        fetchPage(conversationId, before = null)

    /** Up to [MESSAGE_PAGE_SIZE] messages created before [before] (a `created_at` value), oldest first. */
    suspend fun loadOlderMessages(conversationId: String, before: String): List<Message> =
        fetchPage(conversationId, before)

    private suspend fun fetchPage(conversationId: String, before: String?): List<Message> {
        val newestFirst = client.from("messages")
            .select {
                filter {
                    eq("conversation_id", conversationId)
                    if (before != null) lt("created_at", before)
                }
                order("created_at", Order.DESCENDING)
                limit(MESSAGE_PAGE_SIZE.toLong())
            }
            .decodeList<Message>()
        return resolveIncoming(newestFirst.reversed())
    }

    /** Messages created after [after] (a `created_at` value), oldest first, at most [MESSAGE_PAGE_SIZE]. */
    suspend fun loadNewerMessages(conversationId: String, after: String): List<Message> =
        resolveIncoming(
            client.from("messages")
                .select {
                    filter {
                        eq("conversation_id", conversationId)
                        gt("created_at", after)
                    }
                    order("created_at", Order.ASCENDING)
                    limit(MESSAGE_PAGE_SIZE.toLong())
                }
                .decodeList<Message>()
        )

    /**
     * Inserts the message (optionally as a reply) and returns the stored row.
     *
     * [id] is chosen by the app. If an earlier attempt reached the server but its answer was lost,
     * the retry hits the primary key; the stored row is then returned instead of a duplicate.
     */
    suspend fun sendMessage(
        conversationId: String,
        body: String,
        replyToId: String? = null,
        isForwarded: Boolean = false,
        id: String = UUID.randomUUID().toString()
    ): Message {
        val payload = if (body.isEmpty()) body else encryptFor(conversationId, body)
        val stored = try {
            client.from("messages")
                .insert(
                    NewMessage(
                        id = id,
                        conversationId = conversationId,
                        senderId = currentUserId(),
                        body = payload,
                        replyToId = replyToId,
                        isForwarded = isForwarded
                    )
                ) { select() }
                .decodeSingle<Message>()
        } catch (e: Exception) {
            if (!isDuplicateKey(e)) throw e
            client.from("messages")
                .select { filter { eq("id", id) } }
                .decodeSingle<Message>()
        }
        return stored.copy(body = body)
    }

    private fun isDuplicateKey(e: Exception): Boolean {
        val text = e.message.orEmpty()
        return text.contains("duplicate key", ignoreCase = true) || text.contains("23505")
    }

    /** Changes the text of one of your own messages. Returns the stored row. */
    suspend fun editMessage(messageId: String, body: String, conversationId: String): Message {
        val me = currentUserId()
        val payload = if (body.isEmpty()) body else encryptFor(conversationId, body)
        val stored = client.from("messages")
            .update({
                set("body", payload)
                set("edited_at", Instant.now().toString())
            }) {
                filter {
                    eq("id", messageId)
                    eq("sender_id", me)
                }
                select()
            }
            .decodeSingle<Message>()
        return stored.copy(body = body)
    }

    /**
     * Deletes one of your own messages for everyone. The server clears the text, the attachment
     * reference and the pin (see 0012); the attachment file is then removed from storage.
     * [attachmentPath] is the path the message had before deletion, or null for text messages.
     */
    suspend fun deleteMessage(messageId: String, attachmentPath: String? = null): Message {
        val updated = client.postgrest.rpc(
            "delete_message",
            buildJsonObject { put("msg", messageId) }
        ).decodeAs<Message>()

        if (attachmentPath != null) {
            try {
                client.storage.from("attachments").delete(attachmentPath)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                // The message is already deleted for everyone; a leftover file is no longer linked.
            }
        }
        return updated
    }

    /**
     * Emits messages inserted or changed (edited or deleted) in the given conversation.
     * The server filters by conversation_id.
     *
     * [onSubscribed] is called once the channel is subscribed, or as soon as subscribing
     * has failed or timed out. Callers load history after it, so no message can fall into
     * the gap between "loaded" and "listening". If subscribing fails, the flow then throws.
     */
    fun observeNewMessages(
        conversationId: String,
        onSubscribed: suspend () -> Unit = {}
    ): Flow<Message> = flow {
        val channel = client.realtime.channel("messages-$conversationId-${UUID.randomUUID()}")
        val inserts = channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
            table = "messages"
            filter("conversation_id", FilterOperator.EQ, conversationId)
        }
        val updates = channel.postgresChangeFlow<PostgresAction.Update>(schema = "public") {
            table = "messages"
            filter("conversation_id", FilterOperator.EQ, conversationId)
        }
        try {
            val subscribed = withTimeoutOrNull(SUBSCRIBE_TIMEOUT_MS) {
                channel.subscribe(blockUntilSubscribed = true)
                true
            } ?: false
            onSubscribed()
            if (!subscribed) throw IllegalStateException("Live updates unavailable")

            val fromInserts = inserts.map { realtimeJson.decodeFromJsonElement(Message.serializer(), it.record) }
            val fromUpdates = updates.map { realtimeJson.decodeFromJsonElement(Message.serializer(), it.record) }
            emitAll(
                merge(fromInserts, fromUpdates)
                    .filter { it.conversationId == conversationId }
                    .map { resolveIncoming(listOf(it)).first() }
            )
        } finally {
            withContext(NonCancellable) {
                client.realtime.removeChannel(channel)
            }
        }
    }

    /** All reactions in a conversation. RLS limits them to members. */
    // ---------- end-to-end encryption helpers ----------

    private val peerCache = ConcurrentHashMap<String, String>()

    @Serializable
    private data class MemberRow(@SerialName("user_id") val userId: String)

    /** The other member of a one-to-one chat. Cached per chat. */
    private suspend fun peerUserId(conversationId: String): String {
        peerCache[conversationId]?.let { return it }
        val me = currentUserId()
        val peer = client.from("conversation_members")
            .select {
                filter {
                    eq("conversation_id", conversationId)
                    neq("user_id", me)
                }
            }
            .decodeList<MemberRow>()
            .firstOrNull()?.userId ?: throw IllegalStateException("No other member in this chat.")
        peerCache[conversationId] = peer
        return peer
    }

    /**
     * Encrypts text for the other person in [conversationId]. Before encrypting, the session is
     * checked against the contact's current keys (at most once a minute), so a contact who
     * reinstalled the app is not sent messages they could never read.
     */
    private suspend fun encryptFor(conversationId: String, body: String): String {
        val me = currentUserId()
        val peer = peerUserId(conversationId)
        try {
            sessions.ensureSession(peer, maxAgeMs = SESSION_CHECK_INTERVAL_MS)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Offline or a server hiccup: fall through and use the session we already have.
        }
        return withContext(Dispatchers.IO) { codec.encrypt(me, peer, body) }
            ?: throw IllegalStateException("The secure session is not ready yet. Please try again in a moment.")
    }

    // Plaintext of messages decrypted in this run, keyed by id and edit time. A message can be
    // decrypted only once, so if the same message arrives twice before it is saved (realtime and
    // catch-up overlap), the second arrival must reuse the first result.
    private val decryptedCache = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > DECRYPT_CACHE_SIZE
    }

    private fun photoEnvelope(keyB64: String, mime: String = "image/jpeg", name: String? = null): String =
        buildJsonObject {
            put("k", keyB64)
            put("m", mime)
            if (name != null) put("n", name)
        }.toString()

    /** Applies decrypted text: for a sealed photo the text is its key envelope, not a caption. */
    private fun withPlain(message: Message, plain: String, local: LocalMessage?): Message {
        if (message.attachmentPath == null) return message.copy(body = plain)
        if (local?.attachmentKey != null) {
            return message.copy(
                body = "",
                attachmentKey = local.attachmentKey,
                attachmentMime = local.attachmentMime,
                attachmentName = local.attachmentName
            )
        }
        val envelope = runCatching { Json.parseToJsonElement(plain).jsonObject }.getOrNull()
        val key = envelope?.get("k")?.jsonPrimitive?.content
        return if (key != null) {
            message.copy(
                body = "",
                attachmentKey = key,
                attachmentMime = envelope["m"]?.jsonPrimitive?.content ?: "image/jpeg",
                attachmentName = envelope["n"]?.jsonPrimitive?.content
            )
        } else {
            message.copy(body = plain)
        }
    }

    private fun cacheKey(message: Message): String =
        "${message.id}|${message.editedAt?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant().toString() }.getOrDefault(it) }}"

    /**
     * Turns incoming ciphertext into plaintext.
     *
     * - Your own messages keep the text stored on this device at send time.
     * - A message already stored here keeps its stored text, unless it was edited since
     *   (a new edit time means new ciphertext that has to be decrypted).
     * - A message that cannot be decrypted stays locked, but never replaces text already stored.
     */
    private suspend fun resolveIncoming(messages: List<Message>): List<Message> {
        val me = currentUserIdOrNull() ?: return messages
        if (messages.none { codec.isEncrypted(it.body) }) return messages
        val known = store.knownMessages(me, messages.map { it.id })
        return withContext(Dispatchers.IO) {
            messages.map { message ->
                if (!codec.isEncrypted(message.body)) return@map message
                val local = known[message.id]
                val localPlain = local?.takeIf { !codec.isEncrypted(it.body) }
                if (message.senderId == me) {
                    return@map if (localPlain != null) withPlain(message, localPlain.body, localPlain) else message
                }
                if (localPlain != null && sameInstant(localPlain.editedAt, message.editedAt)) {
                    return@map withPlain(message, localPlain.body, localPlain)
                }
                val key = cacheKey(message)
                val cached = synchronized(decryptedCache) { decryptedCache[key] }
                if (cached != null) return@map withPlain(message, cached, null)
                // The plaintext is saved in the same database transaction as the key update, so a
                // crash in between cannot lose the message (it is decrypted again next time).
                val plain = codec.decryptAndStore(me, message.senderId, message.body) { text ->
                    store.saveBlocking(me, withPlain(message, text, null))
                }
                if (plain == null) {
                    return@map if (localPlain != null) withPlain(message, localPlain.body, localPlain) else message
                }
                synchronized(decryptedCache) { decryptedCache[key] = plain }
                withPlain(message, plain, null)
            }
        }
    }

    /** The chat-list preview: the device's copy of the newest message, or a lock if unknown here. */
    private suspend fun resolvePreview(me: String, summary: ConversationSummary): ConversationSummary {
        val local = store.latestLocal(me, summary.conversationId)
        // The server keeps no text once a message is delivered. The device copy is the preview then.
        val body = summary.lastBody
        if (body == null) {
            return if (local != null && local.createdAt == summary.lastAt) {
                summary.copy(lastBody = local.body)
            } else {
                summary
            }
        }
        if (!codec.isEncrypted(body)) return summary
        val text = if (local != null && local.createdAt == summary.lastAt && !codec.isEncrypted(local.body)) {
            local.body
        } else {
            "🔒 Encrypted message"
        }
        return summary.copy(lastBody = text)
    }

    suspend fun loadReactions(conversationId: String): List<Reaction> =
        client.from("message_reactions")
            .select {
                filter { eq("conversation_id", conversationId) }
            }
            .decodeList<Reaction>()

    suspend fun addReaction(conversationId: String, messageId: String, emoji: String) {
        client.from("message_reactions").insert(
            NewReaction(
                messageId = messageId,
                conversationId = conversationId,
                userId = currentUserId(),
                emoji = emoji
            )
        )
    }

    suspend fun removeReaction(messageId: String, emoji: String) {
        val me = currentUserId()
        client.from("message_reactions").delete {
            filter {
                eq("message_id", messageId)
                eq("user_id", me)
                eq("emoji", emoji)
            }
        }
    }

    /** Emits a signal whenever a reaction is added or removed in the conversation. */
    fun observeReactionActivity(conversationId: String): Flow<Unit> = flow {
        val channel = client.realtime.channel("reactions-$conversationId-${UUID.randomUUID()}")
        val inserts = channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
            table = "message_reactions"
            filter("conversation_id", FilterOperator.EQ, conversationId)
        }
        val deletes = channel.postgresChangeFlow<PostgresAction.Delete>(schema = "public") {
            table = "message_reactions"
            filter("conversation_id", FilterOperator.EQ, conversationId)
        }
        try {
            val subscribed = withTimeoutOrNull(SUBSCRIBE_TIMEOUT_MS) {
                channel.subscribe(blockUntilSubscribed = true)
                true
            } ?: false
            if (!subscribed) throw IllegalStateException("Live updates unavailable")

            emitAll(merge(inserts.map { Unit }, deletes.map { Unit }))
        } finally {
            withContext(NonCancellable) {
                client.realtime.removeChannel(channel)
            }
        }
    }

    /** Uploads any allowed file (video, audio, document) and posts it as a message. */
    /**
     * Sends a file, audio or video encrypted on this device. The bucket holds only sealed bytes;
     * the real type and name travel inside the end-to-end encrypted message text.
     */
    suspend fun sendAttachment(conversationId: String, bytes: ByteArray, mime: String, name: String): Message {
        val me = currentUserId()
        val key = MediaCrypto.newKey()
        val keyB64 = Base64.encodeToString(key, Base64.NO_WRAP)
        val sealed = MediaCrypto.seal(key, bytes)
        val payload = encryptFor(conversationId, photoEnvelope(keyB64, mime, name))
        val path = "$conversationId/${UUID.randomUUID()}"
        client.storage.from("attachments").upload(path, sealed) {
            upsert = false
            contentType = ContentType.Application.OctetStream
        }
        return try {
            val stored = client.from("messages")
                .insert(
                    NewMessage(
                        conversationId = conversationId,
                        senderId = me,
                        body = payload,
                        attachmentPath = path,
                        attachmentMime = SEALED_MIME
                    )
                ) { select() }
                .decodeSingle<Message>()
            stored.copy(body = "", attachmentKey = keyB64, attachmentMime = mime, attachmentName = name)
        } catch (e: Exception) {
            removeFileQuietly(path)
            throw e
        }
    }

    /**
     * Sends a photo encrypted on this device. The bucket holds only sealed bytes; the photo key
     * travels inside the end-to-end encrypted message text.
     */
    suspend fun sendImage(conversationId: String, bytes: ByteArray): Message {
        val me = currentUserId()
        val key = MediaCrypto.newKey()
        val keyB64 = Base64.encodeToString(key, Base64.NO_WRAP)
        val sealed = MediaCrypto.seal(key, bytes)
        val payload = encryptFor(conversationId, photoEnvelope(keyB64))
        val path = "$conversationId/${UUID.randomUUID()}"
        client.storage.from("attachments").upload(path, sealed) {
            upsert = false
            contentType = ContentType.Application.OctetStream
        }
        return try {
            val stored = client.from("messages")
                .insert(
                    NewMessage(
                        conversationId = conversationId,
                        senderId = me,
                        body = payload,
                        attachmentPath = path,
                        attachmentMime = SEALED_MIME
                    )
                ) { select() }
                .decodeSingle<Message>()
            stored.copy(body = "", attachmentKey = keyB64, attachmentMime = "image/jpeg")
        } catch (e: Exception) {
            removeFileQuietly(path) // the message was not created, so do not leave the file behind
            throw e
        }
    }

    /** Downloads a sealed photo and opens it. Nothing is written to storage. */
    suspend fun downloadSealedPhoto(path: String, keyB64: String): ByteArray {
        val sealed = client.storage.from("attachments").downloadAuthenticated(path)
        return MediaCrypto.open(Base64.decode(keyB64, Base64.NO_WRAP), sealed)
    }

    /**
     * Sends a copy of [message] (text or photo) to another chat, marked as forwarded.
     * A photo is copied inside storage, so the new message owns its own file.
     */
    suspend fun forwardMessage(message: Message, targetConversationId: String): Message {
        val source = message.attachmentPath
        val sealedPhoto = message.attachmentKey != null
        val forwardPayload = when {
            sealedPhoto -> encryptFor(
                targetConversationId,
                photoEnvelope(message.attachmentKey!!, message.attachmentMime ?: "image/jpeg", message.attachmentName)
            )
            message.body.isEmpty() -> message.body
            else -> encryptFor(targetConversationId, message.body)
        }
        val newPath = if (source != null) {
            "$targetConversationId/${UUID.randomUUID()}".also { target ->
                client.storage.from("attachments").copy(source, target)
            }
        } else {
            null
        }
        val stored = try {
            client.from("messages")
                .insert(
                    NewMessage(
                        conversationId = targetConversationId,
                        senderId = currentUserId(),
                        body = forwardPayload,
                        isForwarded = true,
                        attachmentPath = newPath,
                        attachmentMime = if (newPath != null) (if (sealedPhoto) SEALED_MIME else message.attachmentMime) else null,
                        attachmentName = if (newPath != null && !sealedPhoto) message.attachmentName else null
                    )
                ) { select() }
                .decodeSingle<Message>()
        } catch (e: Exception) {
            if (newPath != null) removeFileQuietly(newPath)
            throw e
        }
        return stored.copy(
            body = message.body,
            attachmentKey = message.attachmentKey,
            attachmentMime = message.attachmentMime,
            attachmentName = message.attachmentName
        )
    }

    private suspend fun removeFileQuietly(path: String) {
        withContext(NonCancellable) {
            try {
                client.storage.from("attachments").delete(path)
            } catch (e: Exception) {
                // Best effort only.
            }
        }
    }

    /** True if you have blocked this user. */
    suspend fun isBlocked(userId: String): Boolean =
        client.from("user_blocks")
            .select { filter { eq("blocked", userId) } }
            .decodeList<BlockRow>()
            .isNotEmpty()

    suspend fun blockUser(userId: String) {
        client.postgrest.rpc("block_user", buildJsonObject { put("target", userId) })
    }

    suspend fun unblockUser(userId: String) {
        client.postgrest.rpc("unblock_user", buildJsonObject { put("target", userId) })
    }

    suspend fun reportUser(userId: String, reason: String) {
        client.postgrest.rpc(
            "report_user",
            buildJsonObject {
                put("target", userId)
                put("reason", reason)
            }
        )
    }

    /** A temporary link for showing an attachment. Valid for one hour. */
    suspend fun signedUrl(path: String): String =
        client.storage.from("attachments").createSignedUrl(path, 1.hours)

    /** Pins or unpins a message. Returns the stored row. Allowed for any member of the chat. */
    suspend fun setPinned(messageId: String, pinned: Boolean): Message =
        client.postgrest.rpc(
            "set_message_pinned",
            buildJsonObject {
                put("msg", messageId)
                put("pinned", pinned)
            }
        ).decodeAs<Message>()

    /** The other person's last-seen time, or null. Visible only to chat partners (RLS). */
    suspend fun loadLastSeen(userId: String): String? =
        client.from("profiles")
            .select {
                filter { eq("id", userId) }
            }
            .decodeSingle<Profile>()
            .lastSeenAt

    /** Records that the signed-in user is active right now. */
    suspend fun touchLastSeen() {
        client.postgrest.rpc("touch_last_seen", buildJsonObject { })
    }

    @Serializable
    private data class MutedRow(
        @SerialName("user_id") val userId: String,
        @SerialName("muted_user_id") val mutedUserId: String
    )

    /** True if you have muted this person. */
    suspend fun isMuted(otherUserId: String): Boolean {
        val me = currentUserId()
        return client.from("muted_users")
            .select {
                filter {
                    eq("user_id", me)
                    eq("muted_user_id", otherUserId)
                }
            }
            .decodeList<MutedRow>()
            .isNotEmpty()
    }

    /** Mutes or unmutes a person for you only. */
    suspend fun setMuted(otherUserId: String, muted: Boolean) {
        val me = currentUserId()
        if (muted) {
            client.from("muted_users").upsert(MutedRow(userId = me, mutedUserId = otherUserId))
        } else {
            client.from("muted_users").delete {
                filter {
                    eq("user_id", me)
                    eq("muted_user_id", otherUserId)
                }
            }
        }
    }

    /** Both members' delivery and read cursors for the conversation. RLS limits them to members. */
    suspend fun loadReadStates(conversationId: String): List<ReadState> =
        client.from("conversation_read_state")
            .select {
                filter { eq("conversation_id", conversationId) }
            }
            .decodeList<ReadState>()

    /** Tells the server this device has saved messages up to [upTo] (a `created_at` value). */
    suspend fun markDelivered(conversationId: String, upTo: String) {
        client.postgrest.rpc(
            "mark_delivered",
            buildJsonObject {
                put("conv", conversationId)
                put("up_to", upTo)
            }
        )
    }

    /** Tells the server the user has seen messages up to [upTo] with the chat open. */
    suspend fun markRead(conversationId: String, upTo: String) {
        client.postgrest.rpc(
            "mark_read",
            buildJsonObject {
                put("conv", conversationId)
                put("up_to", upTo)
            }
        )
    }

    /** Emits a signal whenever either member's receipt cursor changes in the conversation. */
    fun observeReadStates(conversationId: String): Flow<Unit> = flow {
        val channel = client.realtime.channel("receipts-$conversationId-${UUID.randomUUID()}")
        val inserts = channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
            table = "conversation_read_state"
            filter("conversation_id", FilterOperator.EQ, conversationId)
        }
        val updates = channel.postgresChangeFlow<PostgresAction.Update>(schema = "public") {
            table = "conversation_read_state"
            filter("conversation_id", FilterOperator.EQ, conversationId)
        }
        try {
            val subscribed = withTimeoutOrNull(SUBSCRIBE_TIMEOUT_MS) {
                channel.subscribe(blockUntilSubscribed = true)
                true
            } ?: false
            if (!subscribed) throw IllegalStateException("Live updates unavailable")

            emitAll(merge(inserts.map { Unit }, updates.map { Unit }))
        } finally {
            withContext(NonCancellable) {
                client.realtime.removeChannel(channel)
            }
        }
    }

    /**
     * Emits a signal whenever any message visible to the user is inserted or changed.
     * The chat list uses it to refresh. RLS means only the user's own conversations trigger it.
     */
    fun observeMessageActivity(): Flow<Unit> = flow {
        val channel = client.realtime.channel("chat-list-${UUID.randomUUID()}")
        val inserts = channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
            table = "messages"
        }
        // Edits and deletes change the preview line too.
        val updates = channel.postgresChangeFlow<PostgresAction.Update>(schema = "public") {
            table = "messages"
        }
        try {
            val subscribed = withTimeoutOrNull(SUBSCRIBE_TIMEOUT_MS) {
                channel.subscribe(blockUntilSubscribed = true)
                true
            } ?: false
            if (!subscribed) throw IllegalStateException("Live updates unavailable")

            emitAll(merge(inserts.map { }, updates.map { }))
        } finally {
            withContext(NonCancellable) {
                client.realtime.removeChannel(channel)
            }
        }
    }
}
