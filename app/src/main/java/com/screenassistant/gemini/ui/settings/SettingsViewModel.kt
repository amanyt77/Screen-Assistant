package com.screenassistant.gemini.ui.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.screenassistant.gemini.GeminiAssistantApplication
import com.screenassistant.gemini.ai.GeminiModelInfo
import com.screenassistant.gemini.data.preferences.ApiConnectionState
import com.screenassistant.gemini.data.preferences.AssistantLanguage
import com.screenassistant.gemini.data.preferences.AssistantSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: AssistantSettings = AssistantSettings(),
    val hasApiKey: Boolean = false,
    val maskedApiKey: String = "",
    val availableModels: List<GeminiModelInfo> = emptyList(),
    val isTestingConnection: Boolean = false,
    val feedbackMessage: String? = null,
    val hasOverlayPermission: Boolean = false,
    val hasMicPermission: Boolean = false,
    val hasScreenCaptureSession: Boolean = false,
    val savedConversationCount: Int = 0
)

class SettingsViewModel(
    private val app: GeminiAssistantApplication
) : ViewModel() {

    private val isTesting = MutableStateFlow(false)
    private val feedback = MutableStateFlow<String?>(null)
    private val refreshTick = MutableStateFlow(0)

    val uiState: StateFlow<SettingsUiState> = combine(
        app.preferences.settingsFlow,
        app.apiKeyManager.hasApiKey,
        app.geminiRepository.availableModels,
        isTesting,
        feedback,
        app.screenCaptureManager.hasActiveProjection,
        app.conversationRepository.observeAllConversations(),
        refreshTick
    ) { values ->
        val settings = values[0] as AssistantSettings
        val hasKey = values[1] as Boolean
        @Suppress("UNCHECKED_CAST")
        val models = values[2] as List<GeminiModelInfo>
        val testing = values[3] as Boolean
        val msg = values[4] as String?
        val hasProjection = values[5] as Boolean
        @Suppress("UNCHECKED_CAST")
        val convList = values[6] as List<*>

        SettingsUiState(
            settings = settings,
            hasApiKey = hasKey,
            maskedApiKey = if (hasKey) app.apiKeyManager.getMaskedApiKey() else "",
            availableModels = models,
            isTestingConnection = testing,
            feedbackMessage = msg,
            hasOverlayPermission = Settings.canDrawOverlays(app),
            hasMicPermission = hasMicPermission(app),
            hasScreenCaptureSession = hasProjection,
            savedConversationCount = convList.size
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsUiState()
    )

    fun refreshPermissions() {
        refreshTick.value += 1
    }

    fun clearFeedback() {
        feedback.value = null
    }

    fun saveApiKey(rawKey: String) {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            feedback.value = "Please enter a valid Gemini API key."
            return
        }
        val saved = app.apiKeyManager.saveApiKey(trimmed)
        viewModelScope.launch {
            if (saved) {
                app.preferences.setApiConnectionStatus(
                    ApiConnectionState.KEY_SAVED,
                    "API key encrypted locally. Tap Test Connection to verify."
                )
                feedback.value = "API key encrypted & saved in Android Keystore."
            } else {
                feedback.value = "Failed to encrypt and save API key."
            }
        }
    }

    fun removeApiKey() {
        app.apiKeyManager.clearApiKey()
        viewModelScope.launch {
            app.preferences.setPreferLiveApi(false)
            app.preferences.setApiConnectionStatus(
                ApiConnectionState.CONNECTED,
                AssistantSettings.DEFAULT_CONNECTION_MESSAGE
            )
            feedback.value = "Optional personal API key removed. Using built-in Firebase AI Logic."
        }
    }

    fun testApiConnection() {
        if (isTesting.value) return
        viewModelScope.launch {
            isTesting.value = true
            val result = app.geminiRepository.testConnectionAndRefreshModels()
            feedback.value = result.message
            isTesting.value = false
        }
    }

    fun selectRestModel(modelId: String) {
        viewModelScope.launch { app.preferences.setSelectedModel(modelId) }
    }

    fun selectLiveModel(modelId: String) {
        viewModelScope.launch { app.preferences.setSelectedLiveModel(modelId) }
    }

    fun setPreferLiveApi(enabled: Boolean) {
        viewModelScope.launch { app.preferences.setPreferLiveApi(enabled) }
    }

    fun setLanguage(language: AssistantLanguage) {
        viewModelScope.launch { app.preferences.setLanguage(language) }
    }

    fun setVoiceResponseEnabled(enabled: Boolean) {
        viewModelScope.launch { app.preferences.setVoiceResponseEnabled(enabled) }
    }

    fun setVoiceOutputVolume(volume: Float) {
        viewModelScope.launch {
            app.preferences.setVoiceOutputVolume(volume)
            app.voiceOutputManager.setVolume(volume)
        }
    }

    fun setSpeechSpeed(speed: Float) {
        viewModelScope.launch { app.preferences.setSpeechSpeed(speed) }
    }

    fun setDefaultMicMuted(muted: Boolean) {
        viewModelScope.launch { app.preferences.setDefaultMicMuted(muted) }
    }

    fun setDefaultSpeakerMuted(muted: Boolean) {
        viewModelScope.launch { app.preferences.setDefaultSpeakerMuted(muted) }
    }

    fun setAutoCaptureOnOpen(enabled: Boolean) {
        viewModelScope.launch { app.preferences.setAutoCaptureOnPanelOpen(enabled) }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            app.conversationRepository.clearAllHistory()
            feedback.value = "All local conversation history cleared."
        }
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
            return SettingsViewModel(app) as T
        }
    }
}
