package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.preferences.AppSettings
import com.example.platform.audio.VoiceController
import com.example.ui.components.SectionHeader
import com.example.ui.theme.ThemePreference

import com.example.BuildConfig
import com.example.domain.remote.RemoteControlUiState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onSetTheme: (ThemePreference) -> Unit,
    onSetLanguages: (String, String, String) -> Unit,
    onSetTts: (Boolean, Float, Float) -> Unit,
    onTestSpeak: () -> Unit,
    onSetCaptureTuning: (Int, Int, Int) -> Unit,
    onSetLocalCtx: (Int) -> Unit,
    onSetOverlay: (Boolean) -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onReopenOnboarding: () -> Unit,
    remotePolicyState: RemoteControlUiState = RemoteControlUiState(),
    onCheckRemotePolicy: () -> Unit = {},
    onSaveRemoteEndpoint: (String) -> Unit = {},
    onOpenBetaDisclaimer: () -> Unit = {},
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionHeader(title = "Settings", subtitle = "Theme, languages, voice output, capture & performance")
        }

        // Theme
        item {
            SettingsCard("Appearance") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemePreference.entries.forEach { pref ->
                        FilterChip(
                            selected = settings.themePreference == pref,
                            onClick = { onSetTheme(pref) },
                            label = { Text(pref.label) },
                        )
                    }
                }
            }
        }

        // Languages (independent recognition / planner / response)
        item {
            SettingsCard("Languages (English / Hindi / Bengali)") {
                Text("Speech Recognition", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    VoiceController.SUPPORTED_LANGUAGES.forEach { (tag, label) ->
                        FilterChip(
                            selected = settings.recognitionLanguageTag == tag,
                            onClick = { onSetLanguages(tag, settings.plannerLanguage, settings.responseLanguage) },
                            label = { Text(label) },
                        )
                    }
                }
                Text("Planner Language", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("English", "Hindi", "Bengali").forEach { lang ->
                        FilterChip(
                            selected = settings.plannerLanguage == lang,
                            onClick = { onSetLanguages(settings.recognitionLanguageTag, lang, settings.responseLanguage) },
                            label = { Text(lang) },
                        )
                    }
                }
                Text("Response Language", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("English", "Hindi", "Bengali").forEach { lang ->
                        FilterChip(
                            selected = settings.responseLanguage == lang,
                            onClick = { onSetLanguages(settings.recognitionLanguageTag, settings.plannerLanguage, lang) },
                            label = { Text(lang) },
                        )
                    }
                }
            }
        }

        // Voice Output (TTS)
        item {
            SettingsCard("Spoken Responses (Android TTS)") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Speak assistant replies", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = settings.ttsEnabled,
                        onCheckedChange = { onSetTts(it, settings.ttsSpeed, settings.ttsVolume) },
                    )
                }
                Text("Speed: ${"%.1f".format(settings.ttsSpeed)}x", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = settings.ttsSpeed,
                    onValueChange = { onSetTts(settings.ttsEnabled, it, settings.ttsVolume) },
                    valueRange = 0.6f..1.8f,
                )
                Text("Volume: ${(settings.ttsVolume * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = settings.ttsVolume,
                    onValueChange = { onSetTts(settings.ttsEnabled, settings.ttsSpeed, it) },
                    valueRange = 0.2f..1.0f,
                )
                OutlinedButton(onClick = onTestSpeak) { Text("Test Voice Output") }
            }
        }

        // Screen Capture & Performance Tuning
        item {
            SettingsCard("Capture & Memory Limits (6 GB Target)") {
                Text("JPEG Quality: ${settings.captureQualityPercent}%", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = settings.captureQualityPercent.toFloat(),
                    onValueChange = { onSetCaptureTuning(it.toInt(), settings.captureMaxWidthPx, settings.captureMinIntervalMs) },
                    valueRange = 25f..95f,
                )
                Text("Max Frame Width: ${settings.captureMaxWidthPx} px", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = settings.captureMaxWidthPx.toFloat(),
                    onValueChange = { onSetCaptureTuning(settings.captureQualityPercent, it.toInt(), settings.captureMinIntervalMs) },
                    valueRange = 360f..1280f,
                )
                Text("Min Frame Interval: ${settings.captureMinIntervalMs} ms", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = settings.captureMinIntervalMs.toFloat(),
                    onValueChange = { onSetCaptureTuning(settings.captureQualityPercent, settings.captureMaxWidthPx, it.toInt()) },
                    valueRange = 500f..5000f,
                )
                Text("Local Context Length: ${settings.localContextLength} tokens", style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1024, 2048, 4096).forEach { ctx ->
                        FilterChip(
                            selected = settings.localContextLength == ctx,
                            onClick = { onSetLocalCtx(ctx) },
                            label = { Text("$ctx") },
                        )
                    }
                }
            }
        }

        // Floating Overlay
        item {
            SettingsCard("Floating Assistant Control") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Enable floating quick-stop pill", style = MaterialTheme.typography.bodyMedium)
                        Text("Requires overlay permission in Android Settings.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = settings.floatingOverlayEnabled, onCheckedChange = onSetOverlay)
                }
            }
        }

        // Updates & Remote Policy (future-ready HTTPS JSON control)
        item {
            var endpointDraft by remember(remotePolicyState.configuredUrl) {
                mutableStateOf(remotePolicyState.configuredUrl)
            }
            SettingsCard("Updates & Beta Policy (v${BuildConfig.VERSION_NAME})") {
                Text(
                    text = remotePolicyState.lastStatusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = endpointDraft,
                    onValueChange = { endpointDraft = it },
                    label = { Text("Remote policy HTTPS URL (optional)") },
                    placeholder = { Text("https://.../remote_config.json") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { onSaveRemoteEndpoint(endpointDraft) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Save URL") }
                    Button(
                        onClick = onCheckRemotePolicy,
                        enabled = !remotePolicyState.isChecking,
                        modifier = Modifier.weight(1f),
                    ) { Text(if (remotePolicyState.isChecking) "Checking…" else "Check Now") }
                }
                OutlinedButton(
                    onClick = onOpenBetaDisclaimer,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("View Beta Disclaimer & Terms") }
            }
        }

        // Shortcuts to sub-screens
        item {
            SettingsCard("System & Support") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onOpenPermissions, modifier = Modifier.weight(1f)) { Text("Permissions") }
                    OutlinedButton(onClick = onOpenPrivacy, modifier = Modifier.weight(1f)) { Text("Privacy") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onOpenDiagnostics, modifier = Modifier.weight(1f)) { Text("Diagnostics") }
                    Button(onClick = onReopenOnboarding, modifier = Modifier.weight(1f)) { Text("Intro Guide") }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}
