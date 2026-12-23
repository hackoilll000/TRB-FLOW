package com.example.ui.screens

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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.core.security.KeystoreSecretStore
import com.example.data.preferences.AppSettings
import com.example.platform.applications.LaunchableApp
import com.example.ui.components.SectionHeader
import com.example.ui.theme.RiskHigh

@Composable
fun PrivacySecurityScreen(
    settings: AppSettings,
    installedApps: List<LaunchableApp>,
    secretRefreshTick: Int,
    maskedSecret: (String) -> String,
    hasSecret: (String) -> Boolean,
    onSaveSecret: (String, String) -> Unit,
    onDeleteSecret: (String) -> Unit,
    onClearAllSecrets: () -> Unit,
    onToggleConfirmations: (Boolean) -> Unit,
    onToggleScreenshots: (Boolean) -> Unit,
    onToggleOfflineOnly: (Boolean) -> Unit,
    onToggleSaveHistory: (Boolean) -> Unit,
    onToggleExcludedPackage: (String) -> Unit,
    onClearLogs: () -> Unit,
    onClearHistory: () -> Unit,
) {
    var hfTokenDraft by remember { mutableStateOf("") }
    val keyItems = listOf(
        KeystoreSecretStore.KEY_OPENAI to "OpenAI API Key",
        KeystoreSecretStore.KEY_ANTHROPIC to "Anthropic API Key",
        KeystoreSecretStore.KEY_OPENROUTER to "OpenRouter API Key",
        KeystoreSecretStore.KEY_OLLAMA to "Ollama Bearer Token",
        KeystoreSecretStore.KEY_CUSTOM to "Custom Endpoint Key",
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionHeader(title = "Privacy & Security", subtitle = "Android Keystore AES-256-GCM vault & data boundary controls")
        }

        // Data transmission controls
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToggleRow("Require Safety Confirmations", "Pause on high-risk actions (credentials & payments always ask).", settings.requireConfirmations, onToggleConfirmations)
                    ToggleRow("Send Screen Captures to Planner", "Off by default. Never transmits password field values.", settings.sendScreenshotsEnabled, onToggleScreenshots)
                    ToggleRow("Offline-Only Mode", "Blocks cloud API requests; allows only LAN/self-hosted endpoints.", settings.offlineOnlyMode, onToggleOfflineOnly)
                    ToggleRow("Save Task History Locally", "Stores sanitized step metadata in Room (no screenshots).", settings.saveTaskHistory, onToggleSaveHistory)
                }
            }
        }

        // Hugging Face Access Token
        item {
            val hfPresent = remember(secretRefreshTick) { hasSecret(KeystoreSecretStore.KEY_HUGGINGFACE) }
            val hfMasked = remember(secretRefreshTick) { maskedSecret(KeystoreSecretStore.KEY_HUGGINGFACE) }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Hugging Face Access Token (for gated models)", style = MaterialTheme.typography.titleSmall)
                    }
                    OutlinedTextField(
                        value = hfTokenDraft,
                        onValueChange = { hfTokenDraft = it },
                        label = { Text(if (hfPresent) "Stored: $hfMasked" else "hf_... token") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onSaveSecret(KeystoreSecretStore.KEY_HUGGINGFACE, hfTokenDraft)
                                hfTokenDraft = ""
                            },
                            enabled = hfTokenDraft.isNotBlank(),
                        ) { Text("Save Token") }
                        if (hfPresent) {
                            OutlinedButton(onClick = { onDeleteSecret(KeystoreSecretStore.KEY_HUGGINGFACE) }) { Text("Delete") }
                        }
                    }
                }
            }
        }

        // Keystore Vault Overview
        item { Text("Stored Provider Keys", style = MaterialTheme.typography.titleMedium) }
        items(keyItems, key = { it.first }) { (keyName, label) ->
            val present = remember(secretRefreshTick) { hasSecret(keyName) }
            val masked = remember(secretRefreshTick) { maskedSecret(keyName) }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(label, style = MaterialTheme.typography.titleSmall)
                        Text(masked, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (present) {
                        IconButton(onClick = { onDeleteSecret(keyName) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete $label", tint = RiskHigh)
                        }
                    }
                }
            }
        }

        // Wipe buttons
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onClearLogs, modifier = Modifier.weight(1f)) { Text("Clear Logs") }
                OutlinedButton(onClick = onClearHistory, modifier = Modifier.weight(1f)) { Text("Wipe History") }
            }
            Button(
                onClick = onClearAllSecrets,
                colors = ButtonDefaults.buttonColors(containerColor = RiskHigh, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Text("Delete All Encrypted Keys")
            }
        }

        // Excluded Sensitive Apps
        item {
            SectionHeader(title = "Excluded Sensitive Apps", subtitle = "TRB Flow blocks automated interaction when these apps are active")
        }
        items(installedApps.take(25), key = { it.packageName }) { app ->
            val excluded = app.packageName in settings.excludedPackages
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = excluded, onCheckedChange = { onToggleExcludedPackage(app.packageName) })
                Column(modifier = Modifier.weight(1f)) {
                    Text(app.label, style = MaterialTheme.typography.bodyMedium)
                    Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
