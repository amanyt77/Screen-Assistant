package com.screenassistant.gemini.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.screenassistant.gemini.data.database.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppDatabaseMigrationRobolectricTest {

    @Test
    fun `migration 1 to 2 resolves legacy v1 identity hash mismatch and preserves history`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test_v1_to_v2.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        // Simulate the legacy v1 database left on device with old index layout and hash
        val legacyDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        legacyDb.version = 1
        legacyDb.execSQL(
            """
            CREATE TABLE conversations (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                title TEXT NOT NULL,
                language TEXT NOT NULL,
                modelUsed TEXT NOT NULL,
                lastMessagePreview TEXT NOT NULL,
                messageCount INTEGER NOT NULL,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
        legacyDb.execSQL(
            """
            CREATE TABLE messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                conversationId INTEGER NOT NULL,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                inputType TEXT NOT NULL,
                language TEXT NOT NULL,
                hasScreenContext INTEGER NOT NULL,
                timestamp INTEGER NOT NULL,
                FOREIGN KEY(conversationId) REFERENCES conversations(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        legacyDb.execSQL("CREATE INDEX index_messages_conversationId ON messages (conversationId)")
        legacyDb.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
        legacyDb.execSQL("INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES (42, '4e041dd69ee534eaefe1e0098025b018')")

        legacyDb.execSQL(
            """
            INSERT INTO conversations (id, title, language, modelUsed, lastMessagePreview, messageCount, createdAt, updatedAt)
            VALUES (1, 'Saved Screen Question', 'en', 'gemini-2.5-flash', 'Here is what is on screen', 2, 1000, 2000)
            """.trimIndent()
        )
        legacyDb.execSQL(
            """
            INSERT INTO messages (id, conversationId, role, content, inputType, language, hasScreenContext, timestamp)
            VALUES (1, 1, 'user', 'What is on my screen?', 'voice', 'en', 1, 1000)
            """.trimIndent()
        )
        legacyDb.execSQL(
            """
            INSERT INTO messages (id, conversationId, role, content, inputType, language, hasScreenContext, timestamp)
            VALUES (2, 1, 'assistant', 'Here is what is on screen', 'voice', 'en', 0, 2000)
            """.trimIndent()
        )
        legacyDb.close()

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(AppDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()

        try {
            val conversations = migratedDb.conversationDao().observeAllConversations().first()
            assertEquals(1, conversations.size)
            assertEquals("Saved Screen Question", conversations.first().title)

            val messages = migratedDb.conversationDao().observeMessages(1L).first()
            assertEquals(2, messages.size)
            assertEquals("What is on my screen?", messages[0].content)
            assertEquals("Here is what is on screen", messages[1].content)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }
}
