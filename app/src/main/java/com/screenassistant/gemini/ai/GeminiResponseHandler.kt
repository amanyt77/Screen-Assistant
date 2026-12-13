package com.screenassistant.gemini.ai

import com.screenassistant.gemini.data.preferences.AssistantLanguage
import org.json.JSONObject

sealed class GeminiResult<out T> {
    data class Success<T>(val data: T) : GeminiResult<T>()
    data class Error(val message: String, val httpCode: Int? = null) : GeminiResult<Nothing>()
}

object GeminiResponseHandler {

    fun buildSystemInstruction(
        language: AssistantLanguage,
        hasScreenContext: Boolean
    ): String {
        val languageDirective = when (language) {
            AssistantLanguage.HINDI ->
                "Always reply naturally in clear conversational Hindi (Devanagari script). Keep technical terms easy to understand when spoken aloud."
            AssistantLanguage.ENGLISH ->
                "Always reply naturally in clear, concise conversational English."
            AssistantLanguage.AUTO ->
                "Detect whether the user speaks in Hindi, Hinglish, or English, and reply naturally in the same language. If Hindi is spoken, reply in natural conversational Hindi."
        }
        val screenDirective = if (hasScreenContext) {
            "A user-authorized screenshot of their current Android screen is attached. Use it to answer accurately and concisely. Do not claim you can see live updates after the snapshot unless the user taps Refresh Screen."
        } else {
            "No screenshot is currently attached. Answer based on the voice conversation, and mention that the user can tap Refresh Screen if they want you to look at their screen."
        }
        return buildString {
            append("You are Gemini Screen Assistant, a voice-first Android assistant. ")
            append("Keep responses clear, direct, and easy to listen to (avoid long markdown tables or excessive formatting). ")
            append(languageDirective)
            append(" ")
            append(screenDirective)
        }
    }

    fun parseGenerateContentResponse(rawJson: String): GeminiResult<String> {
        return try {
            val root = JSONObject(rawJson)
            if (root.has("error")) {
                val err = root.optJSONObject("error")
                val msg = err?.optString("message").orEmpty().ifBlank { "Gemini API error" }
                val code = err?.optInt("code", 0)?.takeIf { it > 0 }
                return GeminiResult.Error(sanitizeErrorMessage(msg, code), code)
            }

            val candidates = root.optJSONArray("candidates")
            if (candidates == null || candidates.length() == 0) {
                val blockReason = root.optJSONObject("promptFeedback")?.optString("blockReason")
                return if (!blockReason.isNullOrBlank()) {
                    GeminiResult.Error("Response blocked by safety filter ($blockReason).")
                } else {
                    GeminiResult.Error("Gemini returned an empty response.")
                }
            }

            val firstCandidate = candidates.getJSONObject(0)
            val content = firstCandidate.optJSONObject("content")
            val parts = content?.optJSONArray("parts")
            val textBuilder = StringBuilder()
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i)
                    val text = part?.optString("text")
                    if (!text.isNullOrBlank()) {
                        if (textBuilder.isNotEmpty()) textBuilder.append("\n")
                        textBuilder.append(text.trim())
                    }
                }
            }

            val finalText = textBuilder.toString().trim()
            if (finalText.isEmpty()) {
                val finishReason = firstCandidate.optString("finishReason")
                GeminiResult.Error("No text returned (finish reason: ${finishReason.ifBlank { "unknown" }}).")
            } else {
                GeminiResult.Success(finalText)
            }
        } catch (e: Exception) {
            GeminiResult.Error("Unable to parse Gemini response: ${e.message ?: "invalid JSON"}")
        }
    }

    fun parseModelsListResponse(rawJson: String): GeminiResult<List<GeminiModelInfo>> {
        return try {
            val root = JSONObject(rawJson)
            if (root.has("error")) {
                val err = root.optJSONObject("error")
                val msg = err?.optString("message").orEmpty().ifBlank { "Unable to list models" }
                val code = err?.optInt("code", 0)?.takeIf { it > 0 }
                return GeminiResult.Error(sanitizeErrorMessage(msg, code), code)
            }

            val modelsArray = root.optJSONArray("models") ?: return GeminiResult.Success(emptyList())
            val results = mutableListOf<GeminiModelInfo>()
            for (i in 0 until modelsArray.length()) {
                val item = modelsArray.optJSONObject(i) ?: continue
                val fullName = item.optString("name")
                val id = fullName.removePrefix("models/")
                if (!id.startsWith("gemini-")) continue
                val displayName = item.optString("displayName").ifBlank { id }
                val description = item.optString("description")
                val tokenLimit = item.optInt("inputTokenLimit", 1048576)
                val methodsArr = item.optJSONArray("supportedGenerationMethods")
                val methods = mutableSetOf<String>()
                if (methodsArr != null) {
                    for (m in 0 until methodsArr.length()) {
                        methods.add(methodsArr.optString(m))
                    }
                }
                val supportsGen = methods.contains("generateContent")
                val supportsLive = methods.contains("bidiGenerateContent")
                if (supportsGen || supportsLive) {
                    results.add(
                        GeminiModelInfo(
                            id = id,
                            displayName = displayName,
                            description = description,
                            supportsGenerateContent = supportsGen,
                            supportsLiveBidi = supportsLive,
                            inputTokenLimit = tokenLimit
                        )
                    )
                }
            }
            GeminiResult.Success(results)
        } catch (e: Exception) {
            GeminiResult.Error("Failed to parse models list: ${e.message ?: "unknown error"}")
        }
    }

    fun sanitizeErrorMessage(rawMessage: String, httpCode: Int? = null): String {
        val cleaned = rawMessage.replace(Regex("AIza[0-9A-Za-z\\-_]{20,}"), "[REDACTED_KEY]")
        return when (httpCode) {
            400 -> "Invalid request: $cleaned"
            401, 403 -> "Authentication failed. Please verify your Gemini API key and permissions."
            404 -> "Selected model is unavailable for this API key. Try refreshing models in Settings."
            429 -> "API quota or rate limit exceeded. Please check your Google AI Studio quota."
            in 500..599 -> "Gemini service is temporarily unavailable (HTTP $httpCode). Please retry."
            else -> cleaned.ifBlank { "Network or API error occurred." }
        }
    }
}
