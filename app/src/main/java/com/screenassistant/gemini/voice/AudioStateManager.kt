package com.screenassistant.gemini.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AssistantVoiceState {
    IDLE,
    CONNECTING,
    LISTENING,
    PROCESSING,
    SPEAKING,
    MUTED,
    RECONNECTING,
    ERROR
}

enum class VoiceEngineMode {
    FIREBASE_AI_LOGIC,
    LIVE_API,
    STANDARD_FALLBACK
}

/**
 * Coordinates Android audio focus, voice state transitions, and normalized audio amplitudes
 * for driving the animated voice orb visualization.
 */
class AudioStateManager(context: Context) {

    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focusRequest: AudioFocusRequest? = null

    private val _voiceState = MutableStateFlow(AssistantVoiceState.IDLE)
    val voiceState: StateFlow<AssistantVoiceState> = _voiceState.asStateFlow()

    private val _engineMode = MutableStateFlow(VoiceEngineMode.FIREBASE_AI_LOGIC)
    val engineMode: StateFlow<VoiceEngineMode> = _engineMode.asStateFlow()

    private val _micAmplitude = MutableStateFlow(0f)
    val micAmplitude: StateFlow<Float> = _micAmplitude.asStateFlow()

    private val _outputAmplitude = MutableStateFlow(0f)
    val outputAmplitude: StateFlow<Float> = _outputAmplitude.asStateFlow()

    private val _isMicMuted = MutableStateFlow(false)
    val isMicMuted: StateFlow<Boolean> = _isMicMuted.asStateFlow()

    private val _isSpeakerMuted = MutableStateFlow(false)
    val isSpeakerMuted: StateFlow<Boolean> = _isSpeakerMuted.asStateFlow()

    fun setVoiceState(state: AssistantVoiceState) {
        _voiceState.value = state
        if (state != AssistantVoiceState.LISTENING) {
            _micAmplitude.value = 0f
        }
        if (state != AssistantVoiceState.SPEAKING) {
            _outputAmplitude.value = 0f
        }
    }

    fun setEngineMode(mode: VoiceEngineMode) {
        _engineMode.value = mode
    }

    fun updateMicAmplitude(level: Float) {
        _micAmplitude.value = level.coerceIn(0f, 1f)
    }

    fun updateOutputAmplitude(level: Float) {
        _outputAmplitude.value = level.coerceIn(0f, 1f)
    }

    fun setMicMuted(muted: Boolean) {
        _isMicMuted.value = muted
        if (muted) {
            _micAmplitude.value = 0f
        }
    }

    fun setSpeakerMuted(muted: Boolean) {
        _isSpeakerMuted.value = muted
        if (muted) {
            _outputAmplitude.value = 0f
        }
    }

    fun requestAssistantAudioFocus(onFocusLost: () -> Unit = {}): Boolean {
        abandonAssistantAudioFocus()
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS ||
                    change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                ) {
                    onFocusLost()
                }
            }
            .build()

        focusRequest = request
        val result = audioManager.requestAudioFocus(request)
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    fun abandonAssistantAudioFocus() {
        focusRequest?.let {
            audioManager.abandonAudioFocusRequest(it)
            focusRequest = null
        }
    }
}
