package com.chatx.app.data.local

import android.content.Context
import androidx.room.Room
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

object ChatDatabaseFactory {
    private const val DB_NAME = "chatx_local.db"

    /**
     * False while the database lives only in memory (no secure key storage). The encryption
     * code must then refuse to run: sessions that vanish on restart would break every chat.
     */
    @Volatile
    var isPersistent: Boolean = false
        private set

    fun create(context: Context): ChatDatabase {
        val app = context.applicationContext
        return when (val key = DatabaseKeyStore.load(app)) {
            is DatabaseKey.Available -> {
                // A freshly generated key cannot open an older file, so start clean.
                if (key.isNew) app.deleteDatabase(DB_NAME)
                System.loadLibrary("sqlcipher")
                Room.databaseBuilder(app, ChatDatabase::class.java, DB_NAME)
                    .openHelperFactory(SupportOpenHelperFactory(key.bytes))
                    .addMigrations(
                        ChatDatabase.MIGRATION_1_2,
                        ChatDatabase.MIGRATION_2_3,
                        ChatDatabase.MIGRATION_3_4,
                        ChatDatabase.MIGRATION_4_5,
                        ChatDatabase.MIGRATION_5_6,
                        ChatDatabase.MIGRATION_6_7,
                        ChatDatabase.MIGRATION_7_8,
                        ChatDatabase.MIGRATION_8_9,
                        ChatDatabase.MIGRATION_9_10
                    )
                    .build()
                    .also { isPersistent = true }
            }
            // No secure key storage: keep history in memory only, never in a readable file.
            DatabaseKey.Unavailable -> {
                isPersistent = false
                Room.inMemoryDatabaseBuilder(app, ChatDatabase::class.java).build()
            }
        }
    }
}
