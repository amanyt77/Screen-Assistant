package com.screenassistant.gemini.ai

import com.screenassistant.gemini.data.preferences.AssistantLanguage
import com.screenassistant.gemini.data.preferences.AssistantSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiResponseHandlerTest {

    @Test
    fun `sanitizeErrorMessage redacts api keys`() {
        val leaked = "Invalid key AIzaSyAbCdEfGhIjKlMnOpQrStUvWxYz123456 in request"
        val sanitized = GeminiResponseHandler.sanitizeErrorMessage(leaked, 400)
        assertFalse(sanitized.contains("AIzaSy"))
        assertTrue(sanitized.contains("[REDACTED_KEY]"))
    }

    @Test
    fun `buildSystemInstruction reflects Hindi language and screen context`() {
        val instruction = GeminiResponseHandler.buildSystemInstruction(
            language = AssistantLanguage.HINDI,
            hasScreenContext = true
        )
        assertTrue(instruction.contains("Hindi", ignoreCase = true))
        assertTrue(instruction.contains("screenshot", ignoreCase = true))
    }

    @Test
    fun `default model provider uses gemini-3-8-live and strictly separates Live vs REST models`() {
        val provider = GeminiModelProvider()
        val liveModels = provider.getLiveModels()
        val restModels = provider.getRestModels()

        assertTrue(liveModels.isNotEmpty())
        assertTrue(restModels.isNotEmpty())
        assertEquals("gemini-3.8-live", liveModels.first().id)
        assertTrue(liveModels.all { it.supportsLiveBidi })
        assertTrue(restModels.all { it.supportsGenerateContent })
        assertFalse(liveModels.any { it.id == "gemini-2.5-flash" })
    }

    @Test
    fun `retired preview live model IDs migrate automatically to gemini-3-8-live`() {
        assertEquals(
            "gemini-3.8-live",
            AssistantSettings.migrateLiveModelId("gemini-2.5-flash-native-audio-preview-12-2025")
        )
        assertEquals(
            "gemini-3.8-live",
            AssistantSettings.migrateLiveModelId("gemini-live-2.5-flash-preview")
        )
        assertEquals(
            "gemini-3.1-flash-live-preview",
            AssistantSettings.migrateLiveModelId("gemini-3.1-flash-live-preview")
        )
    }

    @Test
    fun `parseGenerateContentResponse extracts text and handles safety blocks`() {
        val okJson = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [{"text": "You are viewing Android Settings."}]
                  }
                }
              ]
            }
        """.trimIndent()
        val okResult = GeminiResponseHandler.parseGenerateContentResponse(okJson)
        assertTrue(okResult is GeminiResult.Success)
        assertEquals("You are viewing Android Settings.", (okResult as GeminiResult.Success).data)

        val blockedJson = """{"promptFeedback": {"blockReason": "SAFETY"}}"""
        val blockedResult = GeminiResponseHandler.parseGenerateContentResponse(blockedJson)
        assertTrue(blockedResult is GeminiResult.Error)
        assertTrue((blockedResult as GeminiResult.Error).message.contains("SAFETY"))
    }

    @Test
    fun `parseModelsListResponse separates bidiGenerateContent and generateContent models`() {
        val modelsJson = """
            {
              "models": [
                {
                  "name": "models/gemini-3.8-live",
                  "displayName": "Gemini 3.8 Live",
                  "supportedGenerationMethods": ["bidiGenerateContent"],
                  "inputTokenLimit": 131072
                },
                {
                  "name": "models/gemini-2.5-flash",
                  "displayName": "Gemini 2.5 Flash",
                  "supportedGenerationMethods": ["generateContent"],
                  "inputTokenLimit": 1048576
                }
              ]
            }
        """.trimIndent()
        val parsed = GeminiResponseHandler.parseModelsListResponse(modelsJson)
        assertTrue(parsed is GeminiResult.Success)
        val list = (parsed as GeminiResult.Success).data
        assertEquals(2, list.size)
        assertTrue(list.first { it.id == "gemini-3.8-live" }.supportsLiveBidi)
        assertFalse(list.first { it.id == "gemini-3.8-live" }.supportsGenerateContent)
        assertTrue(list.first { it.id == "gemini-2.5-flash" }.supportsGenerateContent)
        assertFalse(list.first { it.id == "gemini-2.5-flash" }.supportsLiveBidi)
    }
}
