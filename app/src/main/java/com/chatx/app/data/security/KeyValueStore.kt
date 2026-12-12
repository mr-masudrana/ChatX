package com.chatx.app.data.security

/**
 * The few operations the encryption code needs from a small secret key-value store.
 * [SecureStore] is the real, Keystore-backed implementation; tests use an in-memory one.
 */
interface KeyValueStore {
    fun getString(name: String): String?

    /** Returns true only if the value is safely written. */
    fun putString(name: String, value: String): Boolean

    fun remove(name: String)

    /** Names of all stored values that start with [prefix]. */
    fun namesWithPrefix(prefix: String): List<String>
}
