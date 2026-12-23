package com.example.platform.screen_capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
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
import android.os.IBinder
import android.util.Base64
import android.util.DisplayMetrics
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.core.logging.SanitizedLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

data class CapturedFrame(
    val jpegBase64: String,
    val hash: String,
    val widthPx: Int,
    val heightPx: Int,
    val rotation: Int,
    val timestampMs: Long,
)

/**
 * Explicit user-authorized MediaProjection foreground service.
 * Never auto-restarts after revocation, displays a visible Stop notification, and deduplicates frames.
 */
class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null
    private var lastFrameMs = 0L
    private var lastHash: String? = null
    private var qualityPercent = 65
    private var maxWidthPx = 720
    private var minIntervalMs = 1200L

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            SanitizedLogger.w("ScreenCapture", "MediaProjection revoked or stopped by system.")
            stopCaptureAndSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopCaptureAndSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_DATA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_DATA_INTENT)
                }
                qualityPercent = intent.getIntExtra(EXTRA_QUALITY, 65).coerceIn(25, 95)
                maxWidthPx = intent.getIntExtra(EXTRA_MAX_WIDTH, 720).coerceIn(360, 1280)
                minIntervalMs = intent.getIntExtra(EXTRA_INTERVAL_MS, 1200).toLong().coerceIn(500L, 10_000L)

                if (resultCode != Activity.RESULT_OK || data == null) {
                    SanitizedLogger.w("ScreenCapture", "Screen capture consent denied or invalid.")
                    stopCaptureAndSelf()
                    return START_NOT_STICKY
                }
                startForegroundWithNotification()
                startProjection(resultCode, data)
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundWithNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_capture_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notif_channel_capture_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
        val stopIntent = Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(
            this, 101, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openPending = PendingIntent.getActivity(
            this, 102, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle(getString(R.string.notif_capture_title))
            .setContentText(getString(R.string.notif_capture_text))
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_media_pause, getString(R.string.action_stop), stopPending)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun startProjection(resultCode: Int, data: Intent) {
        runCatching {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mpm.getMediaProjection(resultCode, data)
                ?: throw IllegalStateException("MediaProjection returned null.")
            mediaProjection = projection

            workerThread = HandlerThread("FreefallCapture").apply { start() }
            workerHandler = Handler(workerThread!!.looper)
            projection.registerCallback(projectionCallback, workerHandler)

            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val srcW: Int
            val srcH: Int
            val densityDpi: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bounds = wm.currentWindowMetrics.bounds
                srcW = bounds.width().coerceAtLeast(360)
                srcH = bounds.height().coerceAtLeast(640)
                densityDpi = resources.configuration.densityDpi.coerceAtLeast(120)
            } else {
                val metrics = DisplayMetrics()
                @Suppress("DEPRECATION")
                wm.defaultDisplay.getRealMetrics(metrics)
                srcW = metrics.widthPixels.coerceAtLeast(360)
                srcH = metrics.heightPixels.coerceAtLeast(640)
                densityDpi = metrics.densityDpi.coerceAtLeast(120)
            }
            val scale = (maxWidthPx.toFloat() / srcW.toFloat()).coerceAtMost(1f)
            val capW = (srcW * scale).toInt().coerceAtLeast(240)
            val capH = (srcH * scale).toInt().coerceAtLeast(240)

            val reader = ImageReader.newInstance(capW, capH, PixelFormat.RGBA_8888, 2)
            imageReader = reader
            reader.setOnImageAvailableListener({ r -> processNextFrame(r, capW, capH) }, workerHandler)

            virtualDisplay = projection.createVirtualDisplay(
                "FreefallScreenObserver",
                capW,
                capH,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                workerHandler,
            )
            _isCapturing.value = true
            SanitizedLogger.i("ScreenCapture", "Started capture at ${capW}x${capH} q=$qualityPercent%")
        }.onFailure { e ->
            SanitizedLogger.e("ScreenCapture", "Failed to start MediaProjection", e)
            stopCaptureAndSelf()
        }
    }

    private fun processNextFrame(reader: ImageReader, width: Int, height: Int) {
        val now = System.currentTimeMillis()
        val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return
        var rawBitmap: Bitmap? = null
        var cropped: Bitmap? = null
        try {
            if (now - lastFrameMs < minIntervalMs) return
            val plane = image.planes.firstOrNull() ?: return
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride.coerceAtLeast(1)
            val rowStride = plane.rowStride.coerceAtLeast(pixelStride * width)
            val rowPadding = (rowStride - pixelStride * width).coerceAtLeast(0)
            val padPixels = rowPadding / pixelStride
            rawBitmap = Bitmap.createBitmap(
                width + padPixels,
                height,
                Bitmap.Config.ARGB_8888,
            )
            buffer.rewind()
            rawBitmap.copyPixelsFromBuffer(buffer)
            cropped = if (rawBitmap.width != width) {
                Bitmap.createBitmap(rawBitmap, 0, 0, width, height)
            } else {
                rawBitmap
            }
            val out = ByteArrayOutputStream()
            cropped.compress(Bitmap.CompressFormat.JPEG, qualityPercent, out)
            val jpegBytes = out.toByteArray()
            val hash = sha256Short(jpegBytes)
            if (hash == lastHash) return // Frame deduplication
            lastHash = hash
            lastFrameMs = now
            val rotation = getSystemService(DisplayManager::class.java)
                ?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
            _latestFrame.value = CapturedFrame(
                jpegBase64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP),
                hash = hash,
                widthPx = width,
                heightPx = height,
                rotation = rotation,
                timestampMs = now,
            )
            _frameCount.value = _frameCount.value + 1
        } catch (t: Throwable) {
            SanitizedLogger.w("ScreenCapture", "Frame skipped safely (${t.javaClass.simpleName}): ${t.message}")
        } finally {
            runCatching { if (cropped != null && cropped !== rawBitmap && !cropped.isRecycled) cropped.recycle() }
            runCatching { if (rawBitmap != null && !rawBitmap.isRecycled) rawBitmap.recycle() }
            runCatching { image.close() }
        }
    }

    private fun sha256Short(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun stopCaptureAndSelf() {
        releaseResources()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun releaseResources() {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        }
        mediaProjection = null
        workerThread?.quitSafely()
        workerThread = null
        workerHandler = null
        _isCapturing.value = false
    }

    override fun onDestroy() {
        super.onDestroy()
        releaseResources()
    }

    companion object {
        const val ACTION_START = "com.example.freefall.CAPTURE_START"
        const val ACTION_STOP = "com.example.freefall.CAPTURE_STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA_INTENT = "data_intent"
        const val EXTRA_QUALITY = "quality"
        const val EXTRA_MAX_WIDTH = "max_width"
        const val EXTRA_INTERVAL_MS = "interval_ms"
        private const val CHANNEL_ID = "freefall_screen_capture"
        private const val NOTIF_ID = 4401

        private val _isCapturing = MutableStateFlow(false)
        val isCapturing: StateFlow<Boolean> = _isCapturing.asStateFlow()

        private val _latestFrame = MutableStateFlow<CapturedFrame?>(null)
        val latestFrame: StateFlow<CapturedFrame?> = _latestFrame.asStateFlow()

        private val _frameCount = MutableStateFlow(0)
        val frameCount: StateFlow<Int> = _frameCount.asStateFlow()

        fun stop(context: Context) {
            context.stopService(Intent(context, ScreenCaptureService::class.java))
            _isCapturing.value = false
        }
    }
}
