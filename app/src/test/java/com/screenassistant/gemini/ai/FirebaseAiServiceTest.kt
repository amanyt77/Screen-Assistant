package com.screenassistant.gemini.ai

import com.google.firebase.ai.type.ThinkingLevel
import com.screenassistant.gemini.data.preferences.AssistantSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class FirebaseAiServiceTest {

    @Test
    fun `gemini-4-hydrogen never receives MINIMAL thinking level`() {
        assertEquals(
            ThinkingLevel.LOW,
            FirebaseAiService.defaultThinkingLevelFor(FirebaseAiService.PRIMARY_MODEL_ID)
        )
        assertEquals(
            ThinkingLevel.LOW,
            FirebaseAiService.resolveSupportedThinkingLevel(
                FirebaseAiService.PRIMARY_MODEL_ID,
                ThinkingLevel.MINIMAL
            )
        )
        assertEquals(
            ThinkingLevel.MINIMAL,
            FirebaseAiService.defaultThinkingLevelFor(FirebaseAiService.FALLBACK_MODEL_ID)
        )
    }

    @Test
    fun `retired rest models migrate to gemini-4-hydrogen`() {
        assertEquals("gemini-4-hydrogen", AssistantSettings.migrateRestModelId("gemini-2.5-flash"))
        assertEquals("gemini-4-hydrogen", AssistantSettings.migrateRestModelId("gemini-2.0-flash"))
        assertEquals("gemini-4-hydrogen", AssistantSettings.migrateRestModelId(null))
        assertEquals("gemini-3.5-flash-lite", AssistantSettings.migrateRestModelId("gemini-3.5-flash-lite"))
    }

    @Test
    fun `resolveFirebaseModelId defaults unsupported ids to gemini-4-hydrogen`() {
        assertEquals("gemini-4-hydrogen", FirebaseAiService.resolveFirebaseModelId("gemini-2.5-flash"))
        assertEquals("gemini-3.5-flash-lite", FirebaseAiService.resolveFirebaseModelId("gemini-3.5-flash-lite"))
        assertEquals("gemini-3.8-flash", FirebaseAiService.resolveFirebaseModelId("gemini-3.8-flash"))
    }
}
