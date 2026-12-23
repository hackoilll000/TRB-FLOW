package com.example.ui.components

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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.huggingface.ModelDownloadManager
import com.example.domain.voice.OfflineVoiceModelManager
import com.example.domain.voice.OfflineVoicePack
import com.example.domain.voice.VoicePackState
import com.example.domain.voice.VoicePackStatus
import com.example.platform.overlay.CursorStylePack
import com.example.ui.theme.RiskHigh
import com.example.ui.theme.RiskLow
import com.example.ui.theme.RiskMedium

/**
 * One-click downloader and background toggle card for the offline Vosk voice-to-text
 * control module plus TRB Flow 3D AI cursor style packs & customizable wake words.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OfflineVoiceAndStyleCard(
    voicePackStates: Map<String, VoicePackState>,
    activeVoicePackId: String,
    bgVoiceEnabled: Boolean,
    bgVoiceRunning: Boolean,
    bgVoicePaused: Boolean,
    bgVoiceTranscript: String,
    bgVoiceStatus: String,
    bgVoiceError: String?,
    micGranted: Boolean,
    requireWakeWord: Boolean,
    wakeWords: List<String>,
    selectedCursorStyleId: String,
    onDownloadVoicePack: (OfflineVoicePack) -> Unit,
    onCancelVoicePack: (String) -> Unit,
    onDeleteVoicePack: (String) -> Unit,
    onSelectVoicePack: (String) -> Unit,
    onToggleBgVoice: (Boolean) -> Unit,
    onToggleBgVoicePause: () -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onAddWakeWord: (String) -> Unit,
    onRemoveWakeWord: (String) -> Unit,
    onResetWakeWords: () -> Unit,
    onSelectCursorStyle: (String) -> Unit,
    onPreviewCursor: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var wakeWordDraft by rememberSaveable { mutableStateOf("") }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) onToggleBgVoice(true)
    }

    val hasAnyReadyPack = voicePackStates.values.any { it.status == VoicePackStatus.READY }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("offline_voice_pack_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = if (bgVoiceRunning) 1.5.dp else 1.dp,
            color = if (bgVoiceRunning) RiskLow.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = if (bgVoiceRunning) Icons.Filled.GraphicEq else Icons.Filled.Mic,
                        contentDescription = null,
                        tint = if (bgVoiceRunning) RiskLow else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text("Offline Voice Control Pack", style = MaterialTheme.typography.titleMedium)
                }
                when {
                    bgVoiceRunning && bgVoicePaused -> StatusBadge("PAUSED", RiskMedium)
                    bgVoiceRunning -> StatusBadge("LISTENING", RiskLow, Icons.Filled.CheckCircle)
                    hasAnyReadyPack -> StatusBadge("READY", MaterialTheme.colorScheme.primary)
                    else -> StatusBadge("OFFLINE", MaterialTheme.colorScheme.secondary)
                }
            }

            Text(
                text = "Download a lightweight offline speech-to-text module once so TRB Flow can hear commands in the background across any app without opening TRB Flow or using the internet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Live background transcript / status line
            if (bgVoiceRunning || !bgVoiceError.isNullOrBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = if (!bgVoiceError.isNullOrBlank()) RiskHigh.copy(alpha = 0.1f)
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = when {
                                !bgVoiceError.isNullOrBlank() -> bgVoiceError
                                bgVoiceTranscript.isNotBlank() -> "Heard: \"$bgVoiceTranscript\""
                                else -> bgVoiceStatus
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (!bgVoiceError.isNullOrBlank()) RiskHigh else MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (bgVoiceRunning) {
                            IconButton(
                                onClick = onToggleBgVoicePause,
                                modifier = Modifier.testTag("bg_voice_pause_resume"),
                            ) {
                                Icon(
                                    imageVector = if (bgVoicePaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                    contentDescription = if (bgVoicePaused) "Resume listening" else "Pause listening",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            // One-click downloadable Vosk speech packs
            OfflineVoiceModelManager.CATALOG.forEach { pack ->
                val state = voicePackStates[pack.id] ?: VoicePackState(pack.id)
                val isSelected = activeVoicePackId == pack.id && state.status == VoicePackStatus.READY
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        width = if (isSelected) 1.2.dp else 0.8.dp,
                        color = if (isSelected) RiskLow.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pack.displayName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${pack.sizeLabel} · ${pack.badge}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            when (state.status) {
                                VoicePackStatus.READY -> {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (isSelected) {
                                            StatusBadge("ACTIVE", RiskLow, Icons.Filled.CheckCircle)
                                        } else {
                                            OutlinedButton(onClick = { onSelectVoicePack(pack.id) }) {
                                                Text("Use")
                                            }
                                        }
                                        IconButton(onClick = { onDeleteVoicePack(pack.id) }) {
                                            Icon(
                                                Icons.Filled.Delete,
                                                contentDescription = "Delete ${pack.displayName}",
                                                tint = RiskHigh,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                                VoicePackStatus.DOWNLOADING, VoicePackStatus.EXTRACTING -> {
                                    TextButton(onClick = { onCancelVoicePack(pack.id) }) {
                                        Text("Cancel")
                                    }
                                }
                                else -> {
                                    Button(
                                        onClick = { onDownloadVoicePack(pack) },
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("download_voice_pack_${pack.id}"),
                                    ) {
                                        Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (state.status == VoicePackStatus.FAILED) "Retry" else "Download")
                                    }
                                }
                            }
                        }

                        if (state.status == VoicePackStatus.DOWNLOADING || state.status == VoicePackStatus.EXTRACTING) {
                            LinearProgressIndicator(
                                progress = { state.progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = buildString {
                                    append("${(state.progress * 100).toInt()}% · ")
                                    if (state.totalBytes > 0L && state.status == VoicePackStatus.DOWNLOADING) {
                                        append("${ModelDownloadManager.formatSize(state.bytesDownloaded)} / ${ModelDownloadManager.formatSize(state.totalBytes)} · ")
                                    }
                                    append(state.message)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else if (state.status == VoicePackStatus.FAILED && state.message.isNotBlank()) {
                            Text(state.message, style = MaterialTheme.typography.labelSmall, color = RiskHigh)
                        }
                    }
                }
            }

            // Always-on background listening & wake-word toggles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Always-on background voice", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        if (hasAnyReadyPack) "Stays listening offline even when TRB Flow is closed"
                        else "Download one voice pack above to turn on",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = bgVoiceRunning || bgVoiceEnabled,
                    enabled = hasAnyReadyPack,
                    onCheckedChange = { enable ->
                        if (enable && !micGranted) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            onToggleBgVoice(enable)
                        }
                    },
                    modifier = Modifier.testTag("bg_voice_toggle"),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Require wake word (${wakeWords.joinToString(", ")})",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Off = direct commands execute immediately",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = requireWakeWord,
                    onCheckedChange = onToggleWakeWord,
                    modifier = Modifier.testTag("wake_word_toggle"),
                )
            }

            // Customizable multi-wake-word manager (defaults: fire, ops, trb, teddy)
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Custom Wake Words (${wakeWords.size})",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        TextButton(
                            onClick = onResetWakeWords,
                            modifier = Modifier.testTag("reset_wake_words_button"),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reset")
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        wakeWords.forEach { word ->
                            InputChip(
                                selected = true,
                                onClick = { onRemoveWakeWord(word) },
                                label = { Text(word) },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Remove wake word $word",
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                modifier = Modifier.testTag("wake_word_chip_$word"),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = wakeWordDraft,
                            onValueChange = { wakeWordDraft = it },
                            placeholder = { Text("Add wake word (e.g. fire, ops, trb, teddy)") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("custom_wake_word_input"),
                        )
                        Button(
                            onClick = {
                                if (wakeWordDraft.isNotBlank()) {
                                    onAddWakeWord(wakeWordDraft)
                                    wakeWordDraft = ""
                                }
                            },
                            enabled = wakeWordDraft.trim().length >= 2,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("add_wake_word_button"),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Add wake word", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            // TRB Flow 3D Cursor Style Pack Picker (100% bundled & offline)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.NearMe, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text("3D Cursor Style", style = MaterialTheme.typography.titleSmall)
                }
                TextButton(onClick = onPreviewCursor) {
                    Text("Test Cursor")
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CursorStylePack.entries.forEach { pack ->
                    val selected = selectedCursorStyleId == pack.id
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectCursorStyle(pack.id) },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(Color(pack.primaryColor))
                            )
                        },
                        label = { Text(pack.displayName) },
                        modifier = Modifier.testTag("cursor_style_${pack.id}"),
                    )
                }
            }

            Text(
                text = "Offline STT: Alpha Cephei Vosk (Apache 2.0) · Original TRB Flow 3D vector cursor graphics run 100% natively offline.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
