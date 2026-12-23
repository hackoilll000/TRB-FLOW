package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.model.SessionState
import com.example.domain.agent.LiveSessionSnapshot
import com.example.domain.providers.LocalRuntimeState
import com.example.ui.components.EmergencyStopButton
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.InteractiveCursorStage
import com.example.ui.components.RiskBadge
import com.example.ui.components.SafetyConfirmationDialog
import com.example.ui.components.SessionStatePill
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.RiskHigh
import com.example.ui.theme.RiskLow
import java.util.Locale

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.ui.draw.clip
import com.example.core.permissions.PermissionSnapshot
import com.example.platform.overlay.CursorTelemetry

@Composable
fun LiveSessionScreen(
    session: LiveSessionSnapshot,
    localRuntime: LocalRuntimeState,
    telemetry: CursorTelemetry = CursorTelemetry(),
    stylePack: com.example.platform.overlay.CursorStylePack = com.example.platform.overlay.CursorStylePack.AURORA_3D,
    permissions: PermissionSnapshot? = null,
    isListening: Boolean = false,
    partialTranscript: String = "",
    voiceError: String? = null,
    onSubmitPrompt: (String) -> Unit,
    onStartVoice: ((String) -> Unit) -> Unit = {},
    onStopVoice: () -> Unit = {},
    onTogglePause: () -> Unit,
    onEmergencyStop: () -> Unit,
    onConfirmAction: (Boolean) -> Unit,
    onOpenModels: () -> Unit,
    onLaunchSystemCursor: () -> Unit,
    onEnableAccessibility: () -> Unit = {},
) {
    var quickInput by rememberSaveable { mutableStateOf("") }

    val submitVoice: (String) -> Unit = { transcript ->
        val clean = transcript.trim()
        if (clean.isNotEmpty()) {
            quickInput = ""
            onSubmitPrompt(clean)
        }
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) onStartVoice(submitVoice)
    }

    session.pendingConfirmation?.let { req ->
        SafetyConfirmationDialog(
            request = req,
            onConfirm = { onConfirmAction(true) },
            onCancel = { onConfirmAction(false) },
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                InteractiveCursorStage(
                    latestStep = session.steps.lastOrNull(),
                    isOfflineActive = localRuntime.loadedModelId != null,
                    telemetry = telemetry,
                    stylePack = stylePack,
                    accessibilityConnected = permissions?.accessibilityConnected == true,
                    onEnableAccessibility = onEnableAccessibility,
                    onLaunchSystemCursor = onLaunchSystemCursor,
                )
            }

            if (permissions != null && (!permissions.accessibilityConnected || session.needsAccessibilityPrompt)) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.TouchApp, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                Text("Turn on Full Mobile Control", style = MaterialTheme.typography.titleSmall)
                            }
                            Text(
                                "Enable 'TRB Flow Interaction Engine' in Accessibility so the offline AI and live arrow cursor can tap, type, scroll, and control every app on your phone.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = onEnableAccessibility,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("live_enable_accessibility_button"),
                            ) {
                                Text("Enable Accessibility Control")
                            }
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
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SessionStatePill(state = session.state)
                            if (localRuntime.loadedModelId != null) {
                                StatusBadge(
                                    label = if (localRuntime.lastTokensPerSecond > 0f) {
                                        "OFFLINE · ${String.format(Locale.US, "%.1f", localRuntime.lastTokensPerSecond)} t/s"
                                    } else "OFFLINE AI",
                                    color = RiskLow,
                                )
                            } else {
                                StatusBadge(label = session.executionMode.label.uppercase(), color = MaterialTheme.colorScheme.secondary)
                            }
                        }
                        Text(
                            text = session.prompt.ifBlank { "Live session ready" },
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (session.reasoningSummary.isNotBlank()) {
                            Text(
                                text = session.reasoningSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = onTogglePause,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("live_pause_resume_button"),
                            ) {
                                Icon(
                                    imageVector = if (session.state == SessionState.PAUSED) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (session.state == SessionState.PAUSED) "Resume" else "Pause")
                            }
                            EmergencyStopButton(
                                onClick = onEmergencyStop,
                                compact = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            if (session.assistantReply.isNotBlank()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Assistant Reply", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Text(session.assistantReply, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }

            session.lastError?.let { err ->
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = RiskHigh.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, RiskHigh.copy(alpha = 0.45f)),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = RiskHigh, modifier = Modifier.size(18.dp))
                                Text(err.title, style = MaterialTheme.typography.titleSmall, color = RiskHigh)
                            }
                            Text(err.message, style = MaterialTheme.typography.bodySmall)
                            if (localRuntime.loadedModelId == null) {
                                Button(onClick = onOpenModels) { Text("Download Offline Model") }
                            }
                        }
                    }
                }
            }

            if (session.rawStreamPreview.isNotBlank()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Live Output Stream", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(session.rawStreamPreview, style = MonoCodeStyle, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            if (session.steps.isEmpty() && session.assistantReply.isBlank()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Filled.Radar,
                        title = "Ready to run offline",
                        description = if (localRuntime.loadedModelId != null) {
                            "Type a message or command below to run ${localRuntime.loadedModelName} directly on your device."
                        } else {
                            "Download an offline model first, or type a command below once ready. No API key needed."
                        },
                        actionLabel = if (localRuntime.loadedModelId == null) "Open Models" else null,
                        onAction = if (localRuntime.loadedModelId == null) onOpenModels else null,
                    )
                }
            } else if (session.steps.isNotEmpty()) {
                item {
                    Text("Action Steps (${session.steps.size})", style = MaterialTheme.typography.titleSmall)
                }
                items(session.steps, key = { "${it.index}_${it.timestampMs}" }) { step ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("#${step.index + 1} · ${step.status}", style = MaterialTheme.typography.labelMedium)
                                RiskBadge(risk = step.riskLevel)
                            }
                            Text(step.rawCommand, style = MonoCodeStyle, color = MaterialTheme.colorScheme.onSurface)
                            Text(step.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        if (isListening) {
            Text(
                text = partialTranscript.ifBlank { "Listening…" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        } else if (!voiceError.isNullOrBlank()) {
            Text(
                text = voiceError,
                style = MaterialTheme.typography.bodySmall,
                color = RiskHigh,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }

        // Direct offline voice & text command bar right inside Live Session
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = quickInput,
                onValueChange = { quickInput = it },
                placeholder = { Text("Speak or command phone...") },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("live_session_input"),
            )
            IconButton(
                onClick = {
                    if (isListening) {
                        onStopVoice()
                    } else if (permissions?.microphoneGranted == true) {
                        onStartVoice(submitVoice)
                    } else {
                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(
                        if (isListening) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                        else MaterialTheme.colorScheme.surfaceContainer
                    )
                    .testTag("live_session_mic"),
            ) {
                Icon(
                    imageVector = if (isListening) Icons.Filled.MicOff else Icons.Filled.Mic,
                    contentDescription = if (isListening) "Stop listening" else "Speak command",
                    tint = if (isListening) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
            IconButton(
                onClick = {
                    val text = quickInput.trim()
                    if (text.isNotEmpty()) {
                        onSubmitPrompt(text)
                        quickInput = ""
                    }
                },
                enabled = quickInput.isNotBlank(),
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(
                        if (quickInput.isNotBlank()) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                    .testTag("live_session_send"),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send",
                    tint = if (quickInput.isNotBlank()) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
