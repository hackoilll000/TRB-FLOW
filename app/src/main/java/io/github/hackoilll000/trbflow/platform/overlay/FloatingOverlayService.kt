package io.github.hackoilll000.trbflow.platform.overlay

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.graphics.toColorInt
import io.github.hackoilll000.trbflow.MainActivity
import io.github.hackoilll000.trbflow.R
import io.github.hackoilll000.trbflow.TrbFlowApplication
import io.github.hackoilll000.trbflow.core.logging.SanitizedLogger
import io.github.hackoilll000.trbflow.platform.audio.BackgroundVoiceControlService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class FloatingOverlayService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var pillView: LinearLayout? = null
    private var statusTextView: TextView? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            removePill()
            stopForeground(STOP_FOREGROUND_REMOVE)
            _isRunning.value = false
            stopSelf()
            return START_NOT_STICKY
        }

        createChannel()
        val stopPending = PendingIntent.getService(
            this,
            2,
            Intent(this, FloatingOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle(getString(R.string.notif_overlay_title))
            .setContentText(getString(R.string.notif_overlay_text))
            .setOngoing(true)
            .addAction(0, getString(R.string.action_stop), stopPending)
            .setContentIntent(
                PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            )
            .build()

        val fgsOk = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, notif)
            }
            true
        }.getOrElse { err ->
            SanitizedLogger.e("FloatingOverlayService", "Failed to start foreground", err)
            false
        }

        if (!fgsOk) {
            _isRunning.value = false
            stopSelf()
            return START_NOT_STICKY
        }

        if (Settings.canDrawOverlays(this)) {
            attachPillIfNeeded()
        }
        _isRunning.value = true

        val app = application as? TrbFlowApplication
        serviceScope.launch {
            app?.orchestrator?.uiState?.collect { st ->
                statusTextView?.text = getString(R.string.overlay_status_format, st.statusBanner.take(28))
            }
        }
        return START_STICKY
    }

    private fun attachPillIfNeeded() {
        if (pillView != null) return
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        windowManager = wm
        val d = resources.displayMetrics.density
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (36 * d).toInt()
        }

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f

        val container = object : LinearLayout(this) {
            override fun performClick(): Boolean {
                super.performClick()
                return true
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = lp.x
                        startY = lp.y
                        touchX = event.rawX
                        touchY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        lp.x = startX + (event.rawX - touchX).toInt()
                        lp.y = startY + (event.rawY - touchY).toInt()
                        runCatching { wm.updateViewLayout(this, lp) }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        performClick()
                        return true
                    }
                }
                return super.onTouchEvent(event)
            }
        }.apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((14 * d).toInt(), (8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 28 * d
                setColor("#E60B111A".toColorInt())
                setStroke((1.5f * d).toInt(), "#00E5D1".toColorInt())
            }
        }

        val statusTv = TextView(this).apply {
            text = getString(R.string.overlay_ready_label)
            setTextColor(android.graphics.Color.WHITE)
            textSize = 12f
        }
        statusTextView = statusTv

        val micBtn = TextView(this).apply {
            text = getString(R.string.overlay_mic_btn)
            setTextColor("#00E5D1".toColorInt())
            textSize = 12f
            setPadding((10 * d).toInt(), (6 * d).toInt(), (10 * d).toInt(), (6 * d).toInt())
            setOnClickListener {
                BackgroundVoiceControlService.toggle(this@FloatingOverlayService)
            }
        }

        val stopBtn = TextView(this).apply {
            text = getString(R.string.overlay_stop_btn)
            setTextColor("#FB7185".toColorInt())
            textSize = 12f
            setPadding((8 * d).toInt(), (6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt())
            setOnClickListener {
                (application as? TrbFlowApplication)?.orchestrator?.emergencyStop()
                statusTv.text = getString(R.string.overlay_stopped_label)
            }
        }

        container.addView(statusTv)
        container.addView(micBtn)
        container.addView(stopBtn)

        runCatching {
            wm.addView(container, lp)
            pillView = container
        }
    }

    private fun removePill() {
        pillView?.let { v -> runCatching { windowManager?.removeViewImmediate(v) } }
        pillView = null
        statusTextView = null
    }

    override fun onDestroy() {
        removePill()
        serviceScope.cancel()
        _isRunning.value = false
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notif_channel_overlay_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply { description = getString(R.string.notif_channel_overlay_desc) }
            )
        }
    }

    companion object {
        const val CHANNEL_ID = "trb_floating_overlay"
        const val NOTIF_ID = 4104
        const val ACTION_STOP = "trb.action.STOP_OVERLAY"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            runCatching {
                val i = Intent(context, FloatingOverlayService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i)
                else context.startService(i)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, FloatingOverlayService::class.java).apply { action = ACTION_STOP })
            }
        }
    }
}
