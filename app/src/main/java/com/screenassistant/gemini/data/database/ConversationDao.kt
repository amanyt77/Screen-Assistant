package com.screenassistant.gemini.data.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {

    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun observeAllConversations(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC LIMIT :limit")
    fun observeRecentConversations(limit: Int = 3): Flow<List<ConversationEntity>>

    @Query(
        """
        SELECT DISTINCT c.* FROM conversations c
        LEFT JOIN messages m ON c.id = m.conversationId
        WHERE c.title LIKE '%' || :query || '%'
           OR c.lastMessagePreview LIKE '%' || :query || '%'
           OR m.content LIKE '%' || :query || '%'
        ORDER BY c.updatedAt DESC
        """
    )
    fun searchConversations(query: String): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :conversationId LIMIT 1")
    suspend fun getConversationById(conversationId: Long): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE id = :conversationId LIMIT 1")
    fun observeConversationById(conversationId: Long): Flow<ConversationEntity?>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC, id ASC")
    fun observeMessages(conversationId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC, id ASC")
    suspend fun getMessagesSnapshot(conversationId: Long): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConversation(conversation: ConversationEntity): Long

    @Update
    suspend fun updateConversation(conversation: ConversationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity): Long

    @Transaction
    suspend fun insertMessageAndTouchConversation(
        conversationId: Long,
        role: String,
        content: String,
        inputType: String,
        language: String,
        hasScreenContext: Boolean,
        timestamp: Long
    ): Long {
        val messageId = insertMessage(
            MessageEntity(
                conversationId = conversationId,
                role = role,
                content = content,
                inputType = inputType,
                language = language,
                hasScreenContext = hasScreenContext,
                timestamp = timestamp
            )
        )
        val existing = getConversationById(conversationId)
        if (existing != null) {
            val updatedTitle = if (existing.messageCount == 0 && role == "user") {
                content.replace("\n", " ").take(56)
            } else {
                existing.title
            }
            updateConversation(
                existing.copy(
                    title = updatedTitle,
                    lastMessagePreview = content.replace("\n", " ").take(120),
                    messageCount = existing.messageCount + 1,
                    updatedAt = timestamp
                )
            )
        }
        return messageId
    }

    @Query("DELETE FROM conversations WHERE id = :conversationId")
    suspend fun deleteConversationById(conversationId: Long)

    @Query("DELETE FROM conversations")
    suspend fun clearAllConversations()
}
