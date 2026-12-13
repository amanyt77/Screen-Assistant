package com.screenassistant.gemini.ai

import com.screenassistant.gemini.data.preferences.ApiConnectionState
import com.screenassistant.gemini.data.preferences.AssistantLanguage
import com.screenassistant.gemini.data.preferences.AssistantPreferences
import com.screenassistant.gemini.security.ApiKeyManager
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

data class ConnectionTestResult(
    val success: Boolean,
    val message: String,
    val discoveredModelCount: Int = 0
)

/**
 * Coordinates Gemini inference across keyless Firebase AI Logic (default) and optional
 * personal-key Gemini Live API sessions.
 */
class GeminiRepository(
    private val apiKeyManager: ApiKeyManager,
    private val preferences: AssistantPreferences,
    private val firebaseAiService: FirebaseAiService,
    private val apiClient: GeminiApiClient,
    val modelProvider: GeminiModelProvider,
    val liveSessionManager: GeminiLiveSessionManager
) {

    val availableModels: StateFlow<List<GeminiModelInfo>> = modelProvider.models

    suspend fun testConnectionAndRefreshModels(): ConnectionTestResult {
        val settings = preferences.settingsFlow.first()
        preferences.setApiConnectionStatus(
            ApiConnectionState.TESTING,
            "Testing Firebase AI Logic connection…"
        )
        val startMs = System.currentTimeMillis()
        val aiResult = firebaseAiService.testConnection(settings.selectedModelId)

        val key = apiKeyManager.getApiKey()
        if (!key.isNullOrBlank()) {
            // Best-effort refresh of optional personal-key catalog when user saved one
            when (val catalog = apiClient.fetchAvailableModels(key)) {
                is GeminiResult.Success -> modelProvider.updateFromRemote(catalog.data)
                is GeminiResult.Error -> Unit
            }
        }

        return when (aiResult) {
            is GeminiResult.Success -> {
                val latency = System.currentTimeMillis() - startMs
                val fallbackSuffix = if (aiResult.data.usedFallback) " (via fallback)" else ""
                val msg = "Connected • Firebase AI Logic (${aiResult.data.modelUsed}$fallbackSuffix, ${latency}ms)"
                preferences.setApiConnectionStatus(ApiConnectionState.CONNECTED, msg)
                ConnectionTestResult(
                    success = true,
                    message = msg,
                    discoveredModelCount = modelProvider.models.value.size
                )
            }
            is GeminiResult.Error -> {
                preferences.setApiConnectionStatus(ApiConnectionState.ERROR, aiResult.message)
                ConnectionTestResult(false, aiResult.message)
            }
        }
    }

    suspend fun askWithScreenContextStream(
        userPrompt: String,
        history: List<ConversationTurn>,
        screenJpegBytes: ByteArray?,
        onPartialText: (String) -> Unit = {}
    ): GeminiResult<FirebaseAiResponse> {
        val settings = preferences.settingsFlow.first()
        val systemInstruction = GeminiResponseHandler.buildSystemInstruction(
            language = settings.language,
            hasScreenContext = screenJpegBytes != null
        )

        return firebaseAiService.streamMultimodalResponse(
            preferredModelId = settings.selectedModelId,
            systemInstruction = systemInstruction,
            history = history,
            userPrompt = userPrompt,
            screenJpegBytes = screenJpegBytes,
            onPartialText = onPartialText
        )
    }

    suspend fun askWithScreenContext(
        userPrompt: String,
        history: List<ConversationTurn>,
        screenJpegBytes: ByteArray?
    ): GeminiResult<String> {
        return when (
            val result = askWithScreenContextStream(
                userPrompt = userPrompt,
                history = history,
                screenJpegBytes = screenJpegBytes
            )
        ) {
            is GeminiResult.Success -> GeminiResult.Success(result.data.text)
            is GeminiResult.Error -> result
        }
    }

    suspend fun startLiveSession(hasScreenContext: Boolean): Boolean {
        val key = apiKeyManager.getApiKey() ?: return false
        val settings = preferences.settingsFlow.first()
        val systemInstruction = GeminiResponseHandler.buildSystemInstruction(
            language = settings.language,
            hasScreenContext = hasScreenContext
        )
        val liveModelId = if (modelProvider.supportsLiveBidi(settings.selectedLiveModelId)) {
            settings.selectedLiveModelId
        } else {
            GeminiModelProvider.DEFAULT_LIVE_MODEL_ID
        }
        liveSessionManager.connect(
            apiKey = key,
            modelId = liveModelId,
            systemInstruction = systemInstruction
        )
        return true
    }

    fun stopLiveSession() {
        liveSessionManager.disconnect()
    }

    fun getCurrentLanguageInstruction(language: AssistantLanguage, hasScreen: Boolean): String =
        GeminiResponseHandler.buildSystemInstruction(language, hasScreen)
}
