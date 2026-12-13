package com.screenassistant.gemini.ai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class GeminiModelInfo(
    val id: String,
    val displayName: String,
    val description: String,
    val supportsGenerateContent: Boolean,
    val supportsLiveBidi: Boolean,
    val inputTokenLimit: Int = 1048576
)

/**
 * Maintains the catalog of officially supported Gemini Developer API models,
 * strictly separating Live bidirectional audio models (bidiGenerateContent) from
 * standard multimodal GenerateContent models.
 */
class GeminiModelProvider {

    private val _models = MutableStateFlow(defaultModels())
    val models: StateFlow<List<GeminiModelInfo>> = _models.asStateFlow()

    fun updateFromRemote(remoteModels: List<GeminiModelInfo>) {
        if (remoteModels.isEmpty()) return
        val filtered = remoteModels
            .filter { model ->
                model.id.startsWith("gemini-") &&
                    !model.id.contains("embedding", ignoreCase = true) &&
                    !model.id.contains("aqa", ignoreCase = true) &&
                    !model.id.startsWith("gemini-1.") &&
                    (model.supportsGenerateContent || model.supportsLiveBidi)
            }
            .sortedWith(
                compareByDescending<GeminiModelInfo> { it.supportsLiveBidi }
                    .thenByDescending { it.id == DEFAULT_LIVE_MODEL_ID }
                    .thenByDescending { it.id.contains("3.") || it.id.contains("2.5") }
                    .thenBy { it.id }
            )

        if (filtered.isEmpty()) return

        // Ensure Live selector always retains verified Live models if the account catalog omitted them
        val hasRemoteLive = filtered.any { it.supportsLiveBidi }
        val merged = if (hasRemoteLive) {
            filtered
        } else {
            defaultModels().filter { it.supportsLiveBidi } + filtered
        }
        _models.value = merged.distinctBy { it.id }
    }

    /**
     * Standard multimodal REST models supporting generateContent.
     */
    fun getRestModels(): List<GeminiModelInfo> =
        _models.value.filter { it.supportsGenerateContent }

    /**
     * Strictly Live API models supporting bidiGenerateContent (never text-only models).
     */
    fun getLiveModels(): List<GeminiModelInfo> =
        _models.value.filter { it.supportsLiveBidi }

    fun supportsLiveBidi(modelId: String): Boolean {
        val found = _models.value.firstOrNull { it.id == modelId }
        if (found != null) return found.supportsLiveBidi
        return modelId.contains("-live", ignoreCase = true) ||
            modelId.contains("native-audio", ignoreCase = true)
    }

    companion object {
        const val DEFAULT_LIVE_MODEL_ID = "gemini-3.8-live"
        const val SECONDARY_LIVE_MODEL_ID = "gemini-3.1-flash-live-preview"
        const val DEFAULT_REST_MODEL_ID = FirebaseAiService.PRIMARY_MODEL_ID

        fun defaultModels(): List<GeminiModelInfo> = listOf(
            GeminiModelInfo(
                id = FirebaseAiService.PRIMARY_MODEL_ID,
                displayName = "Gemini 4 Hydrogen (Default)",
                description = "Flagship Firebase AI Logic multimodal model (ThinkingLevel.LOW) with automatic failover to Gemini 3.5 Flash-Lite. No API key required.",
                supportsGenerateContent = true,
                supportsLiveBidi = false,
                inputTokenLimit = 1048576
            ),
            GeminiModelInfo(
                id = FirebaseAiService.FALLBACK_MODEL_ID,
                displayName = "Gemini 3.5 Flash-Lite (Fast)",
                description = "Ultra-low latency Firebase AI Logic model (ThinkingLevel.MINIMAL) for instant interactive screen Q&A and automatic fallback.",
                supportsGenerateContent = true,
                supportsLiveBidi = false,
                inputTokenLimit = 1048576
            ),
            GeminiModelInfo(
                id = FirebaseAiService.ALTERNATE_FLASH_MODEL_ID,
                displayName = "Gemini 3.8 Flash",
                description = "Balanced Firebase AI Logic multimodal model (ThinkingLevel.LOW) with automatic Flash-Lite failover.",
                supportsGenerateContent = true,
                supportsLiveBidi = false,
                inputTokenLimit = 1048576
            ),
            GeminiModelInfo(
                id = DEFAULT_LIVE_MODEL_ID,
                displayName = "Gemini 3.8 Live (Optional Personal Key)",
                description = "Direct bidirectional WebSocket audio model (16kHz PCM input, 24kHz PCM output) when an optional personal Gemini API key is configured.",
                supportsGenerateContent = false,
                supportsLiveBidi = true,
                inputTokenLimit = 131072
            ),
            GeminiModelInfo(
                id = SECONDARY_LIVE_MODEL_ID,
                displayName = "Gemini 3.1 Flash Live (Optional Personal Key)",
                description = "Low-latency Live API audio fallback model for optional personal API key mode.",
                supportsGenerateContent = false,
                supportsLiveBidi = true,
                inputTokenLimit = 131072
            )
        )
    }
}
