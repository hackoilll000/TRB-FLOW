package io.github.hackoilll000.trbflow.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hackoilll000.trbflow.core.permissions.PermissionStatusHelper
import io.github.hackoilll000.trbflow.core.permissions.RestrictedPermissionHelper
import io.github.hackoilll000.trbflow.core.permissions.RestrictedPermissionType
import io.github.hackoilll000.trbflow.ui.FreefallViewModel
import io.github.hackoilll000.trbflow.ui.components.PermissionSetupSheet
import io.github.hackoilll000.trbflow.ui.components.TrbSectionCard

@Composable
fun PermissionsScreen(viewModel: FreefallViewModel) {
    val context = LocalContext.current
    val snapshot by viewModel.permissionSnapshot.collectAsStateWithLifecycle()
    var activeSetupPermission by rememberSaveable { mutableStateOf<RestrictedPermissionType?>(null) }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.refreshDiagnostics()
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.refreshDiagnostics()
    }
    val multiRuntimeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.refreshDiagnostics()
        val latest = PermissionStatusHelper.inspect(context)
        when {
            !latest.overlayGranted -> activeSetupPermission = RestrictedPermissionType.SYSTEM_ALERT_WINDOW
            !latest.accessibilityEnabled -> activeSetupPermission = RestrictedPermissionType.ACCESSIBILITY
        }
    }
    val projectionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            viewModel.startScreenCaptureFromResult(res.resultCode, res.data!!)
        }
        viewModel.refreshDiagnostics()
    }

    activeSetupPermission?.let { targetType ->
        PermissionSetupSheet(
            permissionType = targetType,
            onDismiss = {
                activeSetupPermission = null
                viewModel.refreshDiagnostics()
            },
            onPermissionGranted = {
                viewModel.refreshDiagnostics()
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            val allCoreReady = snapshot.microphoneGranted &&
                snapshot.notificationsGranted &&
                snapshot.overlayGranted &&
                snapshot.accessibilityEnabled
            TrbSectionCard(
                title = "1-Tap Guided Permission Setup",
                subtitle = if (allCoreReady) {
                    "All permissions ready across Android 7–16+!"
                } else {
                    "Grants Microphone + Notifications in 1 tap, then guides Overlay & Accessibility. Standard Mode (Voice, Settings, Chrome, YouTube, Files, Research) works even without Accessibility."
                },
                icon = Icons.Filled.AutoFixHigh,
            ) {
                Button(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("one_tap_setup_permissions_button"),
                    onClick = {
                        val runtimeToRequest = buildList {
                            if (!snapshot.microphoneGranted) add(Manifest.permission.RECORD_AUDIO)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !snapshot.notificationsGranted) {
                                add(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }.toTypedArray()
                        if (runtimeToRequest.isNotEmpty()) {
                            multiRuntimeLauncher.launch(runtimeToRequest)
                        } else if (!snapshot.overlayGranted) {
                            activeSetupPermission = RestrictedPermissionType.SYSTEM_ALERT_WINDOW
                        } else if (!snapshot.accessibilityEnabled) {
                            activeSetupPermission = RestrictedPermissionType.ACCESSIBILITY
                        } else {
                            viewModel.refreshDiagnostics()
                        }
                    },
                ) {
                    Text(if (allCoreReady) "All Permissions Ready ✓" else "Auto-Start All Permissions Setup")
                }
            }
        }

        item {
            TrbSectionCard(
                title = "Microphone (Voice Control)",
                subtitle = if (snapshot.microphoneGranted) "Granted — offline Vosk & voice commands active" else "Needed for voice-to-action",
                icon = Icons.Filled.Mic,
            ) {
                Button(onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }) {
                    Text(if (snapshot.microphoneGranted) "Granted" else "Grant Microphone")
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            item {
                TrbSectionCard(
                    title = "Notifications",
                    subtitle = if (snapshot.notificationsGranted) "Granted" else "Shows persistent Stop button for voice & downloads",
                    icon = Icons.Filled.Notifications,
                ) {
                    Button(onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                        Text(if (snapshot.notificationsGranted) "Granted" else "Grant Notifications")
                    }
                }
            }
        }

        item {
            TrbSectionCard(
                title = "Accessibility Interaction Service",
                subtitle = if (snapshot.accessibilityEnabled) {
                    "Connected (${if (snapshot.accessibilityConnected) "Active" else "Starting"})"
                } else {
                    "Required to tap buttons in ZArchiver, File Explorer, Gallery & type code automatically"
                },
                icon = Icons.Filled.AccessibilityNew,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        if (snapshot.accessibilityEnabled) {
                            RestrictedPermissionHelper.openPermissionSettings(context, RestrictedPermissionType.ACCESSIBILITY)
                        } else {
                            activeSetupPermission = RestrictedPermissionType.ACCESSIBILITY
                        }
                    }) {
                        Text(if (snapshot.accessibilityEnabled) "Open Accessibility Settings" else "Guided Setup (TRB Flow)")
                    }
                    if (!snapshot.accessibilityEnabled) {
                        OutlinedButton(onClick = {
                            RestrictedPermissionHelper.openAppInfoSettings(context)
                        }) {
                            Text("App Info")
                        }
                    }
                }
            }
        }

        item {
            TrbSectionCard(
                title = "Display Over Other Apps (3D Cursor)",
                subtitle = if (snapshot.overlayGranted) "Granted" else "Shows live 3D AI arrow cursor & top HUD pill above other apps",
                icon = Icons.Filled.Layers,
            ) {
                Button(onClick = {
                    if (snapshot.overlayGranted) {
                        RestrictedPermissionHelper.openPermissionSettings(context, RestrictedPermissionType.SYSTEM_ALERT_WINDOW)
                    } else {
                        activeSetupPermission = RestrictedPermissionType.SYSTEM_ALERT_WINDOW
                    }
                }) {
                    Text(if (snapshot.overlayGranted) "Overlay Enabled" else "Allow Overlay")
                }
            }
        }

        item {
            TrbSectionCard(
                title = "Screen Observation (MediaProjection)",
                subtitle = if (snapshot.screenCaptureActive) "Active — capturing visual context" else "Optional live screenshot sharing for Vision AI models",
                icon = Icons.Filled.Screenshot,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (snapshot.screenCaptureActive) {
                        OutlinedButton(onClick = viewModel::stopScreenCapture) { Text("Stop Capture") }
                    } else {
                        Button(onClick = {
                            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                            projectionLauncher.launch(mgr.createScreenCaptureIntent())
                        }) { Text("Start Screen Observation") }
                    }
                }
            }
        }

        item {
            TrbSectionCard(
                title = "Unrestricted Background Battery",
                subtitle = if (snapshot.batteryUnrestricted) "Unrestricted" else "Helps keep offline voice & long GGUF downloads alive",
                icon = Icons.Filled.BatteryChargingFull,
            ) {
                OutlinedButton(onClick = {
                    val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri())
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(i) }
                }) {
                    Text(if (snapshot.batteryUnrestricted) "Unrestricted" else "Optimize Battery Settings")
                }
            }
        }
    }
}
