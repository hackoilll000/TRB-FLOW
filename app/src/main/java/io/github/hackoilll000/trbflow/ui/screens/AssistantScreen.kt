package io.github.hackoilll000.trbflow.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hackoilll000.trbflow.R
import io.github.hackoilll000.trbflow.core.model.ExecutionMode
import io.github.hackoilll000.trbflow.core.model.SessionState
import io.github.hackoilll000.trbflow.core.permissions.RestrictedPermissionHelper
import io.github.hackoilll000.trbflow.core.permissions.RestrictedPermissionType
import io.github.hackoilll000.trbflow.domain.voice.OfflineVoiceModelManager
import io.github.hackoilll000.trbflow.ui.FreefallViewModel
import io.github.hackoilll000.trbflow.ui.components.AppUpdateBanner
import io.github.hackoilll000.trbflow.ui.components.ConfirmationPromptDialog
import io.github.hackoilll000.trbflow.ui.components.PermissionSetupSheet
import io.github.hackoilll000.trbflow.ui.components.RiskBadge
import io.github.hackoilll000.trbflow.ui.components.TrbSectionCard

@Composable
fun AssistantScreen(
    viewModel: FreefallViewModel,
    onOpenPermissions: () -> Unit,
    onOpenModels: () -> Unit,
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val session by viewModel.sessionState.collectAsStateWithLifecycle()
    val voice by viewModel.voiceState.collectAsStateWithLifecycle()
    val permissions by viewModel.permissionSnapshot.collectAsStateWithLifecycle()
    val updateInfo by viewModel.updateInfo.collectAsStateWithLifecycle()
    val localRuntime by viewModel.localRuntimeState.collectAsStateWithLifecycle()
    val voicePackState by viewModel.voicePackState.collectAsStateWithLifecycle()
    val downloadedModels by viewModel.downloadedModels.collectAsStateWithLifecycle()
    val downloadState by viewModel.downloadState.collectAsStateWithLifecycle()

    var goalText by rememberSaveable { mutableStateOf("") }
    var activeSetupPermission by rememberSaveable { mutableStateOf<RestrictedPermissionType?>(null) }
    var pendingOverlayEnable by rememberSaveable { mutableStateOf(false) }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.refreshDiagnostics()
        if (granted) viewModel.toggleVoiceListening()
    }

    val bgVoiceMicLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.refreshDiagnostics()
        if (granted) viewModel.toggleBackgroundVoice(true)
    }

    activeSetupPermission?.let { targetPerm ->
        PermissionSetupSheet(
            permissionType = targetPerm,
            onDismiss = {
                activeSetupPermission = null
                pendingOverlayEnable = false
                viewModel.refreshDiagnostics()
            },
            onPermissionGranted = {
                viewModel.refreshDiagnostics()
                if (targetPerm == RestrictedPermissionType.SYSTEM_ALERT_WINDOW && pendingOverlayEnable) {
                    viewModel.toggleFloatingOverlay(true)
                }
                pendingOverlayEnable = false
            },
        )
    }

    session.pendingConfirmation?.let { req ->
        ConfirmationPromptDialog(request = req, onDecision = viewModel::confirmAction)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (updateInfo.hasUpdate) {
            item {
                AppUpdateBanner(updateInfo) { url ->
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
                }
            }
        }

        // Classic Sleek TRB Flow Precision Obsidian Hero Header + Compact Status Chips
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large),
            ) {
                Image(
                    painter = painterResource(R.drawable.img_freefall_hero),
                    contentDescription = "TRB Flow Banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.62f),
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.90f),
                                ),
                            ),
                        ),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "TRB Flow Console",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Offline Voice • ZArchiver Coder • 3D Cursor",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        ) {
                            Text(
                                text = "${permissions.readinessCount}/3 Ready",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CompactStatusChip(
                            label = if (permissions.microphoneGranted) "Mic Ready" else "Mic Needed",
                            active = permissions.microphoneGranted,
                            onClick = {
                                if (permissions.microphoneGranted) onOpenPermissions()
                                else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                        )
                        CompactStatusChip(
                            label = if (permissions.accessibilityEnabled) "Ax Active" else "Enable Ax",
                            active = permissions.accessibilityEnabled,
                            onClick = {
                                if (permissions.accessibilityEnabled) onOpenPermissions()
                                else activeSetupPermission = RestrictedPermissionType.ACCESSIBILITY
                            },
                        )
                        CompactStatusChip(
                            label = if (permissions.overlayGranted) "3D Cursor" else "Allow Overlay",
                            active = permissions.overlayGranted,
                            onClick = {
                                if (permissions.overlayGranted) onOpenPermissions()
                                else activeSetupPermission = RestrictedPermissionType.SYSTEM_ALERT_WINDOW
                            },
                        )
                        CompactStatusChip(
                            label = if (localRuntime.loadedModelId != null) "GGUF Loaded" else "Offline Router",
                            active = true,
                            onClick = onOpenModels,
                        )
                    }
                }
            }
        }

        val needsVoicePack = voicePackState.installedPackIds.isEmpty()
        val needsOfflineModel = downloadedModels.isEmpty()
        val packDownloadActive = voicePackState.isDownloading || downloadState.isDownloading
        if (needsVoicePack || needsOfflineModel || packDownloadActive) {
            item {
                val defaultVoicePack = viewModel.availableVoicePacks.firstOrNull { it.id == "vosk_en_in" }
                    ?: viewModel.availableVoicePacks.firstOrNull()
                val quickModel = viewModel.recommendedModels.firstOrNull()
                val dlPercent = (downloadState.progress * 100f).toInt().coerceIn(0, 100)
                TrbSectionCard(
                    title = "Offline Resource Packs",
                    subtitle = when {
                        downloadState.isDownloading -> "Downloading ${downloadState.activeFileName} ($dlPercent%)"
                        voicePackState.isDownloading -> voicePackState.statusText
                        else -> "Install compact on-device voice & AI packs inside the app"
                    },
                    icon = Icons.Filled.CloudDownload,
                ) {
                    if (downloadState.isDownloading) {
                        LinearProgressIndicator(
                            progress = { downloadState.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    } else if (voicePackState.isDownloading) {
                        LinearProgressIndicator(
                            progress = { voicePackState.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (needsVoicePack && defaultVoicePack != null) {
                            OutlinedButton(
                                enabled = !voicePackState.isDownloading,
                                onClick = { viewModel.downloadVoicePack(defaultVoicePack) },
                                modifier = Modifier.testTag("quick_voice_pack_button"),
                            ) {
                                Text("Voice Pack (${defaultVoicePack.sizeMb} MB)")
                            }
                        }
                        if (needsOfflineModel && quickModel != null) {
                            Button(
                                enabled = !downloadState.isDownloading,
                                onClick = { viewModel.downloadRecommendedModel(quickModel) },
                                modifier = Modifier.testTag("quick_ai_model_button"),
                            ) {
                                Text("${quickModel.title.substringBefore(" (")} (${quickModel.sizeMb} MB)")
                            }
                        }
                        OutlinedButton(onClick = onOpenModels) {
                            Text("Model Hub")
                        }
                    }
                }
            }
        }

        // Classic Command Console Card
        item {
            TrbSectionCard(
                title = "Command & Offline Voice",
                subtitle = voice.statusText,
                icon = Icons.Filled.Bolt,
                accentColor = if (voice.isListening) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
            ) {
                if (voice.isListening || voice.partialTranscript.isNotBlank()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = if (voice.partialTranscript.isNotBlank()) {
                                    "Speech: \"${voice.partialTranscript}\""
                                } else {
                                    "Listening… speak a command (auto executes cleanly)"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            if (voice.isListening) {
                                Spacer(modifier = Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                if (!voice.errorText.isNullOrBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = voice.errorText!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(onClick = onOpenModels) { Text("Voice Pack") }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = goalText,
                        onValueChange = { goalText = it },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("goal_input"),
                        placeholder = { Text("Type or speak: ZArchiver me python code likh") },
                        singleLine = false,
                        maxLines = 3,
                    )

                    val micGlow by animateColorAsState(
                        targetValue = when {
                            voice.isListening -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.primary
                        },
                        label = "micGlow",
                    )
                    Surface(
                        shape = CircleShape,
                        color = micGlow.copy(alpha = 0.16f),
                        border = BorderStroke(1.5.dp, micGlow),
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                val hasMic = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasMic) {
                                    viewModel.toggleVoiceListening()
                                } else {
                                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                            .testTag("voice_mic_fab"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (voice.isListening) Icons.Filled.MicOff else Icons.Filled.Mic,
                                contentDescription = if (voice.isListening) "Stop listening" else "Start voice command",
                                tint = micGlow,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            viewModel.submitGoal(goalText)
                            goalText = ""
                        },
                        enabled = goalText.isNotBlank(),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("run_command_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Run Command", fontWeight = FontWeight.SemiBold)
                    }

                    val isBusy = session.sessionState in setOf(
                        SessionState.OBSERVING,
                        SessionState.THINKING,
                        SessionState.EXECUTING,
                        SessionState.AWAITING_CONFIRMATION,
                        SessionState.PAUSED,
                    )
                    if (isBusy) {
                        IconButton(onClick = viewModel::togglePause) {
                            Icon(Icons.Filled.Pause, contentDescription = "Pause execution")
                        }
                        Button(
                            onClick = viewModel::emergencyStop,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("emergency_stop_button"),
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = "Emergency Stop", tint = Color.White)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        "ZArchiver me Python calculator code likh" to "ZArchiver + Code",
                        "Open Gallery and find an image of a dog" to "Gallery: Dog",
                        "Create file named plan.txt with launch checklist" to "Create File",
                        "Draw sunset" to "Draw Sunset",
                        "Research Android Jetpack Compose" to "Research",
                    ).forEach { (cmd, label) ->
                        SuggestionChip(
                            onClick = { viewModel.submitGoal(cmd) },
                            label = { Text(label) },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                val wakeCues = OfflineVoiceModelManager.parseWakeWords(settings.customWakeWordsCsv)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.RecordVoiceOver,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (settings.wakeWordEnabled) {
                            "Wake cues active: ${wakeCues.joinToString(" • ")}"
                        } else {
                            "Instant voice mode (wake cues optional: ${wakeCues.joinToString(", ")})"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Execution Mode & Background Services Card
        item {
            TrbSectionCard(title = "Execution Mode & Services", icon = Icons.Filled.Layers) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ExecutionMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.executionMode == mode,
                            onClick = { viewModel.setExecutionMode(mode) },
                            label = { Text(mode.displayName) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = settings.executionMode.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Always-On Background Voice", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Offline Vosk & notification bar control across apps",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.backgroundVoiceEnabled,
                        onCheckedChange = { enable ->
                            if (enable) {
                                val hasMic = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasMic) {
                                    viewModel.toggleBackgroundVoice(true)
                                } else {
                                    bgVoiceMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            } else {
                                viewModel.toggleBackgroundVoice(false)
                            }
                        },
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Floating Control Pill & 3D Cursor", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Draggable top pill with Mic & Emergency Stop",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.floatingOverlayEnabled,
                        onCheckedChange = { enable ->
                            if (enable && !RestrictedPermissionHelper.isOverlayPermissionGranted(context)) {
                                pendingOverlayEnable = true
                                activeSetupPermission = RestrictedPermissionType.SYSTEM_ALERT_WINDOW
                            } else {
                                viewModel.toggleFloatingOverlay(enable)
                            }
                        },
                    )
                }
            }
        }

        // Live Execution Feed
        item {
            TrbSectionCard(
                title = "Live Execution Feed",
                subtitle = session.statusBanner,
                icon = Icons.Filled.Terminal,
            ) {
                if (session.events.isEmpty()) {
                    Text(
                        "No commands executed in this session yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        items(session.events.reversed(), key = { it.id }) { ev ->
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                ev.actor,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(ev.summary, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    RiskBadge(ev.riskLevel)
                }
            }
        }
    }
}

@Composable
private fun CompactStatusChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    AssistChip(
        onClick = onClick,
        leadingIcon = {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        },
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}
