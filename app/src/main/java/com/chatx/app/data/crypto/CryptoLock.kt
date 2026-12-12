package com.chatx.app.data.crypto

/**
 * One app-wide lock for every read-modify-write of Signal state (sessions, pre-keys, identities).
 *
 * The ratchet state lives in a key-value store. Two threads decrypting or encrypting at the same
 * time (realtime, catch-up sync, sending) could each load the same session, advance it, and
 * overwrite each other's result. That corrupts the session for good. Hold this lock around
 * every encrypt, decrypt, session build and key generation. Never do network calls inside it.
 */
internal object CryptoLock
