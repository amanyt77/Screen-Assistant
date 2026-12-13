package com.screenassistant.gemini.ai

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class GeminiLiveProtocolTest {

    @Test
    fun `buildSetupMessage formats official gemini-3-8-live setup payload`() {
        val raw = GeminiLiveProtocol.buildSetupMessage(
            modelId = "gemini-3.8-live",
            systemInstruction = "Respond concisely in Hindi or English."
        )
        val root = JSONObject(raw)
        val setup = root.getJSONObject("setup")
        assertEquals("models/gemini-3.8-live", setup.getString("model"))

        val genConfig = setup.getJSONObject("generationConfig")
        assertEquals("AUDIO", genConfig.getJSONArray("responseModalities").getString(0))
        assertEquals(
            "Kore",
            genConfig.getJSONObject("speechConfig")
                .getJSONObject("voiceConfig")
                .getJSONObject("prebuiltVoiceConfig")
                .getString("voiceName")
        )
        assertTrue(setup.has("inputAudioTranscription"))
        assertTrue(setup.has("outputAudioTranscription"))
        assertEquals(
            "Respond concisely in Hindi or English.",
            setup.getJSONObject("systemInstruction")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
        )
    }

    @Test
    fun `realtime audio and video payloads use non-deprecated fields`() {
        val audioJson = JSONObject(GeminiLiveProtocol.buildRealtimeAudioMessage("AAAA"))
        val audioInput = audioJson.getJSONObject("realtimeInput")
        assertFalse(audioInput.has("mediaChunks"))
        assertEquals("audio/pcm;rate=16000", audioInput.getJSONObject("audio").getString("mimeType"))
        assertEquals("AAAA", audioInput.getJSONObject("audio").getString("data"))

        val videoJson = JSONObject(GeminiLiveProtocol.buildRealtimeVideoFrameMessage("/9j/4AAQ"))
        val videoInput = videoJson.getJSONObject("realtimeInput")
        assertFalse(videoInput.has("mediaChunks"))
        assertEquals("image/jpeg", videoInput.getJSONObject("video").getString("mimeType"))
        assertEquals("/9j/4AAQ", videoInput.getJSONObject("video").getString("data"))

        val endJson = JSONObject(GeminiLiveProtocol.buildAudioStreamEndMessage())
        assertTrue(endJson.getJSONObject("realtimeInput").getBoolean("audioStreamEnd"))
    }

    @Test
    fun `parseServerMessage handles setupComplete, audio chunks, transcripts, interruption, and turnComplete`() {
        val decoder: (String) -> ByteArray = { Base64.getDecoder().decode(it) }

        val setupEvents = GeminiLiveProtocol.parseServerMessage("""{"setupComplete":{}}""", decoder)
        assertEquals(listOf(LiveSessionEvent.SetupComplete), setupEvents)

        val pcmSample = byteArrayOf(0x01, 0x02, 0x03, 0x04)
        val encodedPcm = Base64.getEncoder().encodeToString(pcmSample)
        val serverMsg = """
            {
              "serverContent": {
                "interrupted": true,
                "inputTranscription": { "text": "यह स्क्रीन क्या दिखा रही है?" },
                "outputTranscription": { "text": "यह सेटिंग्स स्क्रीन है।" },
                "modelTurn": {
                  "parts": [
                    {
                      "inlineData": {
                        "mimeType": "audio/pcm;rate=24000",
                        "data": "$encodedPcm"
                      }
                    }
                  ]
                },
                "turnComplete": true
              }
            }
        """.trimIndent()

        val events = GeminiLiveProtocol.parseServerMessage(serverMsg, decoder)
        assertTrue(events.any { it is LiveSessionEvent.Interrupted })
        assertTrue(events.any { it is LiveSessionEvent.InputTranscript && it.text.contains("स्क्रीन") })
        assertTrue(events.any { it is LiveSessionEvent.OutputTranscript && it.text.contains("सेटिंग्स") })
        val audioEvent = events.filterIsInstance<LiveSessionEvent.AudioOutputChunk>().single()
        assertArrayEquals(pcmSample, audioEvent.pcm24kBytes)
        assertTrue(events.any { it is LiveSessionEvent.TurnComplete })
    }
}
