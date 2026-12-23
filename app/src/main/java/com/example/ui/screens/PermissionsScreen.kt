package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.ScreenshotMonitor
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.core.permissions.PermissionSnapshot
import com.example.data.preferences.AppSettings
import com.example.platform.screen_capture.ScreenCaptureService
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.RiskHigh
import com.example.ui.theme.RiskLow
import com.example.ui.theme.RiskMedium

@Composable
fun PermissionsScreen(
    permissions: PermissionSnapshot,
    settings: AppSettings,
    isMiuiLikely: Boolean,
    capturedFrameCount: Int,
    onRefresh: () -> Unit,
    onStopCapture: () -> Unit,
    onOverlayToggle: (Boolean) -> Unit,
) {
    val context = LocalContext.current

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onRefresh() }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onRefresh() }

    val captureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_START
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, res.resultCode)
                putExtra(ScreenCaptureService.EXTRA_DATA_INTENT, res.data)
                putExtra(ScreenCaptureService.EXTRA_QUALITY, settings.captureQualityPercent)
                putExtra(ScreenCaptureService.EXTRA_MAX_WIDTH, settings.captureMaxWidthPx)
                putExtra(ScreenCaptureService.EXTRA_INTERVAL_MS, settings.captureMinIntervalMs)
            }
            ContextCompat.startForegroundService(context, intent)
        }
        onRefresh()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionHeader(title = "Permissions", subtitle = "Least-privilege Android authorization", modifier = Modifier.weight(1f))
                OutlinedButton(onClick = onRefresh) { Text("Refresh") }
            }
        }

        item {
            PermissionRowCard(
                icon = Icons.Filled.CloudDownload,
                title = "AI Model Downloads (Network & Private Storage)",
                statusLabel = if (permissions.networkConnected) "READY" else "CHECK NET",
                granted = permissions.networkConnected,
                description = "TRB Flow uses INTERNET, FOREGROUND_SERVICE_DATA_SYNC, and WAKE_LOCK to download .gguf models into private app storage. Broad storage and 'Install unknown apps' permissions are NOT needed (those are only for shared files or .apk installers).",
                actionLabel = if (permissions.networkConnected) "Refresh Status" else "Open Network Settings",
                onAction = {
                    if (permissions.networkConnected) onRefresh()
                    else runCatching { context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
                },
            )
        }

        item {
            PermissionRowCard(
                icon = Icons.Filled.BatteryChargingFull,
                title = "Background Downloads (Battery)",
                statusLabel = if (permissions.batteryUnrestricted) "UNRESTRICTED" else "OPTIMIZED",
                granted = permissions.batteryUnrestricted,
                description = "Optional on Xiaomi / MIUI / Android 11+. Allow unrestricted battery use so large 258 MB–1 GB AI model downloads are never paused when your screen locks.",
                actionLabel = "Battery Optimization Settings",
                onAction = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                        .onFailure { openAppSettings(context) }
                },
            )
        }

        item {
            PermissionRowCard(
                icon = Icons.Filled.Mic,
                title = "Microphone (RECORD_AUDIO)",
                statusLabel = if (permissions.microphoneGranted) "GRANTED" else "NEEDED",
                granted = permissions.microphoneGranted,
                description = "Used only when you tap Speak Request for push-to-talk speech recognition. Without it, manual text input still works.",
                actionLabel = if (permissions.microphoneGranted) "App Settings" else "Grant Mic",
                onAction = {
                    if (permissions.microphoneGranted) openAppSettings(context)
                    else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
            )
        }

        item {
            PermissionRowCard(
                icon = Icons.Filled.Notifications,
                title = "Notifications (POST_NOTIFICATIONS)",
                statusLabel = if (permissions.notificationsGranted) "GRANTED" else "OPTIONAL",
                granted = permissions.notificationsGranted,
                description = "Displays the visible foreground status indicator and Stop button during active screen capture on Android 13+.",
                actionLabel = if (permissions.notificationsGranted) "App Settings" else "Allow",
                onAction = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !permissions.notificationsGranted) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else openAppSettings(context)
                },
            )
        }

        item {
            PermissionRowCard(
                icon = Icons.Filled.AccessibilityNew,
                title = "Accessibility Service",
                statusLabel = when {
                    permissions.accessibilityConnected -> "CONNECTED"
                    permissions.accessibilityEnabled -> "ENABLED"
                    else -> "OFF"
                },
                granted = permissions.accessibilityConnected,
                description = "Enables reading non-password UI nodes and performing gestures you authorize. Password fields are always skipped. Enable 'TRB Flow Interaction Engine' in Android Settings > Accessibility.",
                actionLabel = "Open Accessibility Settings",
                onAction = {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                },
            )
        }

        item {
            PermissionRowCard(
                icon = Icons.Filled.ScreenshotMonitor,
                title = "Screen Capture (MediaProjection)",
                statusLabel = if (permissions.screenCaptureActive) "CAPTURING ($capturedFrameCount)" else "OFF",
                granted = permissions.screenCaptureActive,
                description = "Stays running in the background while TRB Flow is minimized. Note: Android security always requires one-tap consent again after a reboot or full process kill.",
                actionLabel = if (permissions.screenCaptureActive) "Stop Capture" else "Request Capture",
                onAction = {
                    if (permissions.screenCaptureActive) {
                        onStopCapture()
                    } else {
                        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                        captureLauncher.launch(mpm.createScreenCaptureIntent())
                    }
                },
            )
        }

        item {
            PermissionRowCard(
                icon = Icons.Filled.Layers,
                title = "Floating Overlay Pill & Cursor (Persistent)",
                statusLabel = if (permissions.overlayGranted) "ALLOWED" else "OFF",
                granted = permissions.overlayGranted,
                description = "Once enabled, stays running persistently in the background across all apps until you tap Stop. Includes 1-tap offline voice toggle and AI cursor preview.",
                actionLabel = if (permissions.overlayGranted) {
                    if (settings.floatingOverlayEnabled) "Disable Overlay" else "Start Overlay"
                } else "Grant Overlay",
                onAction = {
                    if (!permissions.overlayGranted) {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}"),
                        )
                        context.startActivity(intent)
                    } else {
                        onOverlayToggle(!settings.floatingOverlayEnabled)
                    }
                },
            )
        }

        if (isMiuiLikely) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = RiskMedium.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, RiskMedium.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("MIUI / Xiaomi Background Tip", style = MaterialTheme.typography.titleSmall, color = RiskMedium)
                        Text(
                            "On MIUI 12.5 (e.g. Redmi Note 9 Pro), enable 'No restrictions' under Battery Saver for TRB Flow and allow 'Display pop-up windows while running in the background' if you use the floating overlay.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        OutlinedButton(onClick = { openAppSettings(context) }) {
                            Text("Open App Info")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRowCard(
    icon: ImageVector,
    title: String,
    statusLabel: String,
    granted: Boolean,
    description: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(icon, contentDescription = null, tint = if (granted) RiskLow else MaterialTheme.colorScheme.primary)
                    Text(title, style = MaterialTheme.typography.titleSmall)
                }
                StatusBadge(label = statusLabel, color = if (granted) RiskLow else RiskHigh)
            }
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onAction, modifier = Modifier.fillMaxWidth()) {
                Text(actionLabel)
            }
        }
    }
}

private fun openAppSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
    )
}
