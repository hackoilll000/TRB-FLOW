package io.github.hackoilll000.trbflow.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hackoilll000.trbflow.BuildConfig
import io.github.hackoilll000.trbflow.ui.FreefallViewModel
import io.github.hackoilll000.trbflow.ui.components.TrbSectionCard

@Composable
fun DiagnosticsScreen(viewModel: FreefallViewModel) {
    val hw by viewModel.hardwareSnapshot.collectAsStateWithLifecycle()
    val perms by viewModel.permissionSnapshot.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            TrbSectionCard(
                title = "Device Hardware & Performance Tier",
                subtitle = "${hw.manufacturer} ${hw.model} • Android ${hw.androidVersion}",
                icon = Icons.Filled.Build,
            ) {
                Text("Tier: ${hw.performanceProfile.tier.displayName}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(6.dp))
                Text("RAM: ${hw.totalRamMb} MB (Avail: ${hw.availableRamMb} MB)", style = MaterialTheme.typography.bodyMedium)
                Text("CPU Cores: ${hw.cpuCores} • Primary ABI: ${hw.abi}", style = MaterialTheme.typography.bodyMedium)
                Text("Storage Free: ${hw.freeStorageMb} MB", style = MaterialTheme.typography.bodyMedium)
                Text("Recommended Context: ${hw.performanceProfile.recommendedContextLength} tokens", style = MaterialTheme.typography.bodyMedium)
                Text("Parallel Download Streams: ${hw.performanceProfile.downloadStreams}x", style = MaterialTheme.typography.bodyMedium)
                Spacer(modifier = Modifier.height(10.dp))
                Button(onClick = viewModel::refreshDiagnostics) { Text("Refresh Telemetry") }
            }
        }

        item {
            TrbSectionCard(title = "Build & Permission Snapshot") {
                Text("App ID: ${BuildConfig.APPLICATION_ID} v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelMedium)
                Spacer(modifier = Modifier.height(4.dp))
                Text("Mic: ${perms.microphoneGranted} • Accessibility: ${perms.accessibilityEnabled} (Live=${perms.accessibilityConnected})", style = MaterialTheme.typography.bodyMedium)
                Text("Overlay: ${perms.overlayGranted} • Screen Capture: ${perms.screenCaptureActive} • Online: ${perms.networkConnected}", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
