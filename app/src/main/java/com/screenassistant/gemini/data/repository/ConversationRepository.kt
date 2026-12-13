package com.screenassistant.gemini.data.repository

import com.screenassistant.gemini.data.database.ConversationDao
import com.screenassistant.gemini.data.database.ConversationEntity
import com.screenassistant.gemini.data.database.MessageEntity
import kotlinx.coroutines.flow.Flow

class ConversationRepository(private val dao: ConversationDao) {

    fun observeAllConversations(): Flow<List<ConversationEntity>> = dao.observeAllConversations()

    fun observeRecentConversations(limit: Int = 3): Flow<List<ConversationEntity>> =
        dao.observeRecentConversations(limit)

    fun searchConversations(query: String): Flow<List<ConversationEntity>> {
        val trimmed = query.trim()
        return if (trimmed.isEmpty()) dao.observeAllConversations()
        else dao.searchConversations(trimmed)
    }

    fun observeConversation(conversationId: Long): Flow<ConversationEntity?> =
        dao.observeConversationById(conversationId)

    fun observeMessages(conversationId: Long): Flow<List<MessageEntity>> =
        dao.observeMessages(conversationId)

    suspend fun getMessagesSnapshot(conversationId: Long): List<MessageEntity> =
        dao.getMessagesSnapshot(conversationId)

    suspend fun createConversation(
        title: String,
        language: String,
        modelUsed: String
    ): Long {
        val now = System.currentTimeMillis()
        return dao.insertConversation(
            ConversationEntity(
                title = title.take(80).ifBlank { "Voice Session" },
                language = language,
                modelUsed = modelUsed,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun appendMessage(
        conversationId: Long,
        role: String,
        content: String,
        inputType: String = "voice",
        language: String = "auto",
        hasScreenContext: Boolean = false
    ): Long {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return -1L
        return dao.insertMessageAndTouchConversation(
            conversationId = conversationId,
            role = role,
            content = trimmed,
            inputType = inputType,
            language = language,
            hasScreenContext = hasScreenContext,
            timestamp = System.currentTimeMillis()
        )
    }

    suspend fun deleteConversation(conversationId: Long) {
        dao.deleteConversationById(conversationId)
    }

    suspend fun clearAllHistory() {
        dao.clearAllConversations()
    }
}
