package com.chatx.app.data.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SignedPreKeyRecord

/**
 * Two simulated phones talking through the real encryption code (SignalCipher, SessionBootstrap,
 * SecureSignalStore, DeviceKeyGenerator) with in-memory storage.
 *
 * Needs libsignal's native library for the JVM. If it cannot be loaded here, the tests are
 * skipped instead of failing.
 */
class E2eeRoundTripTest {

    private class Phone(val userId: String) {
        val keys = InMemoryKeyValueStore()
        val state = InMemorySignalState()
        val store get() = SecureSignalStore(keys, state, userId)

        fun setUp() = DeviceKeyGenerator.generate(userId, keys, state)

        /** What the server would hold and hand out for this phone (public parts only). */
        fun bundle(): PreKeyBundleRow {
            val identity = IdentityKeyPair(decodeB64(keys.getString("identity_$userId")!!))
            val signed = SignedPreKeyRecord(decodeB64(keys.getString("signed_$userId")!!))
            val oneTime = PreKeyRecord(state.allPreKeys().first())
            return PreKeyBundleRow(
                deviceId = "device-$userId",
                registrationId = keys.getString("registration_$userId")!!.toInt(),
                identityKey = encodeB64(identity.publicKey.serialize()),
                signedPreKeyId = signed.id,
                signedPreKey = encodeB64(signed.keyPair.publicKey.serialize()),
                signedPreKeySignature = encodeB64(signed.signature),
                oneTimePreKeyId = oneTime.id,
                oneTimePreKey = encodeB64(oneTime.keyPair.publicKey.serialize())
            )
        }

        fun startSessionWith(peer: Phone) {
            val address = SignalProtocolAddress(peer.userId, 1)
            state.transaction { assertTrue(SessionBootstrap.process(store, address, peer.bundle())) }
        }

        fun send(peer: Phone, text: String): String =
            state.transaction { SignalCipher.encrypt(store, peer.userId, text) }!!

        fun receive(from: Phone, body: String): String =
            state.transaction { SignalCipher.decrypt(store, from.userId, body) }
    }

    private lateinit var alice: Phone
    private lateinit var bob: Phone

    @Before
    fun setUp() {
        val nativeOk = try {
            Phone("probe").setUp()
            true
        } catch (t: Throwable) {
            false
        }
        assumeTrue("libsignal native library not available on this JVM", nativeOk)
        alice = Phone("alice").apply { setUp() }
        bob = Phone("bob").apply { setUp() }
    }

    @Test
    fun messagesGoBothWays() {
        alice.startSessionWith(bob)
        assertEquals("hello bob", bob.receive(alice, alice.send(bob, "hello bob")))
        assertEquals("hello alice", alice.receive(bob, bob.send(alice, "hello alice")))
        assertEquals("again", bob.receive(alice, alice.send(bob, "again")))
    }

    @Test
    fun bodyCarriesPrefixAndHidesText() {
        alice.startSessionWith(bob)
        val body = alice.send(bob, "secret words")
        assertTrue(body.startsWith(E2EE_PREFIX))
        assertFalse(body.contains("secret"))
    }

    @Test
    fun outOfOrderMessagesStillDecrypt() {
        alice.startSessionWith(bob)
        val m1 = alice.send(bob, "one")
        val m2 = alice.send(bob, "two")
        val m3 = alice.send(bob, "three")
        assertEquals("three", bob.receive(alice, m3))
        assertEquals("one", bob.receive(alice, m1))
        assertEquals("two", bob.receive(alice, m2))
    }

    @Test
    fun theSameMessageCannotBeDecryptedTwice() {
        alice.startSessionWith(bob)
        val first = alice.send(bob, "once")
        val second = alice.send(bob, "twice")
        bob.receive(alice, first)
        bob.receive(alice, second)
        var failed = false
        try {
            bob.receive(alice, second)
        } catch (e: Exception) {
            failed = true
        }
        assertTrue("a repeat must be refused", failed)
    }

    @Test
    fun usedOneTimeKeyIsRemoved() {
        val before = bob.state.preKeyCount()
        alice.startSessionWith(bob)
        bob.receive(alice, alice.send(bob, "hi"))
        assertEquals(before - 1, bob.state.preKeyCount())
    }

    @Test
    fun failedSaveRollsBackTheKeyUpdate() {
        alice.startSessionWith(bob)
        val body = alice.send(bob, "keep me")
        val preKeysBefore = bob.state.preKeyCount()

        // The text could not be saved: the key update must be undone with it.
        var failed = false
        try {
            bob.state.transaction {
                val plain = SignalCipher.decrypt(bob.store, "alice", body)
                assertEquals("keep me", plain)
                throw IllegalStateException("disk full")
            }
        } catch (e: IllegalStateException) {
            failed = true
        }
        assertTrue(failed)
        assertEquals(preKeysBefore, bob.state.preKeyCount())
        assertFalse(bob.store.containsSession(SignalProtocolAddress("alice", 1)))

        // So the message can simply be decrypted again.
        assertEquals("keep me", bob.receive(alice, body))
    }

    @Test
    fun reinstalledContactIsFlaggedAndReadable() {
        alice.startSessionWith(bob)
        bob.receive(alice, alice.send(bob, "before"))
        val bobAddress = SignalProtocolAddress("bob", 1)
        assertFalse(alice.store.identityChanged(bobAddress))

        // Bob reinstalls: all his keys are new. Alice drops the stale session and starts over.
        val newBob = Phone("bob").apply { setUp() }
        alice.state.deleteSession("bob_1")
        alice.startSessionWith(newBob)

        assertTrue(alice.store.identityChanged(bobAddress))
        assertEquals("after", newBob.receive(alice, alice.send(newBob, "after")))

        alice.store.clearIdentityChanged(bobAddress)
        assertFalse(alice.store.identityChanged(bobAddress))
    }

    @Test
    fun generateReplacesEverythingAndTopUpUsesFreshIds() {
        val identityBefore = bob.keys.getString("identity_bob")
        val idsBefore = bob.state.allPreKeys().map { PreKeyRecord(it).id }.toSet()
        assertEquals(ONE_TIME_PREKEY_BATCH, idsBefore.size)

        val fresh = DeviceKeyGenerator.newOneTimeKeys("bob", bob.keys, bob.state)
        assertEquals(ONE_TIME_PREKEY_BATCH, fresh.size)
        assertTrue(fresh.none { it.id in idsBefore })
        assertEquals(ONE_TIME_PREKEY_BATCH * 2, bob.state.preKeyCount())

        bob.setUp()
        assertNotEquals(identityBefore, bob.keys.getString("identity_bob"))
        assertEquals(ONE_TIME_PREKEY_BATCH, bob.state.preKeyCount())
        assertNotNull(bob.keys.getString("otk_next_bob"))
        assertNull(bob.keys.getString("published2_bob"))
    }
}
