package com.screenassistant.gemini.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.screenassistant.gemini.GeminiAssistantApplication
import com.screenassistant.gemini.data.database.ConversationEntity
import com.screenassistant.gemini.data.database.MessageEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModel(
    private val app: GeminiAssistantApplication
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val conversations: StateFlow<List<ConversationEntity>> = _searchQuery
        .flatMapLatest { query ->
            app.conversationRepository.searchConversations(query)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun observeConversation(conversationId: Long): Flow<ConversationEntity?> =
        app.conversationRepository.observeConversation(conversationId)

    fun observeMessages(conversationId: Long): Flow<List<MessageEntity>> =
        app.conversationRepository.observeMessages(conversationId)

    fun deleteConversation(conversationId: Long) {
        viewModelScope.launch {
            app.conversationRepository.deleteConversation(conversationId)
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            app.conversationRepository.clearAllHistory()
        }
    }

    class Factory(private val app: GeminiAssistantApplication) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HistoryViewModel(app) as T
        }
    }
}
