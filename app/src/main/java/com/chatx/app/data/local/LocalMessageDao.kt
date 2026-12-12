package com.chatx.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LocalMessageDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(messages: List<LocalMessage>)

    /** Same as [insertAll], but blocking, so it can join an open database transaction. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAllBlocking(messages: List<LocalMessage>)

    /** The newest [limit] messages of a conversation, oldest first. */
    @Query(
        """
        SELECT * FROM (
            SELECT * FROM messages
            WHERE ownerId = :ownerId AND conversationId = :conversationId
            ORDER BY createdAt DESC, id DESC
            LIMIT :limit
        ) ORDER BY createdAt ASC, id ASC
        """
    )
    fun observeLatest(ownerId: String, conversationId: String, limit: Int): Flow<List<LocalMessage>>

    @Query("SELECT COUNT(*) FROM messages WHERE ownerId = :ownerId AND conversationId = :conversationId")
    fun observeCount(ownerId: String, conversationId: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM messages WHERE ownerId = :ownerId AND conversationId = :conversationId")
    suspend fun count(ownerId: String, conversationId: String): Int

    @Query(
        """
        SELECT createdAt FROM messages
        WHERE ownerId = :ownerId AND conversationId = :conversationId
        ORDER BY createdAt ASC, id ASC LIMIT 1
        """
    )
    suspend fun oldestCreatedAt(ownerId: String, conversationId: String): String?

    @Query("SELECT syncedUpTo FROM sync_state WHERE ownerId = :ownerId AND conversationId = :conversationId")
    suspend fun syncedUpTo(ownerId: String, conversationId: String): String?

    @Query("SELECT * FROM cached_conversations WHERE ownerId = :ownerId ORDER BY position ASC")
    suspend fun cachedConversations(ownerId: String): List<CachedConversation>

    @Query("DELETE FROM cached_conversations WHERE ownerId = :ownerId")
    suspend fun deleteCachedConversations(ownerId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCachedConversations(rows: List<CachedConversation>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPending(pending: PendingLocal)

    @Query("DELETE FROM pending_messages WHERE ownerId = :ownerId AND localId = :localId")
    suspend fun deletePending(ownerId: String, localId: String)

    @Query(
        """
        SELECT * FROM pending_messages
        WHERE ownerId = :ownerId AND conversationId = :conversationId
        ORDER BY queuedAt ASC
        """
    )
    suspend fun pendingFor(ownerId: String, conversationId: String): List<PendingLocal>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setSyncState(state: SyncState)

    @Query("SELECT * FROM messages WHERE ownerId = :ownerId AND id IN (:ids)")
    suspend fun byIds(ownerId: String, ids: List<String>): List<LocalMessage>

    @Query(
        "SELECT * FROM messages WHERE ownerId = :ownerId AND conversationId = :conversationId " +
            "ORDER BY createdAt DESC LIMIT 1"
    )
    suspend fun latest(ownerId: String, conversationId: String): LocalMessage?
}
