package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.core.diagnostics.DeviceHardwareSnapshot
import com.example.core.logging.LogEntry
import com.example.core.permissions.PermissionSnapshot
import com.example.domain.providers.LocalRuntimeState
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.RiskHigh
import com.example.ui.theme.RiskLow
import com.example.ui.theme.RiskMedium
import java.util.Locale

@Composable
fun DiagnosticsScreen(
    hardware: DeviceHardwareSnapshot,
    permissions: PermissionSnapshot,
    localRuntime: LocalRuntimeState,
    isOverlayRunning: Boolean,
    logs: List<LogEntry>,
    onRefresh: () -> Unit,
    onExportLogs: () -> String,
    onClearLogs: () -> Unit,
) {
    val context = LocalContext.current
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
                SectionHeader(title = "Diagnostics", subtitle = "Live hardware, ABI, memory & redacted logs", modifier = Modifier.weight(1f))
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh diagnostics")
                }
            }
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Device & Runtime", style = MaterialTheme.typography.titleMedium)
                    DiagRow("App Version", hardware.appVersion)
                    DiagRow("Device", "${hardware.manufacturer} ${hardware.model}")
                    DiagRow("Android / API", "Android ${hardware.androidVersion} (API ${hardware.apiLevel})")
                    DiagRow("ABIs", hardware.supportedAbis.joinToString(", "))
                    DiagRow("RAM (Available / Total)", "${hardware.availableRamMb} MB / ${hardware.totalRamMb} MB")
                    DiagRow("Low Memory Pressure", if (hardware.isLowMemory) "YES" else "No")
                    DiagRow("Free Storage", "${hardware.freeStorageMb} MB / ${hardware.totalStorageMb} MB")
                    DiagRow("Rec. Max GGUF", "~${String.format(Locale.US, "%.1f", hardware.recommendedMaxModelGb)} GB")
                    DiagRow("Connectivity", if (hardware.isOnline) "Online" else "Offline")
                    DiagRow("MIUI Detected", if (hardware.isMiuiLikely) "Yes (check battery saver)" else "No")
                }
            }
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Service Health", style = MaterialTheme.typography.titleMedium)
                    HealthRow("Accessibility Service", permissions.accessibilityConnected)
                    HealthRow("Screen Capture Service", permissions.screenCaptureActive)
                    HealthRow("Floating Overlay", isOverlayRunning)
                    HealthRow("On-device llama.cpp engine", localRuntime.nativeLlamaCppAvailable)
                    DiagRow("Loaded Offline Model", localRuntime.loadedModelName ?: "None")
                    if (localRuntime.activeThreads > 0) {
                        DiagRow("Engine Config", "${localRuntime.activeThreads} threads · ctx ${localRuntime.activeContextSize}")
                    }
                    if (localRuntime.lastTokensPerSecond > 0f) {
                        DiagRow("Last Speed", "${String.format(Locale.US, "%.1f", localRuntime.lastTokensPerSecond)} tok/s")
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Sanitized Event Log (${logs.size})", style = MaterialTheme.typography.titleMedium)
                Row {
                    IconButton(onClick = {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, onExportLogs())
                        }
                        context.startActivity(Intent.createChooser(intent, "Share Sanitized Logs"))
                    }) {
                        Icon(Icons.Filled.Share, contentDescription = "Share sanitized logs")
                    }
                    IconButton(onClick = onClearLogs) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear logs")
                    }
                }
            }
        }

        if (logs.isEmpty()) {
            item {
                OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
                    Text("No recent errors or events logged")
                }
            }
        } else {
            items(logs.asReversed().take(50)) { entry ->
                val color = when (entry.level) {
                    "E" -> RiskHigh
                    "W" -> RiskMedium
                    else -> MaterialTheme.colorScheme.primary
                }
                Text(
                    text = "[${entry.level}/${entry.tag}] ${entry.message}",
                    style = MonoCodeStyle,
                    color = color,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun DiagRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MonoCodeStyle, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun HealthRow(label: String, active: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall)
        StatusBadge(
            label = if (active) "ACTIVE" else "INACTIVE",
            color = if (active) RiskLow else RiskMedium,
        )
    }
}
