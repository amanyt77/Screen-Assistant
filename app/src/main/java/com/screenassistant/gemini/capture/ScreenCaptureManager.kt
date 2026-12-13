package com.screenassistant.gemini.capture

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.math.min
import kotlin.math.roundToInt

sealed class ScreenCaptureOutcome {
    data class Success(
        val jpegBytes: ByteArray,
        val width: Int,
        val height: Int,
        val timestampMs: Long
    ) : ScreenCaptureOutcome()

    data class SecureOrBlankScreen(val reason: String) : ScreenCaptureOutcome()
    data class PermissionRequired(val reason: String) : ScreenCaptureOutcome()
    data class Error(val message: String) : ScreenCaptureOutcome()
}

/**
 * Explicit, user-authorized Android MediaProjection screen capture manager.
 * - Complies with Android 14+ callback registration requirements.
 * - Uses a dedicated background HandlerThread for ImageReader callbacks so pixel copying never janks UI.
 * - Captures a single on-demand JPEG frame only when requested and immediately releases VirtualDisplay/ImageReader.
 * - Detects FLAG_SECURE / blank protected screens gracefully.
 */
class ScreenCaptureManager(context: Context) {

    private val appContext = context.applicationContext
    private val projectionManager =
        appContext.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    private val windowManager =
        appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var mediaProjection: MediaProjection? = null

    @Volatile
    private var latestJpegBytes: ByteArray? = null

    private val _hasActiveProjection = MutableStateFlow(false)
    val hasActiveProjection: StateFlow<Boolean> = _hasActiveProjection.asStateFlow()

    private val _lastCaptureTimestamp = MutableStateFlow<Long?>(null)
    val lastCaptureTimestamp: StateFlow<Long?> = _lastCaptureTimestamp.asStateFlow()

    private val _lastCaptureDimensions = MutableStateFlow<String?>(null)
    val lastCaptureDimensions: StateFlow<String?> = _lastCaptureDimensions.asStateFlow()

    private val _captureNotice = MutableStateFlow<String?>(null)
    val captureNotice: StateFlow<String?> = _captureNotice.asStateFlow()

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            releaseProjectionOnly()
            _captureNotice.value = "Screen capture session ended or revoked by system."
        }
    }

    @Synchronized
    private fun ensureCaptureHandler(): Handler {
        val existing = captureHandler
        if (existing != null && captureThread?.isAlive == true) {
            return existing
        }
        val thread = HandlerThread("GeminiScreenCaptureThread").apply { start() }
        captureThread = thread
        return Handler(thread.looper).also { captureHandler = it }
    }

    fun initializeProjection(resultCode: Int, data: Intent): Boolean {
        releaseProjectionOnly()
        return try {
            val projection = projectionManager.getMediaProjection(resultCode, data) ?: return false
            // Mandatory on Android 14+ before creating any VirtualDisplay
            projection.registerCallback(projectionCallback, mainHandler)
            mediaProjection = projection
            _hasActiveProjection.value = true
            _captureNotice.value = null
            true
        } catch (_: SecurityException) {
            _captureNotice.value = "Screen capture permission required by Android."
            false
        } catch (e: Exception) {
            _captureNotice.value = "Unable to initialize screen capture: ${e.message}"
            false
        }
    }

    fun getLatestScreenJpeg(): ByteArray? = latestJpegBytes

    fun clearCachedCapture() {
        latestJpegBytes = null
        _lastCaptureTimestamp.value = null
        _lastCaptureDimensions.value = null
    }

    suspend fun captureCurrentScreen(): ScreenCaptureOutcome = withContext(Dispatchers.Default) {
        val projection = mediaProjection
            ?: return@withContext ScreenCaptureOutcome.PermissionRequired(
                "Explicit screen capture permission is required."
            )

        val metrics = resolveDisplayMetrics()
        val rawW = metrics.first.coerceAtLeast(360)
        val rawH = metrics.second.coerceAtLeast(360)
        val densityDpi = metrics.third.coerceAtLeast(160)

        // Downscale cleanly to max 1080px longest edge to save bandwidth, memory, and API tokens
        val scale = min(1f, MAX_CAPTURE_DIMENSION.toFloat() / maxOf(rawW, rawH).toFloat())
        val targetW = (rawW * scale).roundToInt().coerceAtLeast(320)
        val targetH = (rawH * scale).roundToInt().coerceAtLeast(320)

        val bgHandler = ensureCaptureHandler()
        var imageReader: ImageReader? = null
        var virtualDisplay: VirtualDisplay? = null

        try {
            imageReader = ImageReader.newInstance(targetW, targetH, PixelFormat.RGBA_8888, 2)

            val capturedBitmap = withTimeoutOrNull(CAPTURE_TIMEOUT_MS) {
                suspendCancellableCoroutine<Bitmap?> { continuation ->
                    var handled = false
                    imageReader.setOnImageAvailableListener({ reader ->
                        if (handled) return@setOnImageAvailableListener
                        val image = try {
                            reader.acquireLatestImage()
                        } catch (_: Exception) {
                            null
                        } ?: return@setOnImageAvailableListener

                        handled = true
                        try {
                            val plane = image.planes[0]
                            val buffer = plane.buffer
                            val pixelStride = plane.pixelStride
                            val rowStride = plane.rowStride
                            val rowPadding = rowStride - pixelStride * targetW
                            val paddedWidth = targetW + rowPadding / pixelStride

                            val fullBitmap = Bitmap.createBitmap(
                                paddedWidth,
                                targetH,
                                Bitmap.Config.ARGB_8888
                            )
                            fullBitmap.copyPixelsFromBuffer(buffer)
                            val finalBitmap = if (paddedWidth == targetW) {
                                fullBitmap
                            } else {
                                Bitmap.createBitmap(fullBitmap, 0, 0, targetW, targetH).also {
                                    fullBitmap.recycle()
                                }
                            }
                            if (continuation.isActive) {
                                continuation.resume(finalBitmap)
                            } else if (!finalBitmap.isRecycled) {
                                finalBitmap.recycle()
                            }
                        } catch (_: Exception) {
                            if (continuation.isActive) continuation.resume(null)
                        } finally {
                            image.close()
                        }
                    }, bgHandler)

                    virtualDisplay = try {
                        projection.createVirtualDisplay(
                            "GeminiScreenCapture",
                            targetW,
                            targetH,
                            densityDpi,
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                            imageReader.surface,
                            null,
                            bgHandler
                        )
                    } catch (_: SecurityException) {
                        if (continuation.isActive) continuation.resume(null)
                        null
                    } catch (_: Exception) {
                        if (continuation.isActive) continuation.resume(null)
                        null
                    }
                }
            }

            if (capturedBitmap == null) {
                return@withContext ScreenCaptureOutcome.Error(
                    "Timed out capturing screen. Tap Refresh Screen to try again."
                )
            }

            val isBlankSecure: Boolean
            val bytes: ByteArray
            try {
                isBlankSecure = isLikelyBlankOrSecureBitmap(capturedBitmap)
                val jpegOutput = ByteArrayOutputStream()
                capturedBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, jpegOutput)
                bytes = jpegOutput.toByteArray()
            } finally {
                if (!capturedBitmap.isRecycled) {
                    capturedBitmap.recycle()
                }
            }

            if (isBlankSecure) {
                _captureNotice.value =
                    "This app or screen appears protected (FLAG_SECURE) and cannot be captured."
                return@withContext ScreenCaptureOutcome.SecureOrBlankScreen(
                    "The current screen is protected against screen capture (FLAG_SECURE)."
                )
            }

            val now = System.currentTimeMillis()
            latestJpegBytes = bytes
            _lastCaptureTimestamp.value = now
            _lastCaptureDimensions.value = "${targetW}×${targetH}"
            _captureNotice.value = null

            ScreenCaptureOutcome.Success(
                jpegBytes = bytes,
                width = targetW,
                height = targetH,
                timestampMs = now
            )
        } catch (_: SecurityException) {
            releaseProjectionOnly()
            ScreenCaptureOutcome.PermissionRequired("Screen capture permission expired. Please authorize again.")
        } catch (e: Exception) {
            ScreenCaptureOutcome.Error("Screen capture failed: ${e.message ?: "unknown error"}")
        } finally {
            runCatching { virtualDisplay?.release() }
            runCatching {
                imageReader?.setOnImageAvailableListener(null, null)
                imageReader?.close()
            }
        }
    }

    @Synchronized
    fun releaseAll() {
        releaseProjectionOnly()
        clearCachedCapture()
        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null
    }

    private fun releaseProjectionOnly() {
        mediaProjection?.let { proj ->
            runCatching { proj.unregisterCallback(projectionCallback) }
            runCatching { proj.stop() }
        }
        mediaProjection = null
        _hasActiveProjection.value = false
    }

    private fun resolveDisplayMetrics(): Triple<Int, Int, Int> {
        val densityDpi = appContext.resources.displayMetrics.densityDpi
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            Triple(bounds.width(), bounds.height(), densityDpi)
        } else {
            @Suppress("DEPRECATION")
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(dm)
            Triple(dm.widthPixels, dm.heightPixels, dm.densityDpi)
        }
    }

    private fun isLikelyBlankOrSecureBitmap(bitmap: Bitmap): Boolean {
        val stepX = (bitmap.width / 12).coerceAtLeast(1)
        val stepY = (bitmap.height / 16).coerceAtLeast(1)
        var nonBlackCount = 0
        var y = stepY
        while (y < bitmap.height) {
            var x = stepX
            while (x < bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                if (r > 6 || g > 6 || b > 6) {
                    nonBlackCount++
                    if (nonBlackCount >= 4) return false
                }
                x += stepX
            }
            y += stepY
        }
        return true
    }

    companion object {
        private const val MAX_CAPTURE_DIMENSION = 1080
        private const val JPEG_QUALITY = 78
        private const val CAPTURE_TIMEOUT_MS = 2800L
    }
}
