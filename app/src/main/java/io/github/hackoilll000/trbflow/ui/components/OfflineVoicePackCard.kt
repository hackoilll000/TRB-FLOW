package io.github.hackoilll000.trbflow.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.hackoilll000.trbflow.domain.voice.OfflineVoicePackSpec
import io.github.hackoilll000.trbflow.domain.voice.OfflineVoicePackState

@Composable
fun OfflineVoicePackCard(
    packs: List<OfflineVoicePackSpec>,
    state: OfflineVoicePackState,
    onDownload: (OfflineVoicePackSpec) -> Unit,
    onSelect: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    TrbSectionCard(
        title = "Offline Vosk Voice Packs",
        subtitle = "Download once inside app for 100% offline Hinglish, Hindi & English voice-to-action.",
        icon = Icons.Filled.RecordVoiceOver,
    ) {
        Text(
            text = state.statusText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!state.errorText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(state.errorText, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        if (state.isDownloading) {
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { state.progress },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            packs.forEach { pack ->
                val isInstalled = pack.id in state.installedPackIds
                val isActive = state.activePackId == pack.id
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(pack.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${pack.languageLabel} • ${pack.sizeMb} MB",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        when {
                            isActive -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = "Active pack",
                                        tint = MaterialTheme.colorScheme.tertiary,
                                    )
                                    IconButton(onClick = { onDelete(pack.id) }) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Remove voice pack")
                                    }
                                }
                            }
                            isInstalled -> {
                                OutlinedButton(onClick = { onSelect(pack.id) }) {
                                    Text("Use")
                                }
                            }
                            else -> {
                                Button(
                                    onClick = { onDownload(pack) },
                                    enabled = !state.isDownloading,
                                ) {
                                    Icon(Icons.Filled.CloudDownload, contentDescription = null)
                                    Text(" Get")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
