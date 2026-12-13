package com.screenassistant.gemini.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.screenassistant.gemini.data.preferences.AssistantLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Dual-mode native voice capture:
 * 1) Hardware-echo-cancelled 16kHz PCM AudioRecord streaming for Gemini Live API.
 * 2) Native Android SpeechRecognizer fallback for REST multimodal models.
 * Fully releases microphone resources when muted or stopped.
 */
class VoiceInputManager(private val context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    // PCM streaming state (Gemini Live API)
    private var audioRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var pcmReadJob: Job? = null

    // SpeechRecognizer state (Fallback mode)
    private var speechRecognizer: SpeechRecognizer? = null

    fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun startPcmStreaming(
        scope: CoroutineScope,
        onPcmChunk: (ByteArray) -> Unit,
        onAmplitude: (Float) -> Unit,
        onError: (String) -> Unit
    ): Boolean {
        stopAllCapture()
        if (!hasRecordAudioPermission()) {
            onError("Microphone permission is required.")
            return false
        }

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            onError("Microphone hardware does not support 16kHz PCM capture.")
            return false
        }

        val bufferSize = maxOf(minBuf * 2, CHUNK_BYTES * 2)
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )
        } catch (se: SecurityException) {
            onError("Microphone permission denied.")
            return false
        } catch (e: Exception) {
            onError("Unable to initialize microphone: ${e.message}")
            return false
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            onError("Microphone failed to initialize.")
            return false
        }

        // Attach hardware echo cancellation & noise suppression to prevent self-hearing
        val sessionId = recorder.audioSessionId
        if (AcousticEchoCanceler.isAvailable()) {
            runCatching {
                echoCanceler = AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
            }
        }
        if (NoiseSuppressor.isAvailable()) {
            runCatching {
                noiseSuppressor = NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            }
        }

        audioRecord = recorder
        try {
            recorder.startRecording()
        } catch (e: Exception) {
            stopPcmStreaming()
            onError("Failed to start audio recording: ${e.message}")
            return false
        }

        pcmReadJob = scope.launch(Dispatchers.IO) {
            val buffer = ByteArray(CHUNK_BYTES)
            while (isActive && audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                val bytesRead = try {
                    recorder.read(buffer, 0, buffer.size)
                } catch (_: Exception) {
                    break
                }
                if (bytesRead > 0) {
                    val chunk = buffer.copyOf(bytesRead)
                    onAmplitude(computePcmAmplitude(chunk))
                    onPcmChunk(chunk)
                }
            }
            onAmplitude(0f)
        }
        return true
    }

    fun startSpeechRecognition(
        language: AssistantLanguage,
        onPartialResult: (String) -> Unit,
        onFinalResult: (String) -> Unit,
        onAmplitude: (Float) -> Unit,
        onError: (Int, String) -> Unit
    ) {
        stopPcmStreaming()
        if (!hasRecordAudioPermission()) {
            onError(-1, "Microphone permission is required.")
            return
        }

        mainHandler.post {
            stopSpeechRecognitionInternal()
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                onError(-2, "On-device speech recognition service is unavailable on this device.")
                return@post
            }

            val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
            speechRecognizer = recognizer

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}

                override fun onRmsChanged(rmsdB: Float) {
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    onAmplitude(normalized)
                }

                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    onAmplitude(0f)
                }

                override fun onError(error: Int) {
                    onAmplitude(0f)
                    val message = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "No speech detected"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening timed out"
                        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition network error"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer busy"
                        else -> "Speech recognition error ($error)"
                    }
                    onError(error, message)
                }

                override fun onResults(results: Bundle?) {
                    onAmplitude(0f)
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    if (best.isNotEmpty()) {
                        onFinalResult(best)
                    } else {
                        onError(SpeechRecognizer.ERROR_NO_MATCH, "No speech detected")
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotEmpty()) {
                        onPartialResult(partial)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.bcp47)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.bcp47)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
            }

            try {
                recognizer.startListening(intent)
            } catch (e: Exception) {
                onError(-3, "Could not start speech listener: ${e.message}")
            }
        }
    }

    fun stopAllCapture() {
        stopPcmStreaming()
        mainHandler.post { stopSpeechRecognitionInternal() }
    }

    fun stopPcmStreaming() {
        pcmReadJob?.cancel()
        pcmReadJob = null
        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        audioRecord?.let { rec ->
            runCatching {
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
            }
            runCatching { rec.release() }
        }
        audioRecord = null
    }

    private fun stopSpeechRecognitionInternal() {
        speechRecognizer?.let { rec ->
            runCatching { rec.stopListening() }
            runCatching { rec.cancel() }
            runCatching { rec.destroy() }
        }
        speechRecognizer = null
    }

    private fun computePcmAmplitude(pcmBytes: ByteArray): Float {
        if (pcmBytes.size < 2) return 0f
        var sumSquares = 0.0
        val sampleCount = pcmBytes.size / 2
        var i = 0
        while (i + 1 < pcmBytes.size) {
            val low = pcmBytes[i].toInt() and 0xFF
            val high = pcmBytes[i + 1].toInt()
            val sample = ((high shl 8) or low).toShort().toDouble()
            sumSquares += sample * sample
            i += 2
        }
        val rms = sqrt(sumSquares / sampleCount)
        // Map typical voice RMS (0..9000) into smooth 0f..1f range
        return (rms / 7500.0).toFloat().coerceIn(0f, 1f)
    }

    companion object {
        private const val SAMPLE_RATE_HZ = 16000
        private const val CHUNK_BYTES = 3200 // 100ms of 16kHz 16-bit mono PCM
    }
}
