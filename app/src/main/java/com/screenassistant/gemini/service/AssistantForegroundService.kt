package com.screenassistant.gemini.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.screenassistant.gemini.R
import com.screenassistant.gemini.GeminiAssistantApplication
import com.screenassistant.gemini.MainActivity
import com.screenassistant.gemini.capture.ScreenCaptureOutcome
import com.screenassistant.gemini.capture.ScreenCapturePermissionActivity
import com.screenassistant.gemini.overlay.FloatingAssistantPanel
import com.screenassistant.gemini.overlay.FloatingBubbleContent
import com.screenassistant.gemini.ui.theme.GeminiAssistantTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Foreground Service hosting the WindowManager floating AI bubble, the full animated
 * Floating Voice Assistant Panel, and Android 14+ compliant MediaProjection lifecycle.
 */
class AssistantForegroundService :
    Service(),
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    private lateinit var windowManager: WindowManager
    private lateinit var appContainer: GeminiAssistantApplication

    private var bubbleView: ComposeView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var panelView: ComposeView? = null
    private var isMediaProjectionForegroundActive = false

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performAttach()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        appContainer = application as GeminiAssistantApplication
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START

        if (action == ACTION_STOP) {
            stopAssistantAndSelf()
            return START_NOT_STICKY
        }

        // Promote to foreground immediately to comply with Android background execution limits
        promoteForegroundService(includeMediaProjection = isMediaProjectionForegroundActive)
        appContainer.sessionController.setServiceRunning(true)

        when (action) {
            ACTION_START -> {
                if (Settings.canDrawOverlays(this)) {
                    showFloatingBubble()
                }
            }

            ACTION_OPEN_PANEL -> {
                if (Settings.canDrawOverlays(this)) {
                    showFloatingBubble()
                    handleOpenAssistantPanelRequest()
                }
            }

            ACTION_MEDIA_PROJECTION_RESULT -> {
                val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                    ?: Activity.RESULT_CANCELED
                val projectionData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent?.getParcelableExtra(EXTRA_PROJECTION_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent?.getParcelableExtra(EXTRA_PROJECTION_DATA)
                }
                val reason = intent?.getStringExtra(EXTRA_REASON)
                    ?: ScreenCapturePermissionActivity.REASON_OPEN_PANEL

                if (resultCode == Activity.RESULT_OK && projectionData != null) {
                    // Android 14+ requires promoting FGS with MEDIA_PROJECTION before getMediaProjection()
                    promoteForegroundService(includeMediaProjection = true)
                    val initialized = appContainer.screenCaptureManager.initializeProjection(
                        resultCode = resultCode,
                        data = projectionData
                    )
                    if (initialized) {
                        captureAndProceed(openPanelAfter = reason == ScreenCapturePermissionActivity.REASON_OPEN_PANEL)
                    } else if (reason == ScreenCapturePermissionActivity.REASON_OPEN_PANEL) {
                        showFloatingPanelAndStartVoice()
                    }
                } else if (reason == ScreenCapturePermissionActivity.REASON_OPEN_PANEL) {
                    showFloatingPanelAndStartVoice()
                }
            }

            ACTION_MEDIA_PROJECTION_DENIED -> {
                val reason = intent?.getStringExtra(EXTRA_REASON)
                    ?: ScreenCapturePermissionActivity.REASON_OPEN_PANEL
                appContainer.sessionController.onScreenCaptured(
                    ScreenCaptureOutcome.PermissionRequired(
                        "Screen capture skipped — voice assistant is running in voice-only mode."
                    )
                )
                if (reason == ScreenCapturePermissionActivity.REASON_OPEN_PANEL) {
                    showFloatingPanelAndStartVoice()
                }
            }
        }

        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        val view = bubbleView ?: return
        val params = bubbleParams ?: return
        val metrics = resources.displayMetrics
        val margin = (10 * metrics.density).toInt()
        val bubbleW = if (view.width > 0) view.width else (64 * metrics.density).toInt()
        val bubbleH = if (view.height > 0) view.height else (64 * metrics.density).toInt()
        params.x = if (params.x + bubbleW / 2 < metrics.widthPixels / 2) {
            margin
        } else {
            (metrics.widthPixels - bubbleW - margin).coerceAtLeast(margin)
        }
        params.y = params.y.coerceIn(margin, (metrics.heightPixels - bubbleH - margin).coerceAtLeast(margin))
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    override fun onDestroy() {
        removeFloatingPanel()
        removeFloatingBubble()
        appContainer.sessionController.setServiceRunning(false)
        appContainer.screenCaptureManager.releaseAll()
        serviceScope.cancel()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun stopAssistantAndSelf() {
        removeFloatingPanel()
        removeFloatingBubble()
        appContainer.sessionController.setServiceRunning(false)
        appContainer.screenCaptureManager.releaseAll()
        isMediaProjectionForegroundActive = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun promoteForegroundService(includeMediaProjection: Boolean) {
        val notification = buildForegroundNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            var types = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            val hasMic = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            if (includeMediaProjection) {
                types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                isMediaProjectionForegroundActive = true
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, types)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var types = 0
            if (includeMediaProjection) {
                types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                isMediaProjectionForegroundActive = true
            }
            val hasMic = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasMic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, types)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showFloatingBubble() {
        if (bubbleView != null || !Settings.canDrawOverlays(this)) return

        val displayWidth = resources.displayMetrics.widthPixels
        val density = resources.displayMetrics.density
        val initialX = displayWidth - (74 * density).toInt()
        val initialY = (resources.displayMetrics.heightPixels * 0.34f).toInt()

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialX
            y = initialY
        }

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@AssistantForegroundService)
            setViewTreeViewModelStoreOwner(this@AssistantForegroundService)
            setViewTreeSavedStateRegistryOwner(this@AssistantForegroundService)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val isPanelOpen by appContainer.sessionController.isPanelOpen.collectAsState()
                GeminiAssistantTheme {
                    FloatingBubbleContent(isPanelActive = isPanelOpen)
                }
            }
        }

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var startX = 0
        var startY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isDragging = false

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        isDragging = true
                    }
                    if (isDragging) {
                        params.x = startX + dx
                        params.y = startY + dy
                        runCatching { windowManager.updateViewLayout(view, params) }
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        onFloatingBubbleTapped()
                    } else {
                        // Snap neatly to left or right edge
                        val screenW = resources.displayMetrics.widthPixels
                        val margin = (10 * density).toInt()
                        params.x = if (params.x + view.width / 2 < screenW / 2) {
                            margin
                        } else {
                            (screenW - view.width - margin).coerceAtLeast(margin)
                        }
                        runCatching { windowManager.updateViewLayout(view, params) }
                    }
                    true
                }

                else -> false
            }
        }

        bubbleParams = params
        bubbleView = view
        runCatching { windowManager.addView(view, params) }
    }

    private fun removeFloatingBubble() {
        bubbleView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        bubbleView = null
        bubbleParams = null
    }

    private fun onFloatingBubbleTapped() {
        if (panelView != null) {
            closeFloatingPanel()
        } else {
            handleOpenAssistantPanelRequest()
        }
    }

    private fun handleOpenAssistantPanelRequest() {
        serviceScope.launch {
            val settings = appContainer.preferences.settingsFlow.first()
            if (!settings.autoCaptureOnPanelOpen) {
                showFloatingPanelAndStartVoice()
                return@launch
            }

            if (appContainer.screenCaptureManager.hasActiveProjection.value) {
                captureAndProceed(openPanelAfter = true)
            } else {
                // Request explicit Android MediaProjection permission via system UI
                startActivity(
                    ScreenCapturePermissionActivity.createIntent(
                        context = this@AssistantForegroundService,
                        reason = ScreenCapturePermissionActivity.REASON_OPEN_PANEL
                    )
                )
            }
        }
    }

    private fun handleRefreshScreenRequest() {
        if (appContainer.screenCaptureManager.hasActiveProjection.value) {
            captureAndProceed(openPanelAfter = false)
        } else {
            startActivity(
                ScreenCapturePermissionActivity.createIntent(
                    context = this,
                    reason = ScreenCapturePermissionActivity.REASON_REFRESH_SCREEN
                )
            )
        }
    }

    private fun captureAndProceed(openPanelAfter: Boolean) {
        serviceScope.launch {
            // Temporarily hide overlay panel & bubble for ~140ms so the user's underlying screen is clean
            panelView?.visibility = android.view.View.INVISIBLE
            bubbleView?.visibility = android.view.View.INVISIBLE
            delay(150L)

            val outcome = appContainer.screenCaptureManager.captureCurrentScreen()

            bubbleView?.visibility = android.view.View.VISIBLE
            panelView?.visibility = android.view.View.VISIBLE

            appContainer.sessionController.onScreenCaptured(outcome)

            if (outcome is ScreenCaptureOutcome.PermissionRequired) {
                // Re-prompt only if user explicitly tapped Refresh Screen
                if (!openPanelAfter) {
                    startActivity(
                        ScreenCapturePermissionActivity.createIntent(
                            context = this@AssistantForegroundService,
                            reason = ScreenCapturePermissionActivity.REASON_REFRESH_SCREEN
                        )
                    )
                }
            }

            if (openPanelAfter) {
                showFloatingPanelAndStartVoice()
            }
        }
    }

    private fun showFloatingPanelAndStartVoice() {
        if (!Settings.canDrawOverlays(this)) return
        if (panelView == null) {
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = (28 * resources.displayMetrics.density).toInt()
            }

            val view = ComposeView(this).apply {
                setViewTreeLifecycleOwner(this@AssistantForegroundService)
                setViewTreeViewModelStoreOwner(this@AssistantForegroundService)
                setViewTreeSavedStateRegistryOwner(this@AssistantForegroundService)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    val uiState by appContainer.sessionController.panelState.collectAsState()
                    GeminiAssistantTheme {
                        Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            FloatingAssistantPanel(
                                state = uiState,
                                onToggleMic = { appContainer.sessionController.toggleMicMute() },
                                onToggleSpeaker = { appContainer.sessionController.toggleSpeakerMute() },
                                onRefreshScreen = { handleRefreshScreenRequest() },
                                onClose = { closeFloatingPanel() }
                            )
                        }
                    }
                }
            }

            panelView = view
            runCatching { windowManager.addView(view, params) }
        }
        // Hide bubble while panel is open to keep the screen uncluttered
        bubbleView?.visibility = android.view.View.GONE
        appContainer.sessionController.openSessionAndStartVoice()
    }

    private fun closeFloatingPanel() {
        appContainer.sessionController.closeSessionAndPanel()
        removeFloatingPanel()
        bubbleView?.visibility = android.view.View.VISIBLE
    }

    private fun removeFloatingPanel() {
        panelView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        panelView = null
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildForegroundNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            100,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            101,
            Intent(this, AssistantForegroundService::class.java).apply {
                action = ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_orb)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppIntent)
            .addAction(
                R.drawable.ic_notification_orb,
                getString(R.string.notification_action_stop),
                stopIntent
            )
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "gemini_screen_assistant_channel"
        private const val NOTIFICATION_ID = 4201

        private const val ACTION_START = "com.screenassistant.gemini.ACTION_START"
        private const val ACTION_STOP = "com.screenassistant.gemini.ACTION_STOP"
        private const val ACTION_OPEN_PANEL = "com.screenassistant.gemini.ACTION_OPEN_PANEL"
        private const val ACTION_MEDIA_PROJECTION_RESULT =
            "com.screenassistant.gemini.ACTION_MEDIA_PROJECTION_RESULT"
        private const val ACTION_MEDIA_PROJECTION_DENIED =
            "com.screenassistant.gemini.ACTION_MEDIA_PROJECTION_DENIED"

        private const val EXTRA_RESULT_CODE = "extra_result_code"
        private const val EXTRA_PROJECTION_DATA = "extra_projection_data"
        private const val EXTRA_REASON = "extra_reason"

        fun startAssistant(context: Context) {
            val intent = Intent(context, AssistantForegroundService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun openVoicePanel(context: Context) {
            val intent = Intent(context, AssistantForegroundService::class.java).apply {
                action = ACTION_OPEN_PANEL
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopAssistant(context: Context) {
            val intent = Intent(context, AssistantForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun deliverMediaProjectionResult(
            context: Context,
            resultCode: Int,
            data: Intent,
            reason: String
        ) {
            val intent = Intent(context, AssistantForegroundService::class.java).apply {
                action = ACTION_MEDIA_PROJECTION_RESULT
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_PROJECTION_DATA, data)
                putExtra(EXTRA_REASON, reason)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun deliverMediaProjectionDenied(context: Context, reason: String) {
            val intent = Intent(context, AssistantForegroundService::class.java).apply {
                action = ACTION_MEDIA_PROJECTION_DENIED
                putExtra(EXTRA_REASON, reason)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
