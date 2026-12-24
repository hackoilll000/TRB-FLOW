package io.github.hackoilll000.trbflow.platform.audio

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.hackoilll000.trbflow.MainActivity
import io.github.hackoilll000.trbflow.R
import io.github.hackoilll000.trbflow.TrbFlowApplication
import io.github.hackoilll000.trbflow.core.logging.SanitizedLogger
import io.github.hackoilll000.trbflow.domain.voice.OfflineVoiceModelManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BackgroundVoiceControlService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            (application as? TrbFlowApplication)?.voiceController?.stopListening()
            _isActive.value = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        // Prevent SecurityException on Android 14+ if RECORD_AUDIO was not granted yet
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            SanitizedLogger.w("BgVoiceService", "RECORD_AUDIO missing; stopping background voice service safely.")
            _isActive.value = false
            stopSelf()
            return START_NOT_STICKY
        }

        createChannel()
        val stopPending = PendingIntent.getService(
            this,
            3,
            Intent(this, BackgroundVoiceControlService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(getString(R.string.notif_voice_title))
            .setContentText(getString(R.string.notif_voice_subtitle))
            .setOngoing(true)
            .addAction(0, getString(R.string.action_stop), stopPending)
            .setContentIntent(
                PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            )
            .build()

        val fgsStarted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(NOTIF_ID, notif)
            }
            true
        }.getOrElse { err ->
            SanitizedLogger.e("BgVoiceService", "Unable to start microphone FGS", err)
            false
        }

        if (!fgsStarted) {
            _isActive.value = false
            stopSelf()
            return START_NOT_STICKY
        }

        _isActive.value = true
        val app = application as? TrbFlowApplication
        if (app != null) {
            serviceScope.launch {
                val settings = app.settingsRepository.settings.first()
                app.voiceController.configure(
                    wakeWordsList = OfflineVoiceModelManager.parseWakeWords(settings.customWakeWordsCsv),
                    requireWakeWord = settings.wakeWordEnabled,
                    voiceLanguageTag = settings.voiceLanguageTag,
                    onHudMessage = { msg -> app.cursorOverlay.showLiveHud(msg) },
                    onCommand = { spokenCmd ->
                        serviceScope.launch {
                            val latestSettings = app.settingsRepository.settings.first()
                            app.orchestrator.submitGoal(spokenCmd, latestSettings)
                        }
                    },
                )
                app.voiceController.startListening(
                    preferredPackId = settings.activeVoicePackId,
                    continuous = true,
                )
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        (application as? TrbFlowApplication)?.voiceController?.stopListening()
        _isActive.value = false
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notif_channel_voice_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply { description = getString(R.string.notif_channel_voice_desc) }
            )
        }
    }

    companion object {
        const val CHANNEL_ID = "trb_bg_voice"
        const val NOTIF_ID = 4103
        const val ACTION_STOP = "trb.action.STOP_BG_VOICE"

        private val _isActive = MutableStateFlow(false)
        val isActive: StateFlow<Boolean> = _isActive.asStateFlow()

        fun start(context: Context) {
            val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (!hasMic) return
            runCatching {
                val i = Intent(context, BackgroundVoiceControlService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i)
                else context.startService(i)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, BackgroundVoiceControlService::class.java).apply { action = ACTION_STOP })
            }
        }

        fun toggle(context: Context) {
            if (_isActive.value) stop(context) else start(context)
        }
    }
}
