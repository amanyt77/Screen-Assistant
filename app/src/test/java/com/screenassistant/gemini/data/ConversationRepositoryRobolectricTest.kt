package com.screenassistant.gemini.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.screenassistant.gemini.data.database.AppDatabase
import com.screenassistant.gemini.data.repository.ConversationRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ConversationRepositoryRobolectricTest {

    private lateinit var database: AppDatabase
    private lateinit var repository: ConversationRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = ConversationRepository(database.conversationDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `atomic message append updates conversation metadata and supports search and cascade delete`() = runTest {
        val convId = repository.createConversation(
            title = "Voice Session",
            language = "hi",
            modelUsed = "gemini-3.8-live"
        )

        repository.appendMessage(
            conversationId = convId,
            role = "user",
            content = "Explain this Android Gradle error",
            language = "en",
            hasScreenContext = true
        )
        repository.appendMessage(
            conversationId = convId,
            role = "assistant",
            content = "Your namespace did not match the Kotlin package.",
            language = "en",
            hasScreenContext = false
        )

        val savedConv = repository.observeConversation(convId).first()
        assertEquals("Explain this Android Gradle error", savedConv?.title)
        assertEquals(2, savedConv?.messageCount)
        assertEquals("Your namespace did not match the Kotlin package.", savedConv?.lastMessagePreview)

        val messages = repository.getMessagesSnapshot(convId)
        assertEquals(2, messages.size)
        assertTrue(messages[0].hasScreenContext)

        // Search matches inside message body
        val searchResults = repository.searchConversations("namespace").first()
        assertEquals(1, searchResults.size)
        assertEquals(convId, searchResults.first().id)

        // Deleting conversation cascades cleanly to messages
        repository.deleteConversation(convId)
        assertTrue(repository.observeAllConversations().first().isEmpty())
        assertTrue(repository.getMessagesSnapshot(convId).isEmpty())
    }
}
