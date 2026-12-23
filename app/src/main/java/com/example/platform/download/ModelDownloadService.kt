package com.example.platform.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.FreefallApplication
import com.example.MainActivity
import com.example.R
import com.example.core.logging.SanitizedLogger
import com.example.domain.huggingface.DownloadStatus
import com.example.domain.huggingface.DownloadTaskState
import com.example.domain.huggingface.ModelDownloadManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground data-sync service keeping offline GGUF model downloads alive
 * across backgrounding, screen lock, and aggressive OEM battery savers (e.g. MIUI).
 */
class ModelDownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var startedForeground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = applicationContext as? FreefallApplication ?: run {
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_CANCEL_ALL) {
            app.container.modelDownloadManager.pauseAllActive()
            stopServiceCleanly()
            return START_NOT_STICKY
        }

        ensureChannel()
        if (!startedForeground) {
            val initialNotif = buildNotification(
                title = getString(R.string.notif_download_title),
                text = "Connecting to Hugging Face…",
                progressPercent = 0,
                indeterminate = true,
            )
            val ok = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIF_ID,
                        initialNotif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                    )
                } else {
                    startForeground(NOTIF_ID, initialNotif)
                }
                startedForeground = true
            }.isSuccess
            if (!ok) {
                SanitizedLogger.w("ModelDownloadSvc", "Could not enter foreground mode; continuing download in process.")
                stopSelf()
                return START_NOT_STICKY
            }
        }

        acquireWakeLock()

        if (observerJob == null) {
            observerJob = scope.launch {
                app.container.modelDownloadManager.downloads.collectLatest { map ->
                    handleDownloadsUpdate(map.values)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun handleDownloadsUpdate(tasks: Collection<DownloadTaskState>) {
        val active = tasks.filter {
            it.status == DownloadStatus.QUEUED ||
                it.status == DownloadStatus.DOWNLOADING ||
                it.status == DownloadStatus.VERIFYING
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (active.isEmpty()) {
            val latestCompleted = tasks.firstOrNull { it.status == DownloadStatus.COMPLETED }
            if (latestCompleted != null) {
                runCatching {
                    val openPending = PendingIntent.getActivity(
                        this, 202, Intent(this, MainActivity::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    val doneNotif = NotificationCompat.Builder(this, CHANNEL_ID)
                        .setSmallIcon(android.R.drawable.stat_sys_download_done)
                        .setContentTitle(getString(R.string.notif_download_complete))
                        .setContentText(latestCompleted.fileName.substringAfterLast('/'))
                        .setAutoCancel(true)
                        .setContentIntent(openPending)
                        .build()
                    nm.notify(NOTIF_DONE_ID, doneNotif)
                }
            }
            stopServiceCleanly()
            return
        }

        val primary = active.first()
        val pct = (primary.progress * 100f).toInt().coerceIn(0, 100)
        val sizeText = if (primary.totalBytes > 0L) {
            "${ModelDownloadManager.formatSize(primary.bytesDownloaded)} / ${ModelDownloadManager.formatSize(primary.totalBytes)}"
        } else {
            ModelDownloadManager.formatSize(primary.bytesDownloaded)
        }
        val title = if (active.size > 1) {
            "Downloading ${active.size} AI models"
        } else {
            primary.fileName.substringAfterLast('/')
        }
        val subtitle = when (primary.status) {
            DownloadStatus.VERIFYING -> "Verifying GGUF integrity…"
            DownloadStatus.QUEUED -> "Queued…"
            else -> "$pct% · $sizeText"
        }
        val notif = buildNotification(
            title = title,
            text = subtitle,
            progressPercent = pct,
            indeterminate = primary.totalBytes <= 0L || primary.status == DownloadStatus.VERIFYING,
        )
        runCatching { nm.notify(NOTIF_ID, notif) }
    }

    private fun buildNotification(
        title: String,
        text: String,
        progressPercent: Int,
        indeterminate: Boolean,
    ): Notification {
        val openPending = PendingIntent.getActivity(
            this, 201, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val pauseIntent = Intent(this, ModelDownloadService::class.java).setAction(ACTION_CANCEL_ALL)
        val pausePending = PendingIntent.getService(
            this, 203, pauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progressPercent, indeterminate)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_media_pause, getString(R.string.action_pause), pausePending)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_download_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notif_channel_download_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun acquireWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "freefall:model_download").apply {
                setReferenceCounted(false)
                acquire(15 * 60 * 1000L) // bounded 15-minute wake lock
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun stopServiceCleanly() {
        releaseWakeLock()
        startedForeground = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        SanitizedLogger.w("ModelDownloadSvc", "dataSync foreground service timeout reached; stopping cleanly.")
        stopServiceCleanly()
    }

    override fun onDestroy() {
        super.onDestroy()
        observerJob?.cancel()
        observerJob = null
        releaseWakeLock()
        scope.cancel()
    }

    companion object {
        const val ACTION_START = "com.example.freefall.DOWNLOAD_START"
        const val ACTION_CANCEL_ALL = "com.example.freefall.DOWNLOAD_CANCEL_ALL"
        private const val CHANNEL_ID = "freefall_model_downloads"
        private const val NOTIF_ID = 4402
        private const val NOTIF_DONE_ID = 4403

        fun start(context: Context) {
            runCatching {
                val intent = Intent(context, ModelDownloadService::class.java).setAction(ACTION_START)
                ContextCompat.startForegroundService(context, intent)
            }.onFailure { e ->
                SanitizedLogger.w("ModelDownloadSvc", "Deferred foreground start: ${e.message}")
            }
        }
    }
}
