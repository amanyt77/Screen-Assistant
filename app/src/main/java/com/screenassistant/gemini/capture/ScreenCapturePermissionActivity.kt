package com.screenassistant.gemini.capture

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.screenassistant.gemini.service.AssistantForegroundService

/**
 * Translucent helper Activity launched exclusively when the user initiates screen capture
 * (via tapping the floating bubble or tapping Refresh Screen) and MediaProjection consent is needed.
 */
class ScreenCapturePermissionActivity : ComponentActivity() {

    private var reason: String = REASON_OPEN_PANEL

    private val captureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            AssistantForegroundService.deliverMediaProjectionResult(
                context = applicationContext,
                resultCode = result.resultCode,
                data = result.data!!,
                reason = reason
            )
        } else {
            AssistantForegroundService.deliverMediaProjectionDenied(
                context = applicationContext,
                reason = reason
            )
        }
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        reason = intent.getStringExtra(EXTRA_REASON) ?: REASON_OPEN_PANEL

        val projectionManager =
            getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val captureIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            projectionManager.createScreenCaptureIntent(
                MediaProjectionConfig.createConfigForDefaultDisplay()
            )
        } else {
            projectionManager.createScreenCaptureIntent()
        }
        captureLauncher.launch(captureIntent)
    }

    companion object {
        const val EXTRA_REASON = "extra_capture_reason"
        const val REASON_OPEN_PANEL = "open_panel"
        const val REASON_REFRESH_SCREEN = "refresh_screen"

        fun createIntent(context: Context, reason: String): Intent {
            return Intent(context, ScreenCapturePermissionActivity::class.java).apply {
                putExtra(EXTRA_REASON, reason)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
        }
    }
}
