package io.github.hackoilll000.trbflow.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hackoilll000.trbflow.ui.FreefallViewModel
import io.github.hackoilll000.trbflow.ui.components.TrbSectionCard

@Composable
fun SettingsScreen(viewModel: FreefallViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var wakeWordsDraft by remember(settings.customWakeWordsCsv) { mutableStateOf(settings.customWakeWordsCsv) }
    var selectedProviderId by remember(settings.selectedProviderId) { mutableStateOf(settings.selectedProviderId) }
    var modelNameDraft by remember(settings.selectedModelName) { mutableStateOf(settings.selectedModelName) }
    var apiKeyDraft by remember { mutableStateOf("") }
    var endpointDraft by remember(selectedProviderId) {
        mutableStateOf(
            when (selectedProviderId) {
                "openai" -> settings.openaiBaseUrl
                "openrouter" -> settings.openrouterBaseUrl
                "anthropic" -> settings.anthropicBaseUrl
                "ollama" -> settings.ollamaEndpointUrl
                "lmstudio" -> settings.lmStudioEndpointUrl
                "vllm" -> settings.vllmEndpointUrl
                "custom" -> settings.customEndpointUrl
                else -> ""
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            TrbSectionCard(
                title = "Voice & Wake-Word Engine",
                subtitle = "Disable wake-word requirement for instant commands, or require \"fire / ops / trb / teddy\".",
                icon = Icons.Filled.RecordVoiceOver,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Require Wake Word", style = MaterialTheme.typography.titleMedium)
                    Switch(
                        checked = settings.wakeWordEnabled,
                        onCheckedChange = { viewModel.setWakeWordConfig(it, wakeWordsDraft) },
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = wakeWordsDraft,
                    onValueChange = { wakeWordsDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Wake words (comma separated)") },
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Spoken TTS Feedback", style = MaterialTheme.typography.titleMedium)
                    Switch(
                        checked = settings.spokenFeedbackEnabled,
                        onCheckedChange = { viewModel.setVoiceSettings(settings.voiceLanguageTag, it) },
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(onClick = { viewModel.setWakeWordConfig(settings.wakeWordEnabled, wakeWordsDraft) }) {
                    Text("Save Voice Config")
                }
            }
        }

        item {
            TrbSectionCard(
                title = "AI Provider & Encrypted Keys",
                subtitle = "API keys are stored exclusively inside Android Keystore EncryptedSharedPreferences.",
                icon = Icons.Filled.Key,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    viewModel.providers.forEach { p ->
                        FilterChip(
                            selected = selectedProviderId == p.descriptor.id,
                            onClick = {
                                selectedProviderId = p.descriptor.id
                                modelNameDraft = p.descriptor.defaultModel
                                viewModel.setProvider(p.descriptor.id, p.descriptor.defaultModel)
                            },
                            label = { Text("${p.descriptor.displayName} (${if (p.descriptor.capabilities.isOffline) "Offline" else "Cloud"})") },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = modelNameDraft,
                    onValueChange = { modelNameDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Model ID / Filename") },
                )
                if (selectedProviderId !in setOf("local_offline", "gemini_firebase_notice")) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = endpointDraft,
                        onValueChange = { endpointDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("HTTPS / Localhost Endpoint") },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = PasswordVisualTransformation(),
                        label = {
                            val saved = viewModel.hasApiKey(selectedProviderId)
                            Text(if (saved) "API Key (saved — enter new to replace)" else "API Key")
                        },
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(onClick = {
                    viewModel.setProvider(selectedProviderId, modelNameDraft)
                    if (endpointDraft.isNotBlank()) viewModel.setProviderEndpoint(selectedProviderId, endpointDraft)
                    if (apiKeyDraft.isNotBlank()) {
                        viewModel.saveApiKey(selectedProviderId, apiKeyDraft)
                        apiKeyDraft = ""
                    }
                }) {
                    Text("Save Provider Settings")
                }
            }
        }

        item {
            TrbSectionCard(title = "Safety Guardrails", icon = Icons.Filled.Shield) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Confirm Before Sensitive Actions", style = MaterialTheme.typography.titleMedium)
                        Text("Pauses payments, sends, or destructive prompts", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.actionConfirmBeforeSensitives,
                        onCheckedChange = {
                            viewModel.setSafetyPreferences(settings.localContextLength, settings.maxStepsPerTask, it)
                        },
                    )
                }
            }
        }
    }
}
