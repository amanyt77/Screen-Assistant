package com.screenassistant.gemini.ai

import android.util.Base64
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

sealed class LiveSessionEvent {
    data object SetupComplete : LiveSessionEvent()
    data class InputTranscript(val text: String) : LiveSessionEvent()
    data class OutputTranscript(val text: String) : LiveSessionEvent()
    data class ModelText(val text: String) : LiveSessionEvent()
    data class AudioOutputChunk(val pcm24kBytes: ByteArray) : LiveSessionEvent()
    data object Interrupted : LiveSessionEvent()
    data object TurnComplete : LiveSessionEvent()
    data class Error(val message: String) : LiveSessionEvent()
    data class Closed(val reason: String, val normalClosure: Boolean = false) : LiveSessionEvent()
}

/**
 * Pure JSON protocol encoder/decoder for the official Gemini Developer Live API
 * (v1beta BidiGenerateContent). Uses non-deprecated realtimeInput.audio and
 * realtimeInput.video fields and header-based x-goog-api-key authentication.
 */
object GeminiLiveProtocol {
    const val LIVE_WS_ENDPOINT =
        "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
    const val API_KEY_HEADER = "x-goog-api-key"
    const val AUDIO_INPUT_MIME = "audio/pcm;rate=16000"
    const val VIDEO_FRAME_MIME = "image/jpeg"
    const val DEFAULT_VOICE_NAME = "Kore"

    fun buildSetupMessage(
        modelId: String,
        systemInstruction: String,
        voiceName: String = DEFAULT_VOICE_NAME
    ): String {
        val cleanModel = if (modelId.startsWith("models/")) modelId else "models/$modelId"
        return JSONObject().put(
            "setup",
            JSONObject().apply {
                put("model", cleanModel)
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("responseModalities", JSONArray().put("AUDIO"))
                        put(
                            "speechConfig",
                            JSONObject().put(
                                "voiceConfig",
                                JSONObject().put(
                                    "prebuiltVoiceConfig",
                                    JSONObject().put("voiceName", voiceName)
                                )
                            )
                        )
                    }
                )
                if (systemInstruction.isNotBlank()) {
                    put(
                        "systemInstruction",
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", systemInstruction))
                        )
                    )
                }
                put("inputAudioTranscription", JSONObject())
                put("outputAudioTranscription", JSONObject())
            }
        ).toString()
    }

    fun buildRealtimeAudioMessage(base64Pcm16k: String): String {
        return JSONObject().put(
            "realtimeInput",
            JSONObject().put(
                "audio",
                JSONObject()
                    .put("mimeType", AUDIO_INPUT_MIME)
                    .put("data", base64Pcm16k)
            )
        ).toString()
    }

    fun buildRealtimeVideoFrameMessage(base64Jpeg: String): String {
        return JSONObject().put(
            "realtimeInput",
            JSONObject().put(
                "video",
                JSONObject()
                    .put("mimeType", VIDEO_FRAME_MIME)
                    .put("data", base64Jpeg)
            )
        ).toString()
    }

    fun buildAudioStreamEndMessage(): String {
        return JSONObject().put(
            "realtimeInput",
            JSONObject().put("audioStreamEnd", true)
        ).toString()
    }

    fun parseServerMessage(
        rawJson: String,
        base64Decoder: (String) -> ByteArray
    ): List<LiveSessionEvent> {
        val events = mutableListOf<LiveSessionEvent>()
        val root = try {
            JSONObject(rawJson)
        } catch (_: Exception) {
            return emptyList()
        }

        if (root.has("setupComplete")) {
            events.add(LiveSessionEvent.SetupComplete)
            return events
        }

        if (root.has("error")) {
            val errObj = root.optJSONObject("error")
            val errMsg = errObj?.optString("message").orEmpty()
            val code = errObj?.optInt("code", 0)?.takeIf { it > 0 }
            events.add(LiveSessionEvent.Error(GeminiResponseHandler.sanitizeErrorMessage(errMsg, code)))
            return events
        }

        val serverContent = root.optJSONObject("serverContent") ?: return events

        if (serverContent.optBoolean("interrupted", false)) {
            events.add(LiveSessionEvent.Interrupted)
        }

        serverContent.optJSONObject("inputTranscription")?.optString("text")
            ?.takeIf { it.isNotBlank() }
            ?.let { events.add(LiveSessionEvent.InputTranscript(it)) }

        serverContent.optJSONObject("outputTranscription")?.optString("text")
            ?.takeIf { it.isNotBlank() }
            ?.let { events.add(LiveSessionEvent.OutputTranscript(it)) }

        val modelTurn = serverContent.optJSONObject("modelTurn")
        val parts = modelTurn?.optJSONArray("parts")
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                val inlineData = part.optJSONObject("inlineData")
                if (inlineData != null) {
                    val mime = inlineData.optString("mimeType")
                    val data = inlineData.optString("data")
                    if (mime.startsWith("audio/pcm", ignoreCase = true) && data.isNotBlank()) {
                        runCatching { base64Decoder(data) }
                            .getOrNull()
                            ?.takeIf { it.isNotEmpty() }
                            ?.let { events.add(LiveSessionEvent.AudioOutputChunk(it)) }
                    }
                }
                val text = part.optString("text")
                if (text.isNotBlank()) {
                    events.add(LiveSessionEvent.ModelText(text))
                }
            }
        }

        if (serverContent.optBoolean("turnComplete", false)) {
            events.add(LiveSessionEvent.TurnComplete)
        }

        return events
    }
}

/**
 * Direct OkHttp WebSocket client for the official Gemini Developer Live API (BidiGenerateContent).
 * - Authenticates via the official x-goog-api-key header (never exposing key in URL query strings).
 * - Streams 16kHz 16-bit mono PCM audio via realtimeInput.audio.
 * - Sends explicit screen snapshots via realtimeInput.video (image/jpeg).
 * - Isolates sessions with monotonic IDs so stale callbacks never corrupt an active connection.
 */
class GeminiLiveSessionManager(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()
) {

    private val sessionIdCounter = AtomicLong(0L)
    @Volatile
    private var activeSessionId: Long = 0L
    @Volatile
    private var webSocket: WebSocket? = null

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _events = MutableSharedFlow<LiveSessionEvent>(extraBufferCapacity = 256)
    val events: SharedFlow<LiveSessionEvent> = _events.asSharedFlow()

    fun connect(
        apiKey: String,
        modelId: String,
        systemInstruction: String
    ) {
        disconnect()
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            _events.tryEmit(LiveSessionEvent.Error("API key is missing."))
            return
        }

        val currentSessionId = sessionIdCounter.incrementAndGet()
        activeSessionId = currentSessionId

        val request = Request.Builder()
            .url(GeminiLiveProtocol.LIVE_WS_ENDPOINT)
            .header(GeminiLiveProtocol.API_KEY_HEADER, trimmedKey)
            .build()

        val setupJson = GeminiLiveProtocol.buildSetupMessage(
            modelId = modelId,
            systemInstruction = systemInstruction
        )

        webSocket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (activeSessionId != currentSessionId) {
                    webSocket.close(1000, "Superseded")
                    return
                }
                webSocket.send(setupJson)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (activeSessionId != currentSessionId) return
                emitParsedEvents(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (activeSessionId != currentSessionId) return
                emitParsedEvents(bytes.utf8())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                if (activeSessionId != currentSessionId) return
                _isConnected.value = false
                webSocket.close(1000, null)
                _events.tryEmit(
                    LiveSessionEvent.Closed(
                        reason = reason.ifBlank { "Session closed ($code)" },
                        normalClosure = code == 1000
                    )
                )
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (activeSessionId != currentSessionId) return
                _isConnected.value = false
                _events.tryEmit(
                    LiveSessionEvent.Closed(
                        reason = reason.ifBlank { "Closed ($code)" },
                        normalClosure = code == 1000
                    )
                )
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (activeSessionId != currentSessionId) return
                _isConnected.value = false
                val code = response?.code
                val msg = GeminiResponseHandler.sanitizeErrorMessage(
                    t.message ?: "Live WebSocket connection failed",
                    code
                )
                _events.tryEmit(LiveSessionEvent.Error(msg))
            }
        })
    }

    fun sendPcmAudioChunk(pcm16kBytes: ByteArray): Boolean {
        val socket = webSocket ?: return false
        if (!_isConnected.value || pcm16kBytes.isEmpty()) return false
        val encoded = Base64.encodeToString(pcm16kBytes, Base64.NO_WRAP)
        return socket.send(GeminiLiveProtocol.buildRealtimeAudioMessage(encoded))
    }

    fun sendScreenSnapshot(jpegBytes: ByteArray): Boolean {
        val socket = webSocket ?: return false
        if (!_isConnected.value || jpegBytes.isEmpty()) return false
        val encoded = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        return socket.send(GeminiLiveProtocol.buildRealtimeVideoFrameMessage(encoded))
    }

    fun sendAudioStreamEnd() {
        val socket = webSocket ?: return
        if (!_isConnected.value) return
        socket.send(GeminiLiveProtocol.buildAudioStreamEndMessage())
    }

    fun disconnect() {
        activeSessionId = sessionIdCounter.incrementAndGet()
        _isConnected.value = false
        val current = webSocket
        webSocket = null
        if (current != null) {
            try {
                current.close(1000, "Client closed")
            } catch (_: Exception) {
                current.cancel()
            }
        }
    }

    private fun emitParsedEvents(raw: String) {
        val parsed = GeminiLiveProtocol.parseServerMessage(raw) { b64 ->
            Base64.decode(b64, Base64.DEFAULT)
        }
        for (event in parsed) {
            if (event is LiveSessionEvent.SetupComplete) {
                _isConnected.value = true
            }
            _events.tryEmit(event)
        }
    }
}
