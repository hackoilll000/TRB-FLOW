package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.model.ExecutionMode
import com.example.core.model.SessionState
import com.example.core.permissions.PermissionSnapshot
import com.example.data.preferences.AppSettings
import com.example.domain.agent.LiveSessionSnapshot
import com.example.domain.providers.LocalRuntimeState
import com.example.ui.components.SafetyConfirmationDialog
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.RiskHigh
import com.example.ui.theme.RiskLow
import java.util.Locale

@Composable
fun AssistantScreen(
    settings: AppSettings,
    session: LiveSessionSnapshot,
    permissions: PermissionSnapshot,
    localRuntime: LocalRuntimeState,
    installedModelCount: Int,
    isListening: Boolean,
    partialTranscript: String,
    voiceError: String? = null,
    onSelectMode: (ExecutionMode) -> Unit,
    onToggleTts: (Boolean) -> Unit = {},
    onRetryLoadModel: () -> Unit = {},
    onSubmitPrompt: (String) -> Unit,
    onStartVoice: ((String) -> Unit) -> Unit,
    onStopVoice: () -> Unit,
    onEmergencyStop: () -> Unit,
    onConfirmAction: (Boolean) -> Unit,
    onOpenLiveSession: () -> Unit,
    onOpenModels: () -> Unit,
    onEnableAccessibility: () -> Unit = {},
) {
    var prompt by rememberSaveable { mutableStateOf("") }

    session.pendingConfirmation?.let { req ->
        SafetyConfirmationDialog(
            request = req,
            onConfirm = { onConfirmAction(true) },
            onCancel = { onConfirmAction(false) },
        )
    }

    val submitVoiceTranscript: (String) -> Unit = { transcript ->
        val clean = transcript.trim()
        if (clean.isNotEmpty()) {
            prompt = ""
            onSubmitPrompt(clean)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            onStartVoice(submitVoiceTranscript)
        }
    }

    val isBusy = session.state in setOf(
        SessionState.THINKING,
        SessionState.PLANNING,
        SessionState.EXECUTING,
        SessionState.SPEAKING,
    ) || localRuntime.isGenerating

    val hasOfflineModel = localRuntime.loadedModelId != null || installedModelCount > 0
    val isOfflineSelected = settings.selectedProviderId == "local_offline"
    val needsModelLoadTap = isOfflineSelected && installedModelCount > 0 && localRuntime.loadedModelId == null && !localRuntime.isLoading

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Minimal active model bar + cursor shortcut
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clickable {
                        if (needsModelLoadTap) onRetryLoadModel() else onOpenModels()
                    }
                    .testTag("assistant_model_pill"),
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    when {
                        localRuntime.loadedModelId != null -> RiskLow.copy(alpha = 0.5f)
                        localRuntime.lastError != null -> RiskHigh.copy(alpha = 0.5f)
                        else -> MaterialTheme.colorScheme.outlineVariant
                    },
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when {
                        localRuntime.isLoading -> CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        localRuntime.loadedModelId != null -> Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(RiskLow)
                        )
                        localRuntime.lastError != null -> Icon(Icons.Filled.ErrorOutline, contentDescription = null, modifier = Modifier.size(15.dp), tint = RiskHigh)
                        else -> Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Text(
                        text = when {
                            localRuntime.isLoading -> "Loading model..."
                            localRuntime.loadedModelName != null -> localRuntime.loadedModelName
                            isOfflineSelected && installedModelCount == 0 -> "Download offline model"
                            isOfflineSelected && localRuntime.lastError != null -> "Load failed · Tap to retry"
                            isOfflineSelected -> "Tap to load model"
                            else -> "${settings.selectedProviderId} · ${settings.plannerModelId}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                modifier = Modifier
                    .clickable(onClick = onOpenLiveSession)
                    .testTag("assistant_open_cursor_pill"),
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.NearMe,
                        contentDescription = "Open interactive AI cursor",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = if (localRuntime.lastTokensPerSecond > 0f) {
                            "Cursor · ${String.format(Locale.US, "%.1f", localRuntime.lastTokensPerSecond)} t/s"
                        } else "Cursor",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        // Compact execution mode + voice reply row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(
                ExecutionMode.DRY_RUN to "Safe",
                ExecutionMode.GUIDE to "Guide",
                ExecutionMode.ASSISTED to "Ask & Act",
            ).forEach { (mode, label) ->
                FilterChip(
                    selected = settings.executionMode == mode,
                    onClick = { onSelectMode(mode) },
                    label = { Text(label) },
                    modifier = Modifier.testTag("mode_chip_${mode.wireName}"),
                )
            }
            FilterChip(
                selected = settings.ttsEnabled,
                onClick = { onToggleTts(!settings.ttsEnabled) },
                leadingIcon = {
                    Icon(
                        imageVector = if (settings.ttsEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                label = { Text(if (settings.ttsEnabled) "Voice On" else "Voice Off") },
                modifier = Modifier.testTag("assistant_tts_toggle"),
            )
        }

        // Main conversation / live response area
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Clear 1-tap guidance whenever Accessibility Service isn't active yet
            if (!permissions.accessibilityConnected || session.needsAccessibilityPrompt) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (session.needsAccessibilityPrompt) {
                                "Turn on Accessibility to tap & scroll"
                            } else {
                                "Enable Accessibility for full screen control"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = onEnableAccessibility,
                            modifier = Modifier.testTag("assistant_enable_accessibility_button"),
                        ) {
                            Text("Enable")
                        }
                    }
                }
            }

            // Surface offline model load errors immediately with 1-tap retry
            if (isOfflineSelected && localRuntime.lastError != null && localRuntime.loadedModelId == null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = RiskHigh.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, RiskHigh.copy(alpha = 0.4f)),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = RiskHigh, modifier = Modifier.size(18.dp))
                            Text(localRuntime.lastError, style = MaterialTheme.typography.bodySmall, color = RiskHigh)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (installedModelCount > 0) {
                                OutlinedButton(onClick = onRetryLoadModel, modifier = Modifier.testTag("assistant_retry_load_button")) {
                                    Text("Retry Load")
                                }
                            }
                            TextButton(onClick = onOpenModels) { Text("Open Models") }
                        }
                    }
                }
            }

            if (!hasOfflineModel && isOfflineSelected) {
                // Clean single call-to-action when no offline model has been downloaded yet.
                Spacer(modifier = Modifier.height(24.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            Icons.Filled.CloudDownload,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp),
                        )
                        Text("Ready for Offline AI", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Download a small model (starting at 258 MB) to run real AI directly on your phone — no API key or internet needed.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = onOpenModels,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("assistant_get_model_button"),
                        ) {
                            Text("Choose Offline Model")
                        }
                    }
                }
            } else if (session.prompt.isBlank() && session.assistantReply.isBlank() && session.lastError == null) {
                Spacer(modifier = Modifier.height(36.dp))
                Text(
                    text = "How can I help?",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                Text(
                    text = if (localRuntime.loadedModelId != null) "Running offline on your device."
                    else "Ready. Your request will auto-load your offline model.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        "Open Settings",
                        "Notifications",
                        "Scroll down",
                        "Go Home",
                        "Explain gravity simply",
                    ).forEach { suggestion ->
                        Surface(
                            modifier = Modifier.clickable {
                                prompt = ""
                                onSubmitPrompt(suggestion)
                            },
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Text(
                                text = suggestion,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            )
                        }
                    }
                }
            } else {
                // Active prompt bubble
                if (session.prompt.isNotBlank()) {
                    Surface(
                        modifier = Modifier.align(Alignment.End),
                        shape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    ) {
                        Text(
                            text = session.prompt,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }

                // Error notice
                session.lastError?.let { err ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = RiskHigh.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, RiskHigh.copy(alpha = 0.4f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = RiskHigh, modifier = Modifier.size(18.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(err.message, style = MaterialTheme.typography.bodySmall, color = RiskHigh)
                                if (
                                    err.message.contains("offline", true) ||
                                    err.message.contains("model", true) ||
                                    err.message.contains("empty", true) ||
                                    err.message.contains("load", true) ||
                                    err.message.contains("gguf", true)
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (installedModelCount > 0) {
                                            OutlinedButton(onClick = onRetryLoadModel) { Text("Retry Load") }
                                        }
                                        TextButton(onClick = onOpenModels) { Text("Open Models") }
                                    }
                                }
                            }
                        }
                    }
                }

                // Streaming real AI answer
                if (isBusy || session.assistantReply.isNotBlank()) {
                    val hasDryRunStep = settings.executionMode == ExecutionMode.DRY_RUN &&
                        session.steps.any { it.status == "Dry-run" }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (isBusy) {
                                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = RiskLow, modifier = Modifier.size(14.dp))
                                    }
                                    Text(
                                        text = if (isBusy) {
                                            if (localRuntime.isLoading) "Loading model..." else "Generating offline..."
                                        } else session.activeProviderLabel.ifBlank { "Reply" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (session.steps.isNotEmpty() || session.rawStreamPreview.isNotBlank()) {
                                    TextButton(onClick = onOpenLiveSession) {
                                        Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(if (session.steps.isNotEmpty()) "${session.steps.size} steps" else "Details")
                                    }
                                }
                            }
                            Text(
                                text = session.assistantReply.ifBlank { session.reasoningSummary.ifBlank { "Thinking..." } },
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (hasDryRunStep) {
                                OutlinedButton(
                                    onClick = { onSelectMode(ExecutionMode.ASSISTED) },
                                    modifier = Modifier.testTag("switch_to_assisted_button"),
                                ) {
                                    Text("Switch to Ask & Act")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Voice status or error line
        if (isListening) {
            Text(
                text = partialTranscript.ifBlank { "Listening..." },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        } else if (!voiceError.isNullOrBlank()) {
            Text(
                text = voiceError,
                style = MaterialTheme.typography.bodySmall,
                color = RiskHigh,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        // Minimal bottom composer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                placeholder = { Text("Ask or command...") },
                maxLines = 4,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("assistant_prompt_input"),
            )

            IconButton(
                onClick = {
                    if (isListening) {
                        onStopVoice()
                    } else if (permissions.microphoneGranted) {
                        onStartVoice(submitVoiceTranscript)
                    } else {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(
                        if (isListening) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                        else MaterialTheme.colorScheme.surfaceContainer
                    )
                    .testTag("voice_ptt_button"),
            ) {
                Icon(
                    imageVector = if (isListening) Icons.Filled.MicOff else Icons.Filled.Mic,
                    contentDescription = if (isListening) "Stop listening" else "Speak",
                    tint = if (isListening) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }

            if (isBusy) {
                IconButton(
                    onClick = onEmergencyStop,
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(RiskHigh)
                        .testTag("assistant_stop_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Stop,
                        contentDescription = "Stop",
                        tint = MaterialTheme.colorScheme.onError,
                    )
                }
            } else {
                IconButton(
                    onClick = {
                        val text = prompt.trim()
                        if (text.isNotEmpty()) {
                            onSubmitPrompt(text)
                            prompt = ""
                        }
                    },
                    enabled = prompt.isNotBlank(),
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(
                            if (prompt.isNotBlank()) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                        .testTag("assistant_run_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send",
                        tint = if (prompt.isNotBlank()) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
