package io.github.hackoilll000.trbflow.platform.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import io.github.hackoilll000.trbflow.MainActivity
import io.github.hackoilll000.trbflow.R

class ModelDownloadService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        createChannel()
        val label = intent?.getStringExtra(EXTRA_LABEL) ?: getString(R.string.notif_download_title)
        val progress = intent?.getIntExtra(EXTRA_PROGRESS, -1) ?: -1
        val notif = buildNotification(label, progress)
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIF_ID, notif)
            }
            true
        }.getOrDefault(false)
        if (!started) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun buildNotification(text: String, progress: Int) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle(getString(R.string.notif_download_title))
        .setContentText(text)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setProgress(100, progress.coerceIn(0, 100), progress < 0)
        .setContentIntent(
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            )
        )
        .build()

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notif_channel_download_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply { description = getString(R.string.notif_channel_download_desc) }
            )
        }
    }

    companion object {
        const val CHANNEL_ID = "trb_model_downloads"
        const val NOTIF_ID = 4102
        const val ACTION_STOP = "trb.action.STOP_DOWNLOAD_NOTIF"
        const val EXTRA_LABEL = "extra_label"
        const val EXTRA_PROGRESS = "extra_progress"

        fun updateNotification(context: Context, label: String, progressPercent: Int) {
            runCatching {
                val i = Intent(context, ModelDownloadService::class.java).apply {
                    putExtra(EXTRA_LABEL, label)
                    putExtra(EXTRA_PROGRESS, progressPercent)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(i)
                } else {
                    context.startService(i)
                }
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, ModelDownloadService::class.java))
            }
        }
    }
}
