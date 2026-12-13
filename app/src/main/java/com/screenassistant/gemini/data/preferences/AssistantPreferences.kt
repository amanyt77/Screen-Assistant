package com.screenassistant.gemini.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.assistantDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "gemini_assistant_preferences"
)

enum class AssistantLanguage(
    val code: String,
    val displayName: String,
    val bcp47: String
) {
    AUTO("auto", "Auto Detect (Hindi / English)", "en-IN"),
    ENGLISH("en", "English", "en-US"),
    HINDI("hi", "Hindi (हिन्दी)", "hi-IN");

    companion object {
        fun fromCode(code: String?): AssistantLanguage =
            entries.firstOrNull { it.code == code } ?: AUTO
    }
}

enum class ApiConnectionState {
    NOT_CONFIGURED,
    KEY_SAVED,
    TESTING,
    CONNECTED,
    ERROR;

    companion object {
        fun fromName(name: String?): ApiConnectionState =
            entries.firstOrNull { it.name == name } ?: NOT_CONFIGURED
    }
}

data class AssistantSettings(
    val selectedModelId: String = DEFAULT_REST_MODEL,
    val selectedLiveModelId: String = DEFAULT_LIVE_MODEL,
    val preferLiveApi: Boolean = false,
    val language: AssistantLanguage = AssistantLanguage.AUTO,
    val voiceResponseEnabled: Boolean = true,
    val voiceOutputVolume: Float = 0.85f,
    val speechSpeed: Float = 1.0f,
    val defaultMicMuted: Boolean = false,
    val defaultSpeakerMuted: Boolean = false,
    val autoCaptureOnPanelOpen: Boolean = true,
    val saveScreenshotsLocally: Boolean = false,
    val apiConnectionState: ApiConnectionState = ApiConnectionState.CONNECTED,
    val apiConnectionMessage: String = DEFAULT_CONNECTION_MESSAGE
) {
    companion object {
        const val DEFAULT_REST_MODEL = "gemini-4-hydrogen"
        const val DEFAULT_LIVE_MODEL = "gemini-3.8-live"
        const val DEFAULT_CONNECTION_MESSAGE =
            "Firebase AI Logic ready • gemini-4-hydrogen (auto failover: gemini-3.5-flash-lite)"

        private val RETIRED_REST_MODELS = setOf(
            "gemini-2.5-flash",
            "gemini-2.5-pro",
            "gemini-2.5-flash-lite",
            "gemini-2.0-flash",
            "gemini-1.5-flash",
            "gemini-1.5-pro"
        )

        private val RETIRED_LIVE_MODELS = setOf(
            "gemini-2.5-flash-native-audio-preview-12-2025",
            "gemini-2.5-flash-native-audio-preview-09-2025",
            "gemini-live-2.5-flash-preview",
            "gemini-2.0-flash-exp"
        )

        fun migrateRestModelId(stored: String?): String {
            if (stored.isNullOrBlank() || stored in RETIRED_REST_MODELS) {
                return DEFAULT_REST_MODEL
            }
            return stored
        }

        fun migrateLiveModelId(stored: String?): String {
            if (stored.isNullOrBlank() || stored in RETIRED_LIVE_MODELS) {
                return DEFAULT_LIVE_MODEL
            }
            return stored
        }
    }
}

class AssistantPreferences(private val context: Context) {

    private object Keys {
        val SELECTED_MODEL = stringPreferencesKey("selected_model_id")
        val SELECTED_LIVE_MODEL = stringPreferencesKey("selected_live_model_id")
        val PREFER_LIVE_API = booleanPreferencesKey("prefer_live_api")
        val LANGUAGE = stringPreferencesKey("assistant_language")
        val VOICE_RESPONSE_ENABLED = booleanPreferencesKey("voice_response_enabled")
        val VOICE_OUTPUT_VOLUME = floatPreferencesKey("voice_output_volume")
        val SPEECH_SPEED = floatPreferencesKey("speech_speed")
        val DEFAULT_MIC_MUTED = booleanPreferencesKey("default_mic_muted")
        val DEFAULT_SPEAKER_MUTED = booleanPreferencesKey("default_speaker_muted")
        val AUTO_CAPTURE_ON_OPEN = booleanPreferencesKey("auto_capture_on_open")
        val SAVE_SCREENSHOTS = booleanPreferencesKey("save_screenshots_locally")
        val API_CONNECTION_STATE = stringPreferencesKey("api_connection_state")
        val API_CONNECTION_MESSAGE = stringPreferencesKey("api_connection_message")
    }

    val settingsFlow: Flow<AssistantSettings> = context.assistantDataStore.data.map { prefs ->
        val rawState = prefs[Keys.API_CONNECTION_STATE]
        AssistantSettings(
            selectedModelId = AssistantSettings.migrateRestModelId(prefs[Keys.SELECTED_MODEL]),
            selectedLiveModelId = AssistantSettings.migrateLiveModelId(prefs[Keys.SELECTED_LIVE_MODEL]),
            preferLiveApi = prefs[Keys.PREFER_LIVE_API] ?: false,
            language = AssistantLanguage.fromCode(prefs[Keys.LANGUAGE]),
            voiceResponseEnabled = prefs[Keys.VOICE_RESPONSE_ENABLED] ?: true,
            voiceOutputVolume = (prefs[Keys.VOICE_OUTPUT_VOLUME] ?: 0.85f).coerceIn(0f, 1f),
            speechSpeed = (prefs[Keys.SPEECH_SPEED] ?: 1.0f).coerceIn(0.6f, 1.8f),
            defaultMicMuted = prefs[Keys.DEFAULT_MIC_MUTED] ?: false,
            defaultSpeakerMuted = prefs[Keys.DEFAULT_SPEAKER_MUTED] ?: false,
            autoCaptureOnPanelOpen = prefs[Keys.AUTO_CAPTURE_ON_OPEN] ?: true,
            saveScreenshotsLocally = prefs[Keys.SAVE_SCREENSHOTS] ?: false,
            apiConnectionState = if (rawState == null) {
                ApiConnectionState.CONNECTED
            } else {
                ApiConnectionState.fromName(rawState)
            },
            apiConnectionMessage = prefs[Keys.API_CONNECTION_MESSAGE]
                ?: AssistantSettings.DEFAULT_CONNECTION_MESSAGE
        )
    }

    suspend fun setSelectedModel(modelId: String) {
        context.assistantDataStore.edit { it[Keys.SELECTED_MODEL] = modelId }
    }

    suspend fun setSelectedLiveModel(modelId: String) {
        context.assistantDataStore.edit { it[Keys.SELECTED_LIVE_MODEL] = modelId }
    }

    suspend fun setPreferLiveApi(enabled: Boolean) {
        context.assistantDataStore.edit { it[Keys.PREFER_LIVE_API] = enabled }
    }

    suspend fun setLanguage(language: AssistantLanguage) {
        context.assistantDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setVoiceResponseEnabled(enabled: Boolean) {
        context.assistantDataStore.edit { it[Keys.VOICE_RESPONSE_ENABLED] = enabled }
    }

    suspend fun setVoiceOutputVolume(volume: Float) {
        context.assistantDataStore.edit { it[Keys.VOICE_OUTPUT_VOLUME] = volume.coerceIn(0f, 1f) }
    }

    suspend fun setSpeechSpeed(speed: Float) {
        context.assistantDataStore.edit { it[Keys.SPEECH_SPEED] = speed.coerceIn(0.6f, 1.8f) }
    }

    suspend fun setDefaultMicMuted(muted: Boolean) {
        context.assistantDataStore.edit { it[Keys.DEFAULT_MIC_MUTED] = muted }
    }

    suspend fun setDefaultSpeakerMuted(muted: Boolean) {
        context.assistantDataStore.edit { it[Keys.DEFAULT_SPEAKER_MUTED] = muted }
    }

    suspend fun setAutoCaptureOnPanelOpen(enabled: Boolean) {
        context.assistantDataStore.edit { it[Keys.AUTO_CAPTURE_ON_OPEN] = enabled }
    }

    suspend fun setSaveScreenshotsLocally(enabled: Boolean) {
        context.assistantDataStore.edit { it[Keys.SAVE_SCREENSHOTS] = enabled }
    }

    suspend fun setApiConnectionStatus(state: ApiConnectionState, message: String) {
        context.assistantDataStore.edit {
            it[Keys.API_CONNECTION_STATE] = state.name
            it[Keys.API_CONNECTION_MESSAGE] = message
        }
    }
}
