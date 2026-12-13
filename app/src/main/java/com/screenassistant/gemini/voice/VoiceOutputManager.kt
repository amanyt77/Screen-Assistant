package com.screenassistant.gemini.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.screenassistant.gemini.data.preferences.AssistantLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Dual-mode native audio output:
 * 1) Serialized, strictly-ordered 24kHz 16-bit mono PCM AudioTrack playback queue for Gemini Live API.
 * 2) Native Android TextToSpeech with automatic Hindi/English locale selection for Standard Voice fallback.
 */
class VoiceOutputManager(context: Context) {

    private val appContext = context.applicationContext
    private val playbackScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Serialized queue prevents concurrent AudioTrack.write races and chunk corruption
    private val pcmQueue = Channel<PcmQueueItem>(capacity = 192)
    private var pcmTrack: AudioTrack? = null

    @Volatile
    private var currentVolume: Float = 0.85f
    @Volatile
    private var isMuted: Boolean = false
    @Volatile
    private var playbackGeneration: Long = 0L

    // Fallback Android TextToSpeech
    private var tts: TextToSpeech? = null
    @Volatile
    private var ttsReady = false
    private var ttsPulseJob: Job? = null

    private data class PcmQueueItem(
        val generation: Long,
        val pcmBytes: ByteArray,
        val onAmplitude: (Float) -> Unit
    )

    init {
        initTextToSpeech()
        startPcmConsumerLoop()
    }

    private fun initTextToSpeech() {
        tts = TextToSpeech(appContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
        }
    }

    private fun startPcmConsumerLoop() {
        playbackScope.launch {
            for (item in pcmQueue) {
                if (isMuted || item.generation != playbackGeneration) {
                    continue
                }
                val bytes = item.pcmBytes
                // Ensure 16-bit sample alignment (even byte length)
                val alignedLength = bytes.size and 1.inv()
                if (alignedLength <= 0) continue

                val track = ensurePcmTrack() ?: continue
                if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    runCatching { track.play() }
                }
                item.onAmplitude(computePcmAmplitude(bytes, alignedLength))
                runCatching {
                    var offset = 0
                    while (offset < alignedLength && !isMuted && item.generation == playbackGeneration) {
                        val written = track.write(
                            bytes,
                            offset,
                            alignedLength - offset,
                            AudioTrack.WRITE_BLOCKING
                        )
                        if (written <= 0) break
                        offset += written
                    }
                }
            }
        }
    }

    fun setVolume(volume: Float) {
        currentVolume = volume.coerceIn(0f, 1f)
        if (!isMuted) {
            runCatching { pcmTrack?.setVolume(currentVolume) }
        }
    }

    fun setMuted(muted: Boolean) {
        isMuted = muted
        if (muted) {
            stopAllPlayback()
        } else {
            runCatching { pcmTrack?.setVolume(currentVolume) }
        }
    }

    fun enqueuePcm24kChunk(
        pcmBytes: ByteArray,
        onAmplitude: (Float) -> Unit
    ) {
        if (isMuted || pcmBytes.size < 2) {
            onAmplitude(0f)
            return
        }
        val item = PcmQueueItem(
            generation = playbackGeneration,
            pcmBytes = pcmBytes,
            onAmplitude = onAmplitude
        )
        // Drop oldest only if backpressure overflows 192 chunks (~15+ seconds)
        if (!pcmQueue.trySend(item).isSuccess) {
            pcmQueue.tryReceive()
            pcmQueue.trySend(item)
        }
    }

    fun interruptPcmPlayback() {
        playbackGeneration++
        while (pcmQueue.tryReceive().isSuccess) {
            // Drain all queued frames immediately for zero-lag barge-in
        }
        pcmTrack?.let { track ->
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                    track.flush()
                }
            }
        }
    }

    fun speakText(
        text: String,
        language: AssistantLanguage,
        speechSpeed: Float,
        scope: CoroutineScope,
        onAmplitude: (Float) -> Unit,
        onStart: () -> Unit,
        onComplete: () -> Unit
    ) {
        val cleanText = sanitizeForSpeech(text)
        if (isMuted || cleanText.isBlank() || !ttsReady) {
            onComplete()
            return
        }

        val engine = tts ?: run {
            onComplete()
            return
        }

        val targetLocale = resolveLocaleForText(cleanText, language)
        engine.language = targetLocale
        engine.setSpeechRate(speechSpeed.coerceIn(0.6f, 1.8f))

        val utteranceId = "gemini_${UUID.randomUUID()}"
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {
                onStart()
                startTtsAmplitudeEnvelope(scope, onAmplitude)
            }

            override fun onDone(id: String?) {
                stopTtsAmplitudeEnvelope(onAmplitude)
                onComplete()
            }

            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                stopTtsAmplitudeEnvelope(onAmplitude)
                onComplete()
            }

            override fun onError(id: String?, errorCode: Int) {
                stopTtsAmplitudeEnvelope(onAmplitude)
                onComplete()
            }
        })

        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, currentVolume)
        }
        engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
    }

    fun stopAllPlayback() {
        ttsPulseJob?.cancel()
        ttsPulseJob = null
        runCatching { tts?.stop() }
        interruptPcmPlayback()
    }

    fun release() {
        stopAllPlayback()
        pcmQueue.close()
        playbackScope.cancel()
        runCatching {
            pcmTrack?.stop()
            pcmTrack?.release()
        }
        pcmTrack = null
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
    }

    @Synchronized
    private fun ensurePcmTrack(): AudioTrack? {
        pcmTrack?.let {
            if (it.state == AudioTrack.STATE_INITIALIZED) return it
        }
        val minBuf = AudioTrack.getMinBufferSize(
            LIVE_OUTPUT_SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return null

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(LIVE_OUTPUT_SAMPLE_RATE_HZ)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBuf * 3, 9600))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            return null
        }

        track.setVolume(if (isMuted) 0f else currentVolume)
        pcmTrack = track
        return track
    }

    private fun startTtsAmplitudeEnvelope(
        scope: CoroutineScope,
        onAmplitude: (Float) -> Unit
    ) {
        ttsPulseJob?.cancel()
        ttsPulseJob = scope.launch(Dispatchers.Default) {
            var phase = 0.0
            while (isActive && tts?.isSpeaking == true) {
                val wave = (0.45 + 0.35 * sin(phase) + 0.18 * sin(phase * 2.3)).toFloat()
                onAmplitude(wave.coerceIn(0.15f, 0.95f))
                phase += 0.42
                delay(55)
            }
            onAmplitude(0f)
        }
    }

    private fun stopTtsAmplitudeEnvelope(onAmplitude: (Float) -> Unit) {
        ttsPulseJob?.cancel()
        ttsPulseJob = null
        onAmplitude(0f)
    }

    private fun resolveLocaleForText(text: String, preference: AssistantLanguage): Locale {
        return when (preference) {
            AssistantLanguage.HINDI -> Locale.forLanguageTag("hi-IN")
            AssistantLanguage.ENGLISH -> Locale.US
            AssistantLanguage.AUTO -> {
                val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
                if (hasDevanagari) Locale.forLanguageTag("hi-IN") else Locale.US
            }
        }
    }

    private fun sanitizeForSpeech(text: String): String {
        return text
            .replace(Regex("```[\\s\\S]*?```"), " code block ")
            .replace(Regex("[*_`#>]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun computePcmAmplitude(pcmBytes: ByteArray, alignedLength: Int): Float {
        if (alignedLength < 2) return 0f
        var sumSquares = 0.0
        val sampleCount = alignedLength / 2
        var i = 0
        while (i + 1 < alignedLength) {
            val low = pcmBytes[i].toInt() and 0xFF
            val high = pcmBytes[i + 1].toInt()
            val sample = ((high shl 8) or low).toShort().toDouble()
            sumSquares += sample * sample
            i += 2
        }
        val rms = sqrt(sumSquares / sampleCount)
        return (rms / 8000.0).toFloat().coerceIn(0f, 1f)
    }

    companion object {
        private const val LIVE_OUTPUT_SAMPLE_RATE_HZ = 24000
    }
}
