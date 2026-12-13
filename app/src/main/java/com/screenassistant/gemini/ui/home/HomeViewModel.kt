package com.screenassistant.gemini.ui.home

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.screenassistant.gemini.GeminiAssistantApplication
import com.screenassistant.gemini.ai.GeminiResult
import com.screenassistant.gemini.data.database.ConversationEntity
import com.screenassistant.gemini.data.preferences.ApiConnectionState
import com.screenassistant.gemini.data.preferences.AssistantSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface QuickAskUiState {
    data object Idle : QuickAskUiState
    data object Loading : QuickAskUiState
    data class Streaming(val partialText: String) : QuickAskUiState
    data class Success(val text: String, val modelUsed: String, val usedFallback: Boolean) : QuickAskUiState
    data class Error(val message: String) : QuickAskUiState
}

data class HomeUiState(
    val isAssistantActive: Boolean = false,
    val isPanelOpen: Boolean = false,
    val hasApiKey: Boolean = false,
    val apiConnectionState: ApiConnectionState = ApiConnectionState.CONNECTED,
    val apiConnectionMessage: String = AssistantSettings.DEFAULT_CONNECTION_MESSAGE,
    val selectedModelId: String = AssistantSettings.DEFAULT_REST_MODEL,
    val preferLiveApi: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val hasMicPermission: Boolean = false,
    val hasScreenCaptureSession: Boolean = false,
    val recentConversations: List<ConversationEntity> = emptyList(),
    val quickAskState: QuickAskUiState = QuickAskUiState.Idle
)

class HomeViewModel(
    private val app: GeminiAssistantApplication
) : ViewModel() {

    private val permissionsTrigger = MutableStateFlow(0)
    private val quickAskState = MutableStateFlow<QuickAskUiState>(QuickAskUiState.Idle)
    private var quickAskJob: Job? = null

    val uiState: StateFlow<HomeUiState> = combine(
        app.sessionController.isServiceRunning,
        app.sessionController.isPanelOpen,
        app.apiKeyManager.hasApiKey,
        app.preferences.settingsFlow,
        app.conversationRepository.observeRecentConversations(limit = 3),
        app.screenCaptureManager.hasActiveProjection,
        permissionsTrigger,
        quickAskState
    ) { values ->
        val isServiceRunning = values[0] as Boolean
        val isPanelOpen = values[1] as Boolean
        val hasKey = values[2] as Boolean
        val settings = values[3] as AssistantSettings
        @Suppress("UNCHECKED_CAST")
        val recent = values[4] as List<ConversationEntity>
        val hasProjection = values[5] as Boolean
        val askState = values[7] as QuickAskUiState

        val usingLiveMode = settings.preferLiveApi && hasKey
        val resolvedConnectionState = when (settings.apiConnectionState) {
            ApiConnectionState.NOT_CONFIGURED -> ApiConnectionState.CONNECTED
            else -> settings.apiConnectionState
        }

        HomeUiState(
            isAssistantActive = isServiceRunning,
            isPanelOpen = isPanelOpen,
            hasApiKey = hasKey,
            apiConnectionState = resolvedConnectionState,
            apiConnectionMessage = settings.apiConnectionMessage,
            selectedModelId = if (usingLiveMode) settings.selectedLiveModelId else settings.selectedModelId,
            preferLiveApi = usingLiveMode,
            hasOverlayPermission = Settings.canDrawOverlays(app),
            hasMicPermission = hasMicPermission(app),
            hasScreenCaptureSession = hasProjection,
            recentConversations = recent,
            quickAskState = askState
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HomeUiState()
    )

    fun refreshPermissions() {
        permissionsTrigger.value += 1
    }

    fun submitQuickAsk(prompt: String) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) return

        quickAskJob?.cancel()
        quickAskJob = viewModelScope.launch {
            quickAskState.value = QuickAskUiState.Loading
            try {
                val screenBytes = app.screenCaptureManager.getLatestScreenJpeg()
                when (
                    val result = app.geminiRepository.askWithScreenContextStream(
                        userPrompt = trimmed,
                        history = emptyList(),
                        screenJpegBytes = screenBytes,
                        onPartialText = { partial ->
                            if (partial.isNotEmpty()) {
                                quickAskState.value = QuickAskUiState.Streaming(partial)
                            }
                        }
                    )
                ) {
                    is GeminiResult.Success -> {
                        val response = result.data
                        quickAskState.value = QuickAskUiState.Success(
                            text = response.text,
                            modelUsed = response.modelUsed,
                            usedFallback = response.usedFallback
                        )
                        val settings = app.preferences.settingsFlow.first()
                        val convId = app.conversationRepository.createConversation(
                            title = trimmed.take(56),
                            language = settings.language.code,
                            modelUsed = response.modelUsed
                        )
                        app.conversationRepository.appendMessage(
                            conversationId = convId,
                            role = "user",
                            content = trimmed,
                            inputType = "text",
                            language = settings.language.code,
                            hasScreenContext = screenBytes != null
                        )
                        app.conversationRepository.appendMessage(
                            conversationId = convId,
                            role = "assistant",
                            content = response.text,
                            inputType = "text",
                            language = settings.language.code,
                            hasScreenContext = false
                        )
                    }
                    is GeminiResult.Error -> {
                        quickAskState.value = QuickAskUiState.Error(result.message)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Quick Ask Gemini failed", e)
                quickAskState.value = QuickAskUiState.Error(
                    e.localizedMessage ?: "Unable to reach Gemini right now."
                )
            }
        }
    }

    fun clearQuickAsk() {
        quickAskJob?.cancel()
        quickAskState.value = QuickAskUiState.Idle
    }

    private fun hasMicPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    class Factory(private val app: GeminiAssistantApplication) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HomeViewModel(app) as T
        }
    }

    companion object {
        private const val TAG = "HomeViewModel"
    }
}
