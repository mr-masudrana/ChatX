package com.chatx.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * On-device message history, encrypted with SQLCipher.
 *
 * Do not add a destructive-migration fallback: on-device history is meant to become the only
 * copy of a conversation, so every schema change needs a real migration.
 */
@Database(
    entities = [
        LocalMessage::class, SyncState::class, PendingLocal::class, CachedConversation::class,
        SignalSessionRow::class, SignalPreKeyRow::class, SignalIdentityRow::class
    ],
    version = 10,
    exportSchema = true
)
abstract class ChatDatabase : RoomDatabase() {
    abstract fun messageDao(): LocalMessageDao
    abstract fun signalDao(): SignalStateDao

    companion object {
        /** Adds edit and delete markers to stored messages. Existing history is kept. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN editedAt TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN deletedAt TEXT")
            }
        }

        /** Stores which message each reply answers. Existing history is kept. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN replyToId TEXT")
            }
        }

        /** Stores attachment paths for image messages. Existing history is kept. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN attachmentPath TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN attachmentMime TEXT")
            }
        }

        /** Adds the queue of messages that were written but not yet confirmed by the server. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS pending_messages (" +
                        "ownerId TEXT NOT NULL, localId TEXT NOT NULL, conversationId TEXT NOT NULL, " +
                        "body TEXT NOT NULL, replyToId TEXT, queuedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(ownerId, localId))"
                )
            }
        }

        /** Adds the saved copy of the chat list, so it also opens without a network. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS cached_conversations (" +
                        "ownerId TEXT NOT NULL, conversationId TEXT NOT NULL, otherUserId TEXT NOT NULL, " +
                        "otherDisplayName TEXT NOT NULL, otherUsername TEXT, lastBody TEXT, lastAt TEXT, " +
                        "lastHasAttachment INTEGER NOT NULL, lastDeleted INTEGER NOT NULL, " +
                        "unreadCount INTEGER NOT NULL, position INTEGER NOT NULL, " +
                        "PRIMARY KEY(ownerId, conversationId))"
                )
            }
        }

        /** Stores pin time and the forwarded flag. Existing history is kept. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN pinnedAt TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN isForwarded INTEGER NOT NULL DEFAULT 0")
            }
        }
    
        /** Stores the original file name of documents, audio and voice notes. Existing history is kept. */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN attachmentName TEXT")
            }
        }

        /**
         * Adds the Signal state (sessions, one-time pre-keys, contact identities). It used to
         * live in small key-value files; the app copies it over on first start (see
         * LegacySignalMigration). Existing history is kept.
         */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS signal_sessions (" +
                        "ownerId TEXT NOT NULL, address TEXT NOT NULL, record BLOB NOT NULL, " +
                        "PRIMARY KEY(ownerId, address))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS signal_prekeys (" +
                        "ownerId TEXT NOT NULL, keyId INTEGER NOT NULL, record BLOB NOT NULL, " +
                        "PRIMARY KEY(ownerId, keyId))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS signal_identities (" +
                        "ownerId TEXT NOT NULL, address TEXT NOT NULL, identityKey TEXT NOT NULL, " +
                        "changed INTEGER NOT NULL, PRIMARY KEY(ownerId, address))"
                )
            }
        }
    
        /** Stores the key of an encrypted photo on this device. Existing history is kept. */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN attachmentKey TEXT")
            }
        }
    }
}
