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
    entities = [LocalMessage::class, SyncState::class],
    version = 3,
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
    }
}
