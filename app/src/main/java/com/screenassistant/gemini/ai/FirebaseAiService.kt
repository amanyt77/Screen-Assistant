package com.screenassistant.gemini.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private const val TAG = "FirebaseAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class FirebaseAiResponse(
    val text: String,
    val modelUsed: String,
    val usedFallback: Boolean
)

/**
 * Keyless Firebase AI Logic client backed by App Check.
 * Uses gemini-4-hydrogen (ThinkingLevel.LOW) by default with automatic split-timeout
 * failover to gemini-3.5-flash-lite (ThinkingLevel.MINIMAL) on transient failures.
 *
 * IMPORTANT: All Firebase.ai model instances are created lazily so Firebase.ai is never
 * touched before configureAppCheck(this, intent) runs in MainActivity.onCreate().
 */
class FirebaseAiService {

    private val defaultPrimaryHealthModel: GenerativeModel by lazy {
        createModel(
            modelName = PRIMARY_MODEL_ID,
            level = ThinkingLevel.LOW,
            systemInstructionText = null
        )
    }

    private val defaultFallbackHealthModel: GenerativeModel by lazy {
        createModel(
            modelName = FALLBACK_MODEL_ID,
            level = ThinkingLevel.MINIMAL,
            systemInstructionText = null
        )
    }

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstructionText: String?
    ): GenerativeModel {
        val safeLevel = resolveSupportedThinkingLevel(modelName, level)
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = safeLevel
                }
                temperature = 0.65f
                maxOutputTokens = 1024
            },
            systemInstruction = systemInstructionText?.takeIf { it.isNotBlank() }?.let { sys ->
                content { text(sys) }
            }
        )
    }

    suspend fun testConnection(preferredModelId: String = PRIMARY_MODEL_ID): GeminiResult<FirebaseAiResponse> =
        withContext(Dispatchers.IO) {
            val primaryName = resolveFirebaseModelId(preferredModelId)
            val primaryModel = if (primaryName == PRIMARY_MODEL_ID) {
                defaultPrimaryHealthModel
            } else {
                createModel(
                    modelName = primaryName,
                    level = defaultThinkingLevelFor(primaryName),
                    systemInstructionText = null
                )
            }

            try {
                val reply = withTimeout(PRIMARY_TIMEOUT_MS) {
                    collectStreamedText(
                        model = primaryModel,
                        contents = listOf(content("user") { text("Reply with OK.") }),
                        onPartialText = {}
                    )
                }
                GeminiResult.Success(
                    FirebaseAiResponse(
                        text = reply.ifBlank { "OK" },
                        modelUsed = primaryName,
                        usedFallback = false
                    )
                )
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                if (primaryName == FALLBACK_MODEL_ID) {
                    Log.e(TAG, "Firebase AI Logic health check timed out on $primaryName", e)
                    return@withContext GeminiResult.Error(
                        "Connection timed out on $primaryName. Please check network connectivity."
                    )
                }
                Log.w(TAG, "$primaryName timed out during health check, falling back to $FALLBACK_MODEL_ID", e)
                runHealthFallback()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (primaryName != FALLBACK_MODEL_ID && isTransientAiFailure(e)) {
                    Log.w(TAG, "$primaryName transient health check failure, falling back to $FALLBACK_MODEL_ID", e)
                    runHealthFallback()
                } else {
                    Log.e(TAG, "Firebase AI Logic health check failed on $primaryName", e)
                    GeminiResult.Error(formatUserFacingError(e))
                }
            }
        }

    private suspend fun runHealthFallback(): GeminiResult<FirebaseAiResponse> {
        return try {
            val reply = withTimeout(FALLBACK_TIMEOUT_MS) {
                collectStreamedText(
                    model = defaultFallbackHealthModel,
                    contents = listOf(content("user") { text("Reply with OK.") }),
                    onPartialText = {}
                )
            }
            GeminiResult.Success(
                FirebaseAiResponse(
                    text = reply.ifBlank { "OK" },
                    modelUsed = FALLBACK_MODEL_ID,
                    usedFallback = true
                )
            )
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.e(TAG, "Firebase AI Logic fallback health check timed out", e)
            GeminiResult.Error("Connection timed out on both primary and fallback Gemini models.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI Logic fallback health check failed", e)
            GeminiResult.Error(formatUserFacingError(e))
        }
    }

    suspend fun streamMultimodalResponse(
        preferredModelId: String,
        systemInstruction: String,
        history: List<ConversationTurn>,
        userPrompt: String,
        screenJpegBytes: ByteArray?,
        onPartialText: (String) -> Unit = {}
    ): GeminiResult<FirebaseAiResponse> = withContext(Dispatchers.IO) {
        var decodedBitmap: Bitmap? = null
        try {
            if (screenJpegBytes != null && screenJpegBytes.isNotEmpty()) {
                decodedBitmap = BitmapFactory.decodeByteArray(screenJpegBytes, 0, screenJpegBytes.size)
            }

            val contents = buildRequestContents(
                history = history,
                userPrompt = userPrompt,
                screenBitmap = decodedBitmap
            )

            val primaryName = resolveFirebaseModelId(preferredModelId)
            val primaryModel = createModel(
                modelName = primaryName,
                level = defaultThinkingLevelFor(primaryName),
                systemInstructionText = systemInstruction
            )

            try {
                val text = withTimeout(PRIMARY_TIMEOUT_MS) {
                    collectStreamedText(primaryModel, contents, onPartialText)
                }
                if (text.isBlank()) {
                    GeminiResult.Error("Gemini returned an empty response. Please try asking again.")
                } else {
                    GeminiResult.Success(
                        FirebaseAiResponse(
                            text = text,
                            modelUsed = primaryName,
                            usedFallback = false
                        )
                    )
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                if (primaryName == FALLBACK_MODEL_ID) {
                    Log.e(TAG, "Streaming request timed out on $primaryName", e)
                    return@withContext GeminiResult.Error(
                        "Request timed out. Please try again with a shorter question."
                    )
                }
                Log.w(TAG, "$primaryName timed out, failing over to $FALLBACK_MODEL_ID", e)
                runMultimodalFallback(systemInstruction, contents, onPartialText)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (primaryName != FALLBACK_MODEL_ID && isTransientAiFailure(e)) {
                    Log.w(TAG, "$primaryName transient error, failing over to $FALLBACK_MODEL_ID", e)
                    runMultimodalFallback(systemInstruction, contents, onPartialText)
                } else {
                    Log.e(TAG, "Firebase AI Logic inference failed on $primaryName", e)
                    GeminiResult.Error(formatUserFacingError(e))
                }
            }
        } finally {
            decodedBitmap?.recycle()
        }
    }

    private suspend fun runMultimodalFallback(
        systemInstruction: String,
        contents: List<Content>,
        onPartialText: (String) -> Unit
    ): GeminiResult<FirebaseAiResponse> {
        val fallbackModel = createModel(
            modelName = FALLBACK_MODEL_ID,
            level = ThinkingLevel.MINIMAL,
            systemInstructionText = systemInstruction
        )
        return try {
            val text = withTimeout(FALLBACK_TIMEOUT_MS) {
                collectStreamedText(fallbackModel, contents, onPartialText)
            }
            if (text.isBlank()) {
                GeminiResult.Error("Gemini fallback returned an empty response. Please try again.")
            } else {
                GeminiResult.Success(
                    FirebaseAiResponse(
                        text = text,
                        modelUsed = FALLBACK_MODEL_ID,
                        usedFallback = true
                    )
                )
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.e(TAG, "Fallback model $FALLBACK_MODEL_ID timed out", e)
            GeminiResult.Error("Request timed out after automatic fallback. Please try again.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Fallback model $FALLBACK_MODEL_ID failed", e)
            GeminiResult.Error(formatUserFacingError(e))
        }
    }

    private suspend fun collectStreamedText(
        model: GenerativeModel,
        contents: List<Content>,
        onPartialText: (String) -> Unit
    ): String {
        val builder = StringBuilder()
        model.generateContentStream(contents).collect { chunk ->
            val piece = chunk.text
            if (!piece.isNullOrEmpty()) {
                builder.append(piece)
                onPartialText(builder.toString().trim())
            }
        }
        return builder.toString().trim()
    }

    private fun buildRequestContents(
        history: List<ConversationTurn>,
        userPrompt: String,
        screenBitmap: Bitmap?
    ): List<Content> {
        val list = mutableListOf<Content>()
        history.takeLast(10).forEach { turn ->
            if (turn.text.isNotBlank()) {
                val role = if (turn.role == "assistant" || turn.role == "model") "model" else "user"
                list += content(role) { text(turn.text) }
            }
        }

        val promptText = if (screenBitmap != null) {
            "Current Android screen snapshot is attached. Answer the user's question concisely based on what is visible on screen.\n\nUser question: $userPrompt"
        } else {
            userPrompt
        }

        list += content("user") {
            if (screenBitmap != null) {
                image(screenBitmap)
            }
            text(promptText)
        }
        return list
    }

    private fun formatUserFacingError(e: Exception): String {
        val raw = e.localizedMessage?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
        return when {
            e is QuotaExceededException -> "Gemini quota exceeded right now. Please retry shortly."
            e is RequestTimeoutException -> "Gemini request timed out. Please try again."
            raw.contains("403") || raw.contains("App Check", ignoreCase = true) ->
                "Firebase App Check attestation error (HTTP 403): $raw"
            else -> "Gemini AI error: $raw"
        }
    }

    companion object {
        const val PRIMARY_MODEL_ID = "gemini-4-hydrogen"
        const val FALLBACK_MODEL_ID = "gemini-3.5-flash-lite"
        const val ALTERNATE_FLASH_MODEL_ID = "gemini-3.8-flash"

        val SUPPORTED_FIREBASE_MODELS: Set<String> = setOf(
            PRIMARY_MODEL_ID,
            FALLBACK_MODEL_ID,
            ALTERNATE_FLASH_MODEL_ID
        )

        fun resolveFirebaseModelId(candidate: String?): String =
            if (candidate != null && candidate in SUPPORTED_FIREBASE_MODELS) {
                candidate
            } else {
                PRIMARY_MODEL_ID
            }

        fun defaultThinkingLevelFor(modelName: String): ThinkingLevel =
            when (modelName) {
                FALLBACK_MODEL_ID -> ThinkingLevel.MINIMAL
                else -> ThinkingLevel.LOW
            }

        fun resolveSupportedThinkingLevel(modelName: String, requested: ThinkingLevel): ThinkingLevel =
            if (modelName != FALLBACK_MODEL_ID && requested == ThinkingLevel.MINIMAL) {
                // gemini-4-hydrogen and gemini-3.8-flash reject MINIMAL with HTTP 400
                ThinkingLevel.LOW
            } else {
                requested
            }

        fun isTransientAiFailure(e: Exception): Boolean {
            if (e is RequestTimeoutException || e is QuotaExceededException) {
                return true
            }
            if (e is ServerException) {
                val msg = e.message.orEmpty().lowercase()
                if (NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) return false
                return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                    TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
            }
            return false
        }
    }
}
