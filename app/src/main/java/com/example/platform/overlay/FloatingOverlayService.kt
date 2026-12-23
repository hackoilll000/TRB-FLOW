package com.example.platform.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.FreefallApplication
import com.example.MainActivity
import com.example.R
import com.example.platform.audio.BackgroundVoiceControlService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Persistent draggable WindowManager floating control pill running as a `START_STICKY`
 * foreground service so Android / MIUI keeps the AI cursor & quick-voice pill alive
 * in the background until the user explicitly taps Stop/Close.
 */
class FloatingOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var rootView: View? = null
    private var expanded = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            val app = applicationContext as? FreefallApplication
            scope.launch {
                app?.container?.settingsRepository?.setFloatingOverlayEnabled(false)
            }
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }
        ensureForegroundNotification()
        if (!Settings.canDrawOverlays(this)) {
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }
        AgentCursorOverlay.attachWithOverlayPermission(this)
        if (rootView == null) {
            attachOverlay()
        }
        return START_STICKY
    }

    private fun ensureForegroundNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_overlay_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notif_channel_overlay_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
        val openPending = PendingIntent.getActivity(
            this, 301,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopPending = PendingIntent.getService(
            this, 302,
            Intent(this, FloatingOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle(getString(R.string.notif_overlay_title))
            .setContentText(getString(R.string.notif_overlay_text))
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.action_stop), stopPending)
            .build()

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOverlay() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val density = resources.displayMetrics.density
        val minTouchPx = (48f * density).toInt()
        val padH = (14f * density).toInt()
        val padV = (8f * density).toInt()

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (16f * density).toInt()
            y = (120f * density).toInt()
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EB0B111A"))
                cornerRadius = 22f * density
                setStroke((1.5f * density).toInt().coerceAtLeast(1), Color.parseColor("#00E5D1"))
            }
        }

        val pillTitle = TextView(this).apply {
            text = "▸ TF"
            setTextColor(Color.parseColor("#00E5D1"))
            textSize = 13f
            minHeight = minTouchPx
            minWidth = minTouchPx
            gravity = Gravity.CENTER
            setPadding((6f * density).toInt(), 0, (6f * density).toInt(), 0)
            contentDescription = "TRB Flow quick control pill"
        }

        val controlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }

        val app = applicationContext as FreefallApplication
        fun actionBtn(label: String, colorHex: String, onClick: () -> Unit): Button =
            Button(this).apply {
                text = label
                isAllCaps = false
                setTextColor(Color.parseColor(colorHex))
                setBackgroundColor(Color.TRANSPARENT)
                textSize = 13f
                minHeight = minTouchPx
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setPadding((8f * density).toInt(), 0, (8f * density).toInt(), 0)
                setOnClickListener { onClick() }
            }

        val voiceBtn = actionBtn("Voice Listening: OFF", "#10E098") {
            expanded = false
            controlsRow.visibility = View.GONE
            if (BackgroundVoiceControlService.isRunning.value) {
                scope.launch { app.container.settingsRepository.setBackgroundVoiceEnabled(false) }
                BackgroundVoiceControlService.stop(this)
            } else {
                scope.launch { app.container.settingsRepository.setBackgroundVoiceEnabled(true) }
                BackgroundVoiceControlService.start(this)
            }
        }
        scope.launch {
            BackgroundVoiceControlService.isRunning.collect { running ->
                voiceBtn.text = if (running) "Voice Listening: ON" else "Voice Listening: OFF"
                voiceBtn.setTextColor(Color.parseColor(if (running) "#10E098" else "#94A3B8"))
                pillTitle.text = if (running) "● TF" else "▸ TF"
            }
        }

        controlsRow.addView(voiceBtn)
        controlsRow.addView(actionBtn("Test Cursor (YT)", "#00E5D1") {
            expanded = false
            controlsRow.visibility = View.GONE
            CursorShowcaseRunner.runYouTubeSubscribeShowcase(this, scope)
        })
        controlsRow.addView(actionBtn("Open TRB Flow", "#F1F5F9") {
            expanded = false
            controlsRow.visibility = View.GONE
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        controlsRow.addView(actionBtn("Pause / Resume", "#F59E0B") {
            app.container.orchestrator.togglePauseResume()
        })
        controlsRow.addView(actionBtn("STOP", "#EF4444") {
            AgentCursorOverlay.hide()
            app.container.orchestrator.emergencyStop()
        })
        controlsRow.addView(actionBtn("Close Pill", "#94A3B8") {
            scope.launch { app.container.settingsRepository.setFloatingOverlayEnabled(false) }
            stopForegroundAndSelf()
        })

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        pillTitle.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    params.x = initialX + dx
                    params.y = initialY + dy
                    runCatching { wm.updateViewLayout(container, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        expanded = !expanded
                        controlsRow.visibility = if (expanded) View.VISIBLE else View.GONE
                    }
                    true
                }
                else -> false
            }
        }

        container.addView(pillTitle)
        container.addView(controlsRow)
        runCatching {
            wm.addView(container, params)
            rootView = container
            _isRunning.value = true
        }.onFailure {
            stopForegroundAndSelf()
        }
    }

    private fun stopForegroundAndSelf() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        rootView?.let { runCatching { windowManager?.removeView(it) } }
        rootView = null
        scope.cancel()
        _isRunning.value = false
    }

    companion object {
        const val ACTION_STOP = "com.example.freefall.OVERLAY_STOP"
        private const val CHANNEL_ID = "freefall_overlay_pill"
        private const val NOTIF_ID = 4403

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            if (Settings.canDrawOverlays(context)) {
                val intent = Intent(context, FloatingOverlayService::class.java)
                runCatching { ContextCompat.startForegroundService(context, intent) }
                    .onFailure { runCatching { context.startService(intent) } }
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, FloatingOverlayService::class.java).setAction(ACTION_STOP))
            }.onFailure {
                runCatching { context.stopService(Intent(context, FloatingOverlayService::class.java)) }
            }
            _isRunning.value = false
        }
    }
}
