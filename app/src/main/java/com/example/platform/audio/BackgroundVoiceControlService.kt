package com.example.platform.audio

import android.Manifest
import android.app.Notification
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
import com.example.FreefallApplication
import com.example.MainActivity
import com.example.R
import com.example.core.logging.SanitizedLogger
import com.example.core.model.SessionState
import com.example.domain.voice.OfflineVoiceModelManager
import com.example.platform.overlay.AgentCursorOverlay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService

/**
 * Persistent foreground microphone service powered by offline Vosk acoustic models.
 *
 * Converts voice to text in real time in the background across any app—zero cloud,
 * zero API key, zero Google speech popup—and immediately dispatches commands into
 * TRB Flow's AgentOrchestrator while lighting up the live AI arrow cursor overlay.
 */
class BackgroundVoiceControlService : Service(), RecognitionListener {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var voskModel: Model? = null
    private var speechService: SpeechService? = null
    private var loadedPackId: String? = null
    private var lastSubmittedText = ""
    private var lastSubmittedAtMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        when (action) {
            ACTION_STOP -> {
                val app = applicationContext as? FreefallApplication
                serviceScope.launch {
                    app?.container?.settingsRepository?.setBackgroundVoiceEnabled(false)
                }
                stopAllAndSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                setPaused(true)
                return START_STICKY
            }
            ACTION_RESUME -> {
                setPaused(false)
                return START_STICKY
            }
            ACTION_RELOAD -> {
                if (hasMicPermission(this)) {
                    ensureForeground("Reloading offline voice model…")
                    startVoskEngine(forceReload = true)
                } else {
                    _lastError.value = "Microphone permission required for offline background voice."
                    stopAllAndSelf()
                    return START_NOT_STICKY
                }
                return START_STICKY
            }
            else -> {
                ensureForeground("Starting offline voice control…")
                if (!hasMicPermission(this)) {
                    _lastError.value = "Grant Microphone permission to enable offline voice control."
                    stopAllAndSelf()
                    return START_NOT_STICKY
                }
                startVoskEngine(forceReload = false)
                return START_STICKY
            }
        }
    }

    private fun startVoskEngine(forceReload: Boolean) {
        serviceScope.launch {
            val app = applicationContext as? FreefallApplication ?: return@launch
            val settings = app.container.settingsRepository.settings.first()
            val found = app.container.voiceModelManager.getInstalledModelPath(settings.activeVoicePackId)
            if (found == null) {
                val msg = "Download an Offline Voice Pack in Models first."
                _lastError.value = msg
                _statusText.value = msg
                _isRunning.value = false
                SanitizedLogger.w("BgVoice", msg)
                stopAllAndSelf()
                return@launch
            }
            val (pack, modelDir) = found
            if (!forceReload && loadedPackId == pack.id && speechService != null) {
                setPaused(false)
                return@launch
            }

            shutdownVosk()
            _lastError.value = null
            _statusText.value = "Loading ${pack.displayName}…"
            updateNotification("Loading ${pack.displayName}…", paused = false)

            runCatching {
                val model = Model(modelDir.absolutePath)
                val recognizer = Recognizer(model, SAMPLE_RATE_HZ)
                recognizer.setWords(false)
                val svc = SpeechService(recognizer, SAMPLE_RATE_HZ)
                voskModel = model
                speechService = svc
                loadedPackId = pack.id
                _activePackName.value = pack.displayName
                _isRunning.value = true
                _isPaused.value = false
                _statusText.value = if (settings.requireWakeWord) {
                    val wordsLabel = settings.wakeWords.take(4).joinToString(" / ")
                    "Listening offline · Say \"$wordsLabel …\""
                } else {
                    "Listening offline · ${pack.displayName}"
                }
                svc.startListening(this@BackgroundVoiceControlService)
                updateNotification(_statusText.value, paused = false)
                AgentCursorOverlay.showVoiceHud(this@BackgroundVoiceControlService, "Offline Voice Ready · ${pack.sizeLabel}", isListening = true)
                SanitizedLogger.i("BgVoice", "Started offline Vosk voice control with pack=${pack.id}")
            }.onFailure { err ->
                val msg = "Could not start offline voice engine: ${err.message}"
                _lastError.value = msg
                _statusText.value = msg
                _isRunning.value = false
                SanitizedLogger.e("BgVoice", msg, err)
                stopAllAndSelf()
            }
        }
    }

    private fun setPaused(paused: Boolean) {
        _isPaused.value = paused
        runCatching { speechService?.setPause(paused) }
        val text = if (paused) {
            "Paused · Tap Resume to speak"
        } else {
            "Listening offline · ${_activePackName.value ?: "Ready"}"
        }
        _statusText.value = text
        updateNotification(text, paused = paused)
        if (paused) {
            AgentCursorOverlay.hideVoiceHud()
        }
    }

    override fun onPartialResult(hypothesis: String?) {
        if (_isPaused.value) return
        val partial = OfflineVoiceModelManager.parseVoskJsonText(hypothesis, key = "partial")
        if (partial.isNotEmpty()) {
            _liveTranscript.value = partial
            AgentCursorOverlay.showVoiceHud(this, partial, isListening = true)
        }
    }

    override fun onResult(hypothesis: String?) {
        if (_isPaused.value) return
        val text = OfflineVoiceModelManager.parseVoskJsonText(hypothesis, key = "text")
        if (text.isNotEmpty()) {
            handleFinalTranscript(text)
        }
    }

    override fun onFinalResult(hypothesis: String?) {
        if (_isPaused.value) return
        val text = OfflineVoiceModelManager.parseVoskJsonText(hypothesis, key = "text")
        if (text.isNotEmpty()) {
            handleFinalTranscript(text)
        }
    }

    override fun onError(exception: Exception?) {
        val msg = exception?.message ?: "Offline voice recognition error."
        SanitizedLogger.e("BgVoice", msg, exception)
        _lastError.value = msg
        _statusText.value = msg
    }

    override fun onTimeout() {
        // Vosk continuous mode rarely times out; silently stay ready.
    }

    private fun handleFinalTranscript(rawText: String) {
        serviceScope.launch {
            val app = applicationContext as? FreefallApplication ?: return@launch
            val settings = app.container.settingsRepository.settings.first()
            val command = OfflineVoiceModelManager.filterByWakeWord(
                rawTranscript = rawText,
                requireWakeWord = settings.requireWakeWord,
                customWakeWords = settings.wakeWords,
            ) ?: return@launch

            val now = System.currentTimeMillis()
            if (command.equals(lastSubmittedText, ignoreCase = true) && now - lastSubmittedAtMs < 2500L) {
                return@launch
            }
            // Avoid interrupting an actively executing step with stray background noise
            val state = app.container.orchestrator.session.value.state
            if (state == SessionState.EXECUTING || state == SessionState.THINKING) {
                val lower = command.lowercase()
                if (lower == "stop" || lower == "cancel" || lower == "रुको" || lower == "बंद करो") {
                    app.container.orchestrator.emergencyStop()
                    AgentCursorOverlay.showVoiceHud(this@BackgroundVoiceControlService, "Stopped", isListening = false)
                }
                return@launch
            }

            lastSubmittedText = command
            lastSubmittedAtMs = now
            _liveTranscript.value = command
            _lastCommand.value = command
            _statusText.value = "Running: \"$command\""
            updateNotification("Running: \"$command\"", paused = false)
            AgentCursorOverlay.showVoiceHud(this@BackgroundVoiceControlService, "▸ $command", isListening = false)
            SanitizedLogger.i("BgVoice", "Dispatched offline voice command: $command")
            app.container.orchestrator.startTask(command, settings)
        }
    }

    private fun ensureForeground(contentText: String) {
        createChannel()
        val notif = buildNotification(contentText, paused = _isPaused.value)
        val ok = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(NOTIF_ID, notif)
            }
            true
        }.onFailure { e ->
            SanitizedLogger.e("BgVoice", "startForeground(microphone) failed: ${e.message}", e)
            _lastError.value = "Android blocked background microphone start. Open TRB Flow and toggle Voice Control again."
        }.getOrDefault(false)
        if (!ok) {
            stopSelf()
        }
    }

    private fun updateNotification(contentText: String, paused: Boolean) {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID, buildNotification(contentText, paused))
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_voice_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notif_channel_voice_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(contentText: String, paused: Boolean): Notification {
        val openPending = PendingIntent.getActivity(
            this, 201,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val toggleIntent = Intent(this, BackgroundVoiceControlService::class.java)
            .setAction(if (paused) ACTION_RESUME else ACTION_PAUSE)
        val togglePending = PendingIntent.getService(
            this, 202, toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopPending = PendingIntent.getService(
            this, 203,
            Intent(this, BackgroundVoiceControlService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(
                getString(if (paused) R.string.notif_voice_paused else R.string.notif_voice_title)
            )
            .setContentText(contentText)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openPending)
            .addAction(
                if (paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                getString(if (paused) R.string.action_resume else R.string.action_pause),
                togglePending,
            )
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.action_stop), stopPending)
            .build()
    }

    private fun shutdownVosk() {
        runCatching {
            speechService?.stop()
            speechService?.shutdown()
        }
        speechService = null
        runCatching { voskModel?.close() }
        voskModel = null
        loadedPackId = null
    }

    private fun stopAllAndSelf() {
        shutdownVosk()
        AgentCursorOverlay.hideVoiceHud()
        _isRunning.value = false
        _isPaused.value = false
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
        shutdownVosk()
        serviceScope.cancel()
        _isRunning.value = false
        _isPaused.value = false
    }

    companion object {
        const val ACTION_START = "com.example.freefall.BG_VOICE_START"
        const val ACTION_STOP = "com.example.freefall.BG_VOICE_STOP"
        const val ACTION_PAUSE = "com.example.freefall.BG_VOICE_PAUSE"
        const val ACTION_RESUME = "com.example.freefall.BG_VOICE_RESUME"
        const val ACTION_RELOAD = "com.example.freefall.BG_VOICE_RELOAD"

        private const val SAMPLE_RATE_HZ = 16_000f
        private const val CHANNEL_ID = "freefall_bg_voice"
        private const val NOTIF_ID = 4402

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _isPaused = MutableStateFlow(false)
        val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

        private val _liveTranscript = MutableStateFlow("")
        val liveTranscript: StateFlow<String> = _liveTranscript.asStateFlow()

        private val _lastCommand = MutableStateFlow("")
        val lastCommand: StateFlow<String> = _lastCommand.asStateFlow()

        private val _statusText = MutableStateFlow("Offline background voice is off.")
        val statusText: StateFlow<String> = _statusText.asStateFlow()

        private val _activePackName = MutableStateFlow<String?>(null)
        val activePackName: StateFlow<String?> = _activePackName.asStateFlow()

        private val _lastError = MutableStateFlow<String?>(null)
        val lastError: StateFlow<String?> = _lastError.asStateFlow()

        fun hasMicPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        fun start(context: Context) {
            if (!hasMicPermission(context)) {
                _lastError.value = "Grant Microphone permission first."
                return
            }
            val intent = Intent(context, BackgroundVoiceControlService::class.java).setAction(ACTION_START)
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { e -> _lastError.value = "Could not start voice service: ${e.message}" }
        }

        fun reload(context: Context) {
            if (!_isRunning.value) return
            val intent = Intent(context, BackgroundVoiceControlService::class.java).setAction(ACTION_RELOAD)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun togglePause(context: Context) {
            if (!_isRunning.value) return
            val action = if (_isPaused.value) ACTION_RESUME else ACTION_PAUSE
            runCatching {
                context.startService(Intent(context, BackgroundVoiceControlService::class.java).setAction(action))
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, BackgroundVoiceControlService::class.java).setAction(ACTION_STOP))
            }.onFailure {
                runCatching { context.stopService(Intent(context, BackgroundVoiceControlService::class.java)) }
            }
        }
    }
}
