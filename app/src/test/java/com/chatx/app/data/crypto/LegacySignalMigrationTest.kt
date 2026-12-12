package com.chatx.app.data.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.signal.libsignal.protocol.ecc.Curve
import org.signal.libsignal.protocol.state.PreKeyRecord

class LegacySignalMigrationTest {

    private val me = "me-uuid"

    private fun legacyKeys(): InMemoryKeyValueStore = InMemoryKeyValueStore().apply {
        // A session record, a "session exists" marker (must be ignored) and a trusted identity.
        putString("session_${me}_peer-1_1", encodeB64(byteArrayOf(1, 2, 3)))
        putString("session_${me}_peer-1", "1")
        putString("trusted_${me}_peer-1_1", "KEY1")
        putString("identity_changed_${me}_peer-1_1", "1")
        putString("trusted_${me}_peer-2_1", "KEY2")
        putString("identity_$me", "private-identity")
    }

    @Test
    fun copiesSessionsAndIdentitiesThenRemovesOldEntries() {
        val keys = legacyKeys()
        val state = InMemorySignalState()

        LegacySignalMigration.migrate(me, keys, state)

        assertArrayEquals(byteArrayOf(1, 2, 3), state.session("peer-1_1"))
        assertFalse(state.hasSession("peer-1"))
        assertEquals(StoredIdentity("KEY1", true), state.identity("peer-1_1"))
        assertEquals(StoredIdentity("KEY2", false), state.identity("peer-2_1"))

        assertNull(keys.getString("session_${me}_peer-1_1"))
        assertNull(keys.getString("session_${me}_peer-1"))
        assertNull(keys.getString("trusted_${me}_peer-1_1"))
        assertNull(keys.getString("identity_changed_${me}_peer-1_1"))
        // Private identity stays where it is.
        assertEquals("private-identity", keys.getString("identity_$me"))
        assertEquals("1", keys.getString("signal_db_$me"))
    }

    @Test
    fun runsOnlyOnce() {
        val keys = legacyKeys()
        val state = InMemorySignalState()
        LegacySignalMigration.migrate(me, keys, state)

        // Newer state written after the move must not be overwritten by a second run.
        state.saveSession("peer-1_1", byteArrayOf(9))
        keys.putString("session_${me}_peer-1_1", encodeB64(byteArrayOf(1, 2, 3)))
        LegacySignalMigration.migrate(me, keys, state)

        assertArrayEquals(byteArrayOf(9), state.session("peer-1_1"))
    }

    @Test
    fun copiesOneTimePreKeys() {
        val nativeOk = try {
            Curve.generateKeyPair()
            true
        } catch (t: Throwable) {
            false
        }
        assumeTrue("libsignal native library not available on this JVM", nativeOk)

        val records = (1..3).map { PreKeyRecord(it, Curve.generateKeyPair()) }
        val keys = InMemoryKeyValueStore().apply {
            putString("one_time_$me", records.joinToString(",") { encodeB64(it.serialize()) })
        }
        val state = InMemorySignalState()

        LegacySignalMigration.migrate(me, keys, state)

        assertEquals(3, state.preKeyCount())
        records.forEach { assertNotNull(state.preKey(it.id)) }
        assertNull(keys.getString("one_time_$me"))
        assertTrue(keys.getString("signal_db_$me") == "1")
    }
}
