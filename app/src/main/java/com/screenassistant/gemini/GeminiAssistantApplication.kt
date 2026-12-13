package com.screenassistant.gemini

import android.app.Application
import com.screenassistant.gemini.ai.GeminiApiClient
import com.screenassistant.gemini.ai.GeminiLiveSessionManager
import com.screenassistant.gemini.ai.GeminiModelProvider
import com.screenassistant.gemini.ai.GeminiRepository
import com.screenassistant.gemini.capture.ScreenCaptureManager
import com.screenassistant.gemini.data.database.AppDatabase
import com.screenassistant.gemini.data.preferences.AssistantPreferences
import com.screenassistant.gemini.data.repository.ConversationRepository
import com.screenassistant.gemini.security.ApiKeyManager
import com.screenassistant.gemini.service.AssistantSessionController
import com.screenassistant.gemini.voice.AudioStateManager
import com.screenassistant.gemini.voice.VoiceInputManager
import com.screenassistant.gemini.voice.VoiceOutputManager

/**
 * Simple manual constructor-injection container keeping all core services and repositories
 * cleanly scoped to the application lifecycle without heavyweight DI frameworks.
 */
class GeminiAssistantApplication : Application() {

    lateinit var apiKeyManager: ApiKeyManager
        private set

    lateinit var preferences: AssistantPreferences
        private set

    lateinit var database: AppDatabase
        private set

    lateinit var conversationRepository: ConversationRepository
        private set

    lateinit var geminiRepository: GeminiRepository
        private set

    lateinit var screenCaptureManager: ScreenCaptureManager
        private set

    lateinit var audioStateManager: AudioStateManager
        private set

    lateinit var voiceInputManager: VoiceInputManager
        private set

    lateinit var voiceOutputManager: VoiceOutputManager
        private set

    lateinit var sessionController: AssistantSessionController
        private set

    override fun onCreate() {
        super.onCreate()

        apiKeyManager = ApiKeyManager(this)
        preferences = AssistantPreferences(this)
        database = AppDatabase.getInstance(this)
        conversationRepository = ConversationRepository(database.conversationDao())

        val firebaseAiService = com.screenassistant.gemini.ai.FirebaseAiService()
        val apiClient = GeminiApiClient()
        val modelProvider = GeminiModelProvider()
        val liveSessionManager = GeminiLiveSessionManager()
        geminiRepository = GeminiRepository(
            apiKeyManager = apiKeyManager,
            preferences = preferences,
            firebaseAiService = firebaseAiService,
            apiClient = apiClient,
            modelProvider = modelProvider,
            liveSessionManager = liveSessionManager
        )

        screenCaptureManager = ScreenCaptureManager(this)
        audioStateManager = AudioStateManager(this)
        voiceInputManager = VoiceInputManager(this)
        voiceOutputManager = VoiceOutputManager(this)

        sessionController = AssistantSessionController(
            apiKeyManager = apiKeyManager,
            preferences = preferences,
            geminiRepository = geminiRepository,
            conversationRepository = conversationRepository,
            screenCaptureManager = screenCaptureManager,
            audioStateManager = audioStateManager,
            voiceInputManager = voiceInputManager,
            voiceOutputManager = voiceOutputManager
        )
    }

    override fun onTerminate() {
        voiceInputManager.stopAllCapture()
        voiceOutputManager.release()
        screenCaptureManager.releaseAll()
        super.onTerminate()
    }
}
