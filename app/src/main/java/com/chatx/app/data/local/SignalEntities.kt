package com.chatx.app.data.local

import androidx.room.Entity

/** The stored Signal session with one contact device. [address] is `<userId>_<deviceId>`. */
@Entity(tableName = "signal_sessions", primaryKeys = ["ownerId", "address"])
class SignalSessionRow(
    val ownerId: String,
    val address: String,
    val record: ByteArray
)

/** One of this account's unused one-time pre-keys (private part included). */
@Entity(tableName = "signal_prekeys", primaryKeys = ["ownerId", "keyId"])
class SignalPreKeyRow(
    val ownerId: String,
    val keyId: Int,
    val record: ByteArray
)

/** The identity key last seen for a contact, and whether it changed since the user was told. */
@Entity(tableName = "signal_identities", primaryKeys = ["ownerId", "address"])
class SignalIdentityRow(
    val ownerId: String,
    val address: String,
    val identityKey: String,
    val changed: Boolean
)
