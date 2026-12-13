package com.screenassistant.gemini.service

import android.speech.SpeechRecognizer
import com.screenassistant.gemini.ai.ConversationTurn
import com.screenassistant.gemini.ai.GeminiRepository
import com.screenassistant.gemini.ai.GeminiResult
import com.screenassistant.gemini.ai.LiveSessionEvent
import com.screenassistant.gemini.capture.ScreenCaptureManager
import com.screenassistant.gemini.capture.ScreenCaptureOutcome
import com.screenassistant.gemini.data.preferences.AssistantPreferences
import com.screenassistant.gemini.data.repository.ConversationRepository
import com.screenassistant.gemini.overlay.FloatingPanelUiState
import com.screenassistant.gemini.overlay.PanelMessageItem
import com.screenassistant.gemini.security.ApiKeyManager
import com.screenassistant.gemini.voice.AssistantVoiceState
import com.screenassistant.gemini.voice.AudioStateManager
import com.screenassistant.gemini.voice.VoiceEngineMode
import com.screenassistant.gemini.voice.VoiceInputManager
import com.screenassistant.gemini.voice.VoiceOutputManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Central state machine for the floating voice assistant session.
 * Drives continuous Gemini Live API voice conversation with serialized 24kHz audio playback,
 * bounded auto-reconnect, and transparent fallback to SpeechRecognizer + GenerateContent + TTS.
 */
class AssistantSessionController(
    private val apiKeyManager: ApiKeyManager,
    private val preferences: AssistantPreferences,
    private val geminiRepository: GeminiRepository,
    private val conversationRepository: ConversationRepository,
    private val screenCaptureManager: ScreenCaptureManager,
    private val audioStateManager: AudioStateManager,
    private val voiceInputManager: VoiceInputManager,
    private val voiceOutputManager: VoiceOutputManager
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

    private val _isPanelOpen = MutableStateFlow(false)
    val isPanelOpen: StateFlow<Boolean> = _isPanelOpen.asStateFlow()

    private val _panelState = MutableStateFlow(FloatingPanelUiState())
    val panelState: StateFlow<FloatingPanelUiState> = _panelState.asStateFlow()

    private var activeConversationId: Long? = null
    private var liveEventsJob: Job? = null
    private var activeRestRequestJob: Job? = null
    private var fallbackRetryJob: Job? = null
    private var liveConnectTimeoutJob: Job? = null
    private var liveReconnectJob: Job? = null
    private var liveConnectedOnce = false
    private var liveReconnectAttempts = 0

    private val pendingLiveInputTranscript = StringBuilder()
    private val pendingLiveOutputTranscript = StringBuilder()

    init {
        scope.launch {
            combine(
                audioStateManager.voiceState,
                audioStateManager.engineMode,
                audioStateManager.micAmplitude,
                audioStateManager.outputAmplitude,
                audioStateManager.isMicMuted
            ) { voiceState, engineMode, micAmp, outAmp, micMuted ->
                StateSnapshot(voiceState, engineMode, micAmp, outAmp, micMuted)
            }.collect { snap ->
                _panelState.update { current ->
                    current.copy(
                        voiceState = snap.voiceState,
                        engineMode = snap.engineMode,
                        micAmplitude = snap.micAmp,
                        outputAmplitude = snap.outAmp,
                        isMicMuted = snap.micMuted
                    )
                }
            }
        }

        scope.launch {
            audioStateManager.isSpeakerMuted.collect { speakerMuted ->
                _panelState.update { it.copy(isSpeakerMuted = speakerMuted) }
            }
        }

        scope.launch {
            combine(
                screenCaptureManager.lastCaptureTimestamp,
                screenCaptureManager.lastCaptureDimensions,
                screenCaptureManager.captureNotice
            ) { ts, dims, notice ->
                Triple(ts, dims, notice)
            }.collect { (ts, dims, notice) ->
                val hasScreen = ts != null && screenCaptureManager.getLatestScreenJpeg() != null
                val label = when {
                    ts != null && screenCaptureManager.getLatestScreenJpeg() != null -> {
                        val timeText = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(ts))
                        "Screen snapshot • ${dims.orEmpty()} at $timeText"
                    }
                    !notice.isNullOrBlank() -> notice
                    else -> "Voice only • Tap Refresh to capture screen"
                }
                _panelState.update {
                    it.copy(
                        hasScreenContext = hasScreen,
                        screenContextLabel = label
                    )
                }
            }
        }
    }

    fun setServiceRunning(running: Boolean) {
        _isServiceRunning.value = running
        if (!running) {
            closeSessionAndPanel()
            screenCaptureManager.releaseAll()
        }
    }

    fun openSessionAndStartVoice() {
        if (_isPanelOpen.value) return
        _isPanelOpen.value = true
        activeConversationId = null
        liveReconnectAttempts = 0
        pendingLiveInputTranscript.clear()
        pendingLiveOutputTranscript.clear()
        _panelState.update {
            it.copy(
                messages = emptyList(),
                livePartialUserTranscript = "",
                livePartialAssistantTranscript = "",
                statusNotice = null
            )
        }

        scope.launch {
            val settings = preferences.settingsFlow.first()
            audioStateManager.setMicMuted(settings.defaultMicMuted)
            audioStateManager.setSpeakerMuted(settings.defaultSpeakerMuted || !settings.voiceResponseEnabled)
            voiceOutputManager.setVolume(settings.voiceOutputVolume)
            voiceOutputManager.setMuted(settings.defaultSpeakerMuted || !settings.voiceResponseEnabled)
            audioStateManager.requestAssistantAudioFocus(
                onFocusLost = {
                    voiceOutputManager.stopAllPlayback()
                    audioStateManager.updateOutputAmplitude(0f)
                }
            )

            if (!voiceInputManager.hasRecordAudioPermission()) {
                audioStateManager.setVoiceState(AssistantVoiceState.ERROR)
                _panelState.update {
                    it.copy(statusNotice = "Microphone permission is required for voice conversations.")
                }
                return@launch
            }

            val hasPersonalKey = !apiKeyManager.getApiKey().isNullOrBlank()
            if (settings.preferLiveApi && hasPersonalKey) {
                startLiveVoiceSession()
            } else {
                startFirebaseAiVoiceLoop(
                    notice = null,
                    engineMode = VoiceEngineMode.FIREBASE_AI_LOGIC
                )
            }
        }
    }

    fun onScreenCaptured(outcome: ScreenCaptureOutcome) {
        when (outcome) {
            is ScreenCaptureOutcome.Success -> {
                _panelState.update { it.copy(statusNotice = null) }
                if (audioStateManager.engineMode.value == VoiceEngineMode.LIVE_API &&
                    geminiRepository.liveSessionManager.isConnected.value
                ) {
                    geminiRepository.liveSessionManager.sendScreenSnapshot(outcome.jpegBytes)
                }
            }
            is ScreenCaptureOutcome.SecureOrBlankScreen -> {
                _panelState.update { it.copy(statusNotice = outcome.reason) }
            }
            is ScreenCaptureOutcome.PermissionRequired -> {
                _panelState.update { it.copy(statusNotice = outcome.reason) }
            }
            is ScreenCaptureOutcome.Error -> {
                _panelState.update { it.copy(statusNotice = outcome.message) }
            }
        }
    }

    fun toggleMicMute() {
        val nextMuted = !audioStateManager.isMicMuted.value
        audioStateManager.setMicMuted(nextMuted)
        if (nextMuted) {
            voiceInputManager.stopAllCapture()
            fallbackRetryJob?.cancel()
            if (audioStateManager.engineMode.value == VoiceEngineMode.LIVE_API) {
                geminiRepository.liveSessionManager.sendAudioStreamEnd()
            }
            audioStateManager.setVoiceState(AssistantVoiceState.MUTED)
        } else {
            if (audioStateManager.engineMode.value == VoiceEngineMode.LIVE_API &&
                geminiRepository.liveSessionManager.isConnected.value
            ) {
                startLiveMicCapture()
            } else if (audioStateManager.engineMode.value == VoiceEngineMode.LIVE_API) {
                liveReconnectAttempts = 0
                startLiveVoiceSession()
            } else {
                resumeFallbackListening()
            }
        }
    }

    fun toggleSpeakerMute() {
        val nextMuted = !audioStateManager.isSpeakerMuted.value
        audioStateManager.setSpeakerMuted(nextMuted)
        voiceOutputManager.setMuted(nextMuted)
        if (nextMuted && audioStateManager.voiceState.value == AssistantVoiceState.SPEAKING) {
            if (!audioStateManager.isMicMuted.value) {
                if (audioStateManager.engineMode.value != VoiceEngineMode.LIVE_API) {
                    resumeFallbackListening()
                } else {
                    audioStateManager.setVoiceState(AssistantVoiceState.LISTENING)
                }
            } else {
                audioStateManager.setVoiceState(AssistantVoiceState.MUTED)
            }
        }
    }

    fun closeSessionAndPanel() {
        liveConnectTimeoutJob?.cancel()
        liveConnectTimeoutJob = null
        liveReconnectJob?.cancel()
        liveReconnectJob = null
        fallbackRetryJob?.cancel()
        fallbackRetryJob = null
        activeRestRequestJob?.cancel()
        activeRestRequestJob = null
        liveEventsJob?.cancel()
        liveEventsJob = null

        voiceInputManager.stopAllCapture()
        voiceOutputManager.stopAllPlayback()
        geminiRepository.stopLiveSession()
        audioStateManager.abandonAssistantAudioFocus()
        audioStateManager.setVoiceState(AssistantVoiceState.IDLE)

        val leftoverUser = pendingLiveInputTranscript.toString().trim()
        val leftoverAssistant = pendingLiveOutputTranscript.toString().trim()
        pendingLiveInputTranscript.clear()
        pendingLiveOutputTranscript.clear()
        if (leftoverUser.isNotEmpty() || leftoverAssistant.isNotEmpty()) {
            scope.launch(Dispatchers.IO) {
                if (leftoverUser.isNotEmpty()) persistMessage("user", leftoverUser, hasScreen = false)
                if (leftoverAssistant.isNotEmpty()) persistMessage("assistant", leftoverAssistant, hasScreen = false)
            }
        }

        _isPanelOpen.value = false
    }

    private fun startLiveVoiceSession(isReconnect: Boolean = false) {
        liveReconnectJob?.cancel()
        audioStateManager.setEngineMode(VoiceEngineMode.LIVE_API)
        audioStateManager.setVoiceState(
            if (isReconnect) AssistantVoiceState.RECONNECTING else AssistantVoiceState.CONNECTING
        )
        if (!isReconnect) {
            liveConnectedOnce = false
        }

        liveEventsJob?.cancel()
        liveEventsJob = scope.launch {
            geminiRepository.liveSessionManager.events.collect { event ->
                handleLiveEvent(event)
            }
        }

        scope.launch {
            val hasScreen = screenCaptureManager.getLatestScreenJpeg() != null
            val initiated = geminiRepository.startLiveSession(hasScreenContext = hasScreen)
            if (!initiated) {
                startStandardFallbackVoiceLoop("Live API unavailable. Switched to Standard Voice Mode.")
                return@launch
            }

            liveConnectTimeoutJob?.cancel()
            liveConnectTimeoutJob = launch {
                delay(8500L)
                if (!geminiRepository.liveSessionManager.isConnected.value && _isPanelOpen.value) {
                    geminiRepository.stopLiveSession()
                    startStandardFallbackVoiceLoop(
                        "Live API connection timed out — using Standard Voice Mode (Speech + Gemini + TTS)."
                    )
                }
            }
        }
    }

    private fun handleLiveEvent(event: LiveSessionEvent) {
        if (!_isPanelOpen.value) return
        when (event) {
            is LiveSessionEvent.SetupComplete -> {
                liveConnectedOnce = true
                liveReconnectAttempts = 0
                liveConnectTimeoutJob?.cancel()
                _panelState.update { it.copy(statusNotice = null) }

                screenCaptureManager.getLatestScreenJpeg()?.let { jpeg ->
                    geminiRepository.liveSessionManager.sendScreenSnapshot(jpeg)
                }

                if (audioStateManager.isMicMuted.value) {
                    audioStateManager.setVoiceState(AssistantVoiceState.MUTED)
                } else {
                    startLiveMicCapture()
                }
            }

            is LiveSessionEvent.InputTranscript -> {
                pendingLiveInputTranscript.append(event.text)
                _panelState.update {
                    it.copy(livePartialUserTranscript = pendingLiveInputTranscript.toString().trim())
                }
            }

            is LiveSessionEvent.OutputTranscript -> {
                flushPendingUserTranscriptIfAny()
                pendingLiveOutputTranscript.append(event.text)
                _panelState.update {
                    it.copy(livePartialAssistantTranscript = pendingLiveOutputTranscript.toString().trim())
                }
            }

            is LiveSessionEvent.ModelText -> {
                flushPendingUserTranscriptIfAny()
                pendingLiveOutputTranscript.append(event.text)
                _panelState.update {
                    it.copy(livePartialAssistantTranscript = pendingLiveOutputTranscript.toString().trim())
                }
            }

            is LiveSessionEvent.AudioOutputChunk -> {
                flushPendingUserTranscriptIfAny()
                if (!audioStateManager.isSpeakerMuted.value) {
                    audioStateManager.setVoiceState(AssistantVoiceState.SPEAKING)
                    voiceOutputManager.enqueuePcm24kChunk(event.pcm24kBytes) { amp ->
                        audioStateManager.updateOutputAmplitude(amp)
                    }
                }
            }

            is LiveSessionEvent.Interrupted -> {
                voiceOutputManager.interruptPcmPlayback()
                flushPendingAssistantTranscriptIfAny()
                if (!audioStateManager.isMicMuted.value) {
                    audioStateManager.setVoiceState(AssistantVoiceState.LISTENING)
                }
            }

            is LiveSessionEvent.TurnComplete -> {
                flushPendingUserTranscriptIfAny()
                flushPendingAssistantTranscriptIfAny()
                audioStateManager.updateOutputAmplitude(0f)
                if (!audioStateManager.isMicMuted.value) {
                    audioStateManager.setVoiceState(AssistantVoiceState.LISTENING)
                } else {
                    audioStateManager.setVoiceState(AssistantVoiceState.MUTED)
                }
            }

            is LiveSessionEvent.Error -> {
                liveConnectTimeoutJob?.cancel()
                voiceInputManager.stopPcmStreaming()
                if (!liveConnectedOnce) {
                    geminiRepository.stopLiveSession()
                    startStandardFallbackVoiceLoop(
                        "Live API unavailable (${event.message}). Switched to Standard Voice Mode."
                    )
                } else {
                    scheduleLiveReconnectOrFallback(event.message)
                }
            }

            is LiveSessionEvent.Closed -> {
                if (!_isPanelOpen.value) return
                voiceInputManager.stopPcmStreaming()
                if (event.normalClosure) return
                if (!liveConnectedOnce) {
                    startStandardFallbackVoiceLoop(
                        "Live session closed (${event.reason}) — switched to Standard Voice Mode."
                    )
                } else {
                    scheduleLiveReconnectOrFallback(event.reason)
                }
            }
        }
    }

    private fun scheduleLiveReconnectOrFallback(reason: String) {
        if (liveReconnectAttempts < MAX_LIVE_RECONNECT_ATTEMPTS) {
            liveReconnectAttempts++
            val backoffMs = liveReconnectAttempts * 1500L
            audioStateManager.setVoiceState(AssistantVoiceState.RECONNECTING)
            _panelState.update {
                it.copy(statusNotice = "Live connection interrupted. Reconnecting ($liveReconnectAttempts/$MAX_LIVE_RECONNECT_ATTEMPTS)…")
            }
            liveReconnectJob?.cancel()
            liveReconnectJob = scope.launch {
                delay(backoffMs)
                if (_isPanelOpen.value) {
                    startLiveVoiceSession(isReconnect = true)
                }
            }
        } else {
            geminiRepository.stopLiveSession()
            startStandardFallbackVoiceLoop(
                "Live session lost ($reason). Switched to Standard Voice Mode."
            )
        }
    }

    private fun startLiveMicCapture() {
        audioStateManager.setVoiceState(AssistantVoiceState.LISTENING)
        val started = voiceInputManager.startPcmStreaming(
            scope = scope,
            onPcmChunk = { pcm ->
                if (!audioStateManager.isMicMuted.value) {
                    geminiRepository.liveSessionManager.sendPcmAudioChunk(pcm)
                }
            },
            onAmplitude = { amp ->
                audioStateManager.updateMicAmplitude(amp)
            },
            onError = { errMsg ->
                audioStateManager.setVoiceState(AssistantVoiceState.ERROR)
                _panelState.update { it.copy(statusNotice = errMsg) }
            }
        )
        if (!started) {
            audioStateManager.setVoiceState(AssistantVoiceState.ERROR)
        }
    }

    private fun startStandardFallbackVoiceLoop(notice: String?) {
        startFirebaseAiVoiceLoop(
            notice = notice,
            engineMode = VoiceEngineMode.STANDARD_FALLBACK
        )
    }

    private fun startFirebaseAiVoiceLoop(
        notice: String?,
        engineMode: VoiceEngineMode = VoiceEngineMode.FIREBASE_AI_LOGIC
    ) {
        liveEventsJob?.cancel()
        liveReconnectJob?.cancel()
        liveConnectTimeoutJob?.cancel()
        voiceInputManager.stopPcmStreaming()
        audioStateManager.setEngineMode(engineMode)
        _panelState.update { it.copy(statusNotice = notice) }

        if (audioStateManager.isMicMuted.value) {
            audioStateManager.setVoiceState(AssistantVoiceState.MUTED)
        } else {
            resumeFallbackListening()
        }
    }

    private fun resumeFallbackListening() {
        if (!_isPanelOpen.value || audioStateManager.isMicMuted.value) {
            audioStateManager.setVoiceState(AssistantVoiceState.MUTED)
            return
        }
        voiceOutputManager.stopAllPlayback()
        audioStateManager.setVoiceState(AssistantVoiceState.LISTENING)

        scope.launch {
            val settings = preferences.settingsFlow.first()
            voiceInputManager.startSpeechRecognition(
                language = settings.language,
                onPartialResult = { partial ->
                    _panelState.update { it.copy(livePartialUserTranscript = partial) }
                },
                onFinalResult = { recognizedText ->
                    _panelState.update { it.copy(livePartialUserTranscript = "") }
                    submitFallbackQuestion(recognizedText)
                },
                onAmplitude = { amp ->
                    audioStateManager.updateMicAmplitude(amp)
                },
                onError = { errorCode, errorMessage ->
                    _panelState.update { it.copy(livePartialUserTranscript = "") }
                    if (!_isPanelOpen.value || audioStateManager.isMicMuted.value) return@startSpeechRecognition
                    when (errorCode) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                            scheduleFallbackRelisten(700L)
                        }
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                            scheduleFallbackRelisten(1200L)
                        }
                        else -> {
                            audioStateManager.setVoiceState(AssistantVoiceState.ERROR)
                            _panelState.update { it.copy(statusNotice = errorMessage) }
                        }
                    }
                }
            )
        }
    }

    private fun submitFallbackQuestion(userText: String) {
        if (userText.isBlank() || !_isPanelOpen.value) {
            scheduleFallbackRelisten(400L)
            return
        }

        voiceInputManager.stopAllCapture()
        audioStateManager.setVoiceState(AssistantVoiceState.PROCESSING)

        val screenBytes = screenCaptureManager.getLatestScreenJpeg()
        val hasScreen = screenBytes != null
        appendPanelMessage(role = "user", text = userText, hasScreen = hasScreen)

        activeRestRequestJob?.cancel()
        activeRestRequestJob = scope.launch {
            persistMessage(role = "user", content = userText, hasScreen = hasScreen)

            val historyTurns = _panelState.value.messages
                .dropLast(1)
                .map { ConversationTurn(role = it.role, text = it.text) }

            when (
                val result = geminiRepository.askWithScreenContextStream(
                    userPrompt = userText,
                    history = historyTurns,
                    screenJpegBytes = screenBytes,
                    onPartialText = { partial ->
                        if (_isPanelOpen.value) {
                            _panelState.update { it.copy(livePartialAssistantTranscript = partial) }
                        }
                    }
                )
            ) {
                is GeminiResult.Success -> {
                    val reply = result.data.text
                    _panelState.update { it.copy(livePartialAssistantTranscript = "", statusNotice = null) }
                    appendPanelMessage(role = "assistant", text = reply, hasScreen = false)
                    persistMessage(role = "assistant", content = reply, hasScreen = false)

                    val settings = preferences.settingsFlow.first()
                    val shouldSpeak = settings.voiceResponseEnabled && !audioStateManager.isSpeakerMuted.value
                    if (shouldSpeak && _isPanelOpen.value) {
                        voiceOutputManager.speakText(
                            text = reply,
                            language = settings.language,
                            speechSpeed = settings.speechSpeed,
                            scope = scope,
                            onAmplitude = { amp -> audioStateManager.updateOutputAmplitude(amp) },
                            onStart = {
                                audioStateManager.setVoiceState(AssistantVoiceState.SPEAKING)
                            },
                            onComplete = {
                                if (_isPanelOpen.value && !audioStateManager.isMicMuted.value) {
                                    scheduleFallbackRelisten(350L)
                                } else if (_isPanelOpen.value) {
                                    audioStateManager.setVoiceState(AssistantVoiceState.MUTED)
                                }
                            }
                        )
                    } else if (_isPanelOpen.value) {
                        if (!audioStateManager.isMicMuted.value) {
                            scheduleFallbackRelisten(400L)
                        } else {
                            audioStateManager.setVoiceState(AssistantVoiceState.MUTED)
                        }
                    }
                }

                is GeminiResult.Error -> {
                    _panelState.update {
                        it.copy(
                            livePartialAssistantTranscript = "",
                            statusNotice = result.message
                        )
                    }
                    audioStateManager.setVoiceState(AssistantVoiceState.ERROR)
                    if (!audioStateManager.isMicMuted.value) {
                        scheduleFallbackRelisten(2600L)
                    }
                }
            }
        }
    }

    private fun scheduleFallbackRelisten(delayMs: Long) {
        fallbackRetryJob?.cancel()
        fallbackRetryJob = scope.launch {
            delay(delayMs)
            if (_isPanelOpen.value &&
                !audioStateManager.isMicMuted.value &&
                audioStateManager.engineMode.value != VoiceEngineMode.LIVE_API
            ) {
                resumeFallbackListening()
            }
        }
    }

    private fun flushPendingUserTranscriptIfAny() {
        val text = pendingLiveInputTranscript.toString().trim()
        if (text.isNotEmpty()) {
            pendingLiveInputTranscript.clear()
            val hasScreen = screenCaptureManager.getLatestScreenJpeg() != null
            appendPanelMessage(role = "user", text = text, hasScreen = hasScreen)
            _panelState.update { it.copy(livePartialUserTranscript = "") }
            scope.launch(Dispatchers.IO) {
                persistMessage(role = "user", content = text, hasScreen = hasScreen)
            }
        }
    }

    private fun flushPendingAssistantTranscriptIfAny() {
        val text = pendingLiveOutputTranscript.toString().trim()
        if (text.isNotEmpty()) {
            pendingLiveOutputTranscript.clear()
            appendPanelMessage(role = "assistant", text = text, hasScreen = false)
            _panelState.update { it.copy(livePartialAssistantTranscript = "") }
            scope.launch(Dispatchers.IO) {
                persistMessage(role = "assistant", content = text, hasScreen = false)
            }
        }
    }

    private fun appendPanelMessage(role: String, text: String, hasScreen: Boolean) {
        _panelState.update { current ->
            current.copy(
                messages = current.messages + PanelMessageItem(
                    id = UUID.randomUUID().toString(),
                    role = role,
                    text = text,
                    hasScreenContext = hasScreen
                )
            )
        }
    }

    private suspend fun persistMessage(role: String, content: String, hasScreen: Boolean) {
        val settings = preferences.settingsFlow.first()
        val convId = activeConversationId ?: conversationRepository.createConversation(
            title = if (role == "user") content.take(56) else "Voice Session",
            language = settings.language.code,
            modelUsed = if (audioStateManager.engineMode.value == VoiceEngineMode.LIVE_API) {
                settings.selectedLiveModelId
            } else {
                settings.selectedModelId
            }
        ).also { activeConversationId = it }

        conversationRepository.appendMessage(
            conversationId = convId,
            role = role,
            content = content,
            inputType = "voice",
            language = settings.language.code,
            hasScreenContext = hasScreen
        )
    }

    private data class StateSnapshot(
        val voiceState: AssistantVoiceState,
        val engineMode: VoiceEngineMode,
        val micAmp: Float,
        val outAmp: Float,
        val micMuted: Boolean
    )

    companion object {
        private const val MAX_LIVE_RECONNECT_ATTEMPTS = 2
    }
}
