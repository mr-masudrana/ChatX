package com.chatx.app.data.local

import androidx.room.withTransaction
import com.chatx.app.data.chat.ConversationSummary
import com.chatx.app.data.chat.Message
import dagger.Lazy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The only way the app reads or writes on-device history.
 * The database is created lazily on an IO thread, so Keystore and SQLCipher setup never block the UI.
 */
@Singleton
class LocalMessageStore @Inject constructor(
    private val database: Lazy<ChatDatabase>
) {
    private fun dao(): LocalMessageDao = database.get().messageDao()

    suspend fun saveAll(ownerId: String, messages: List<Message>) {
        if (messages.isEmpty()) return
        withContext(Dispatchers.IO) { dao().insertAll(messages.map { it.toLocal(ownerId) }) }
    }

    suspend fun save(ownerId: String, message: Message) = saveAll(ownerId, listOf(message))

    /**
     * Blocking save for use inside a database transaction (see E2eeMessageCodec.decryptAndStore).
     * Call it on an IO thread only.
     */
    fun saveBlocking(ownerId: String, message: Message) {
        dao().insertAllBlocking(listOf(message.toLocal(ownerId)))
    }

    fun observeLatest(ownerId: String, conversationId: String, limit: Int): Flow<List<Message>> =
        flow { emitAll(dao().observeLatest(ownerId, conversationId, limit)) }
            .map { rows -> rows.map { it.toMessage() } }
            .flowOn(Dispatchers.IO)

    fun observeCount(ownerId: String, conversationId: String): Flow<Int> =
        flow { emitAll(dao().observeCount(ownerId, conversationId)) }.flowOn(Dispatchers.IO)

    suspend fun count(ownerId: String, conversationId: String): Int =
        withContext(Dispatchers.IO) { dao().count(ownerId, conversationId) }

    suspend fun oldestCreatedAt(ownerId: String, conversationId: String): String? =
        withContext(Dispatchers.IO) { dao().oldestCreatedAt(ownerId, conversationId) }

    suspend fun syncedUpTo(ownerId: String, conversationId: String): String? =
        withContext(Dispatchers.IO) { dao().syncedUpTo(ownerId, conversationId) }

    suspend fun cachedConversations(ownerId: String): List<ConversationSummary> =
        withContext(Dispatchers.IO) { dao().cachedConversations(ownerId).map { it.toSummary() } }

    /** Replaces the saved chat list with the one just loaded from the server. */
    suspend fun cacheConversations(ownerId: String, conversations: List<ConversationSummary>) {
        withContext(Dispatchers.IO) {
            val db = database.get()
            db.withTransaction {
                val dao = db.messageDao()
                dao.deleteCachedConversations(ownerId)
                dao.insertCachedConversations(conversations.mapIndexed { i, c -> c.toCached(ownerId, i) })
            }
        }
    }

    suspend fun savePending(pending: PendingLocal) {
        withContext(Dispatchers.IO) { dao().insertPending(pending) }
    }

    suspend fun removePending(ownerId: String, localId: String) {
        withContext(Dispatchers.IO) { dao().deletePending(ownerId, localId) }
    }

    suspend fun loadPending(ownerId: String, conversationId: String): List<PendingLocal> =
        withContext(Dispatchers.IO) { dao().pendingFor(ownerId, conversationId) }

    suspend fun markSynced(ownerId: String, conversationId: String, upTo: String) {
        withContext(Dispatchers.IO) { dao().setSyncState(SyncState(ownerId, conversationId, upTo)) }
    }

    /** Messages already stored on this device, by id. Used so a message is never decrypted twice. */
    suspend fun knownMessages(ownerId: String, ids: List<String>): Map<String, LocalMessage> =
        withContext(Dispatchers.IO) {
            if (ids.isEmpty()) emptyMap() else dao().byIds(ownerId, ids).associateBy { it.id }
        }

    /** The newest message stored for a chat, or null. */
    suspend fun latestLocal(ownerId: String, conversationId: String): LocalMessage? =
        withContext(Dispatchers.IO) { dao().latest(ownerId, conversationId) }
}
