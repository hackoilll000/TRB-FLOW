package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.diagnostics.DeviceHardwareSnapshot
import com.example.core.permissions.PermissionSnapshot
import com.example.domain.providers.LocalRuntimeState
import com.example.ui.theme.RiskLow

@Composable
fun MoreScreen(
    permissions: PermissionSnapshot,
    hardware: DeviceHardwareSnapshot,
    localRuntime: LocalRuntimeState,
    taskCount: Int,
    agentCursorEnabled: Boolean,
    onToggleAgentCursor: (Boolean) -> Unit,
    onPreviewAgentCursor: () -> Unit,
    onOpenLiveSession: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenRepoScanner: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Offline Engine", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = localRuntime.loadedModelName ?: "No model loaded",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (localRuntime.loadedModelId != null) RiskLow else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${hardware.totalRamMb} MB RAM · ${hardware.freeStorageMb} MB free · ${hardware.supportedAbis.firstOrNull() ?: "unknown"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NearMe,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("AI Arrow Cursor", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Animated on-screen pointer showing every tap & scroll",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = agentCursorEnabled,
                            onCheckedChange = onToggleAgentCursor,
                            modifier = Modifier.testTag("more_cursor_toggle"),
                        )
                    }
                    OutlinedButton(
                        onClick = onPreviewAgentCursor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("more_cursor_preview_button"),
                    ) {
                        Text("Test Cursor (YouTube Showcase)")
                    }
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
                Column {
                    MoreRow(
                        icon = Icons.Filled.Radar,
                        title = "Live Session",
                        subtitle = "Real-time stream & safety steps",
                        onClick = onOpenLiveSession,
                        tag = "more_live_session",
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    MoreRow(
                        icon = Icons.Filled.Shield,
                        title = "Permissions",
                        subtitle = "${permissions.readinessCount}/3 core active",
                        onClick = onOpenPermissions,
                        tag = "more_permissions",
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    MoreRow(
                        icon = Icons.Filled.History,
                        title = "History",
                        subtitle = if (taskCount == 0) "No saved tasks" else "$taskCount saved tasks",
                        onClick = onOpenHistory,
                        tag = "more_history",
                    )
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
                Column {
                    MoreRow(
                        icon = Icons.Filled.PrivacyTip,
                        title = "Privacy & API Keys",
                        subtitle = "Offline mode, blocked apps, optional keys",
                        onClick = onOpenPrivacy,
                        tag = "more_privacy",
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    MoreRow(
                        icon = Icons.Filled.Settings,
                        title = "Settings",
                        subtitle = "Theme, voice, language, context size",
                        onClick = onOpenSettings,
                        tag = "more_settings",
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    MoreRow(
                        icon = Icons.Filled.BugReport,
                        title = "Diagnostics",
                        subtitle = "Device info & sanitized logs",
                        onClick = onOpenDiagnostics,
                        tag = "more_diagnostics",
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    MoreRow(
                        icon = Icons.Filled.Search,
                        title = "Repository APK Scanner",
                        subtitle = "Scan GitHub, GitLab & Codeberg trees",
                        onClick = onOpenRepoScanner,
                        tag = "more_repo_scanner",
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    MoreRow(
                        icon = Icons.Filled.Info,
                        title = "About & Credits",
                        subtitle = "AYUSH MONDAL · YouTube · Integrity · Updates",
                        onClick = onOpenAbout,
                        tag = "more_about",
                    )
                }
            }
        }
    }
}

@Composable
private fun MoreRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    tag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
