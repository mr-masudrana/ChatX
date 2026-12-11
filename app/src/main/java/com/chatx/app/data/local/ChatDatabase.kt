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
    entities = [LocalMessage::class, SyncState::class, PendingLocal::class],
    version = 6,
    exportSchema = false
)
abstract class ChatDatabase : RoomDatabase() {
    abstract fun messageDao(): LocalMessageDao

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

        /** Stores pin time and the forwarded flag. Existing history is kept. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN pinnedAt TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN isForwarded INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
