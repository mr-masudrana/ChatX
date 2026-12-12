package com.chatx.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/**
 * Blocking on purpose: these run inside one database transaction together with message writes
 * (see RoomSignalBackend.transaction), which a suspend function could not join.
 */
@Dao
interface SignalStateDao {

    @Query("SELECT COUNT(*) FROM signal_sessions WHERE ownerId = :ownerId AND address = :address")
    fun sessionCount(ownerId: String, address: String): Int

    @Query("SELECT record FROM signal_sessions WHERE ownerId = :ownerId AND address = :address")
    fun session(ownerId: String, address: String): ByteArray?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun putSession(row: SignalSessionRow)

    @Query("DELETE FROM signal_sessions WHERE ownerId = :ownerId AND address = :address")
    fun deleteSession(ownerId: String, address: String)

    @Query("SELECT record FROM signal_prekeys WHERE ownerId = :ownerId AND keyId = :keyId")
    fun preKey(ownerId: String, keyId: Int): ByteArray?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun putPreKey(row: SignalPreKeyRow)

    @Query("DELETE FROM signal_prekeys WHERE ownerId = :ownerId AND keyId = :keyId")
    fun deletePreKey(ownerId: String, keyId: Int)

    @Query("SELECT record FROM signal_prekeys WHERE ownerId = :ownerId ORDER BY keyId ASC")
    fun allPreKeys(ownerId: String): List<ByteArray>

    @Query("SELECT * FROM signal_identities WHERE ownerId = :ownerId AND address = :address")
    fun identity(ownerId: String, address: String): SignalIdentityRow?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun putIdentity(row: SignalIdentityRow)

    @Query("UPDATE signal_identities SET changed = 0 WHERE ownerId = :ownerId AND address = :address")
    fun clearIdentityChanged(ownerId: String, address: String)

    @Query("DELETE FROM signal_sessions WHERE ownerId = :ownerId")
    fun deleteAllSessions(ownerId: String)

    @Query("DELETE FROM signal_prekeys WHERE ownerId = :ownerId")
    fun deleteAllPreKeys(ownerId: String)

    @Query("DELETE FROM signal_identities WHERE ownerId = :ownerId")
    fun deleteAllIdentities(ownerId: String)
}
