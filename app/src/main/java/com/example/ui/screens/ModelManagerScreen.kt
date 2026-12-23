package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.database.DownloadedModelEntity
import com.example.core.diagnostics.DeviceHardwareSnapshot
import com.example.data.preferences.AppSettings
import com.example.domain.huggingface.DownloadStatus
import com.example.domain.huggingface.DownloadTaskState
import com.example.domain.huggingface.GgufInspector
import com.example.domain.huggingface.HfGgufFile
import com.example.domain.huggingface.HfModelSummary
import com.example.domain.huggingface.ModelDownloadManager
import com.example.domain.huggingface.RecommendedOfflineModel
import com.example.domain.huggingface.RecommendedOfflineModels
import com.example.domain.providers.LocalRuntimeState
import com.example.domain.providers.ProviderDescriptor
import com.example.domain.providers.ProviderStatus
import com.example.ui.HfBrowserState
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.RiskHigh
import com.example.ui.theme.RiskLow
import com.example.ui.theme.RiskMedium
import java.util.Locale

@Composable
fun ModelManagerScreen(
    settings: AppSettings,
    providers: List<ProviderDescriptor>,
    providerStatuses: Map<String, ProviderStatus>,
    testingProviderId: String?,
    secretRefreshTick: Int,
    hardware: DeviceHardwareSnapshot,
    hfState: HfBrowserState,
    downloads: Map<String, DownloadTaskState>,
    installedModels: List<DownloadedModelEntity>,
    localRuntime: LocalRuntimeState,
    maskedSecret: (String) -> String,
    hasSecret: (String) -> Boolean,
    onSelectProvider: (String, String?) -> Unit,
    onUpdateEndpoint: (String, String) -> Unit,
    onSaveSecret: (String, String) -> Unit,
    onTestProvider: (String) -> Unit,
    onHfQueryChange: (String) -> Unit,
    onHfSearch: () -> Unit,
    onHfOpenDetail: (HfModelSummary) -> Unit,
    onHfDismissDetail: () -> Unit,
    onDownloadGguf: (HfModelSummary, HfGgufFile) -> Unit,
    onPauseDownload: (String) -> Unit,
    onCancelDownload: (HfModelSummary, HfGgufFile) -> Unit,
    onLoadLocalModel: (DownloadedModelEntity) -> Unit,
    onUnloadLocalModel: () -> Unit,
    onDeleteLocalModel: (DownloadedModelEntity) -> Unit,
    hfProbeResult: Pair<Boolean, String>? = null,
    isProbingHf: Boolean = false,
    onTestHfConnection: () -> Unit = {},
    quickTestReply: String? = null,
    quickTestError: String? = null,
    isQuickTesting: Boolean = false,
    onQuickTestOfflineAi: () -> Unit = {},
    voicePackStates: Map<String, com.example.domain.voice.VoicePackState> = emptyMap(),
    bgVoiceRunning: Boolean = false,
    bgVoicePaused: Boolean = false,
    bgVoiceTranscript: String = "",
    bgVoiceStatus: String = "",
    bgVoiceError: String? = null,
    micGranted: Boolean = false,
    onDownloadVoicePack: (com.example.domain.voice.OfflineVoicePack) -> Unit = {},
    onCancelVoicePack: (String) -> Unit = {},
    onDeleteVoicePack: (String) -> Unit = {},
    onSelectVoicePack: (String) -> Unit = {},
    onToggleBgVoice: (Boolean) -> Unit = {},
    onToggleBgVoicePause: () -> Unit = {},
    onToggleWakeWord: (Boolean) -> Unit = {},
    onAddWakeWord: (String) -> Unit = {},
    onRemoveWakeWord: (String) -> Unit = {},
    onResetWakeWords: () -> Unit = {},
    onSelectCursorStyle: (String) -> Unit = {},
    onPreviewCursor: () -> Unit = {},
) {
    var showCloudProviders by rememberSaveable { mutableStateOf(false) }

    // Clean Hugging Face detail dialog: standalone single-file models + grouped split-shard notice
    if (hfState.isDetailLoading || hfState.selectedDetail != null || hfState.detailError != null) {
        AlertDialog(
            onDismissRequest = onHfDismissDetail,
            title = { Text(hfState.selectedDetail?.summary?.modelName ?: "Model Files", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    when {
                        hfState.isDetailLoading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Checking model files...")
                        }
                        hfState.detailError != null -> Text(hfState.detailError, color = RiskHigh, style = MaterialTheme.typography.bodySmall)
                        hfState.selectedDetail != null -> {
                            val detail = hfState.selectedDetail
                            Text(
                                "${detail.summary.license} · ${hardware.freeStorageMb} MB free storage",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            if (detail.ggufFiles.isNotEmpty()) {
                                detail.ggufFiles.take(8).forEach { file ->
                                    val dlId = "${detail.summary.repoId}::${file.fileName}"
                                    val dl = downloads[dlId]
                                    val (compat, note) = GgufInspector.evaluateCompatibility(
                                        fileSizeBytes = file.sizeBytes,
                                        totalRamMb = hardware.totalRamMb,
                                        freeStorageMb = hardware.freeStorageMb,
                                        isArm64 = true,
                                        fileName = file.fileName,
                                    )
                                    val isInstalled = installedModels.any { it.id == dlId }
                                    val isActive = localRuntime.loadedModelId == dlId

                                    Surface(
                                        shape = MaterialTheme.shapes.medium,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(file.fileName.substringAfterLast('/'), style = MonoCodeStyle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                "${formatBytes(file.sizeBytes)} · ${file.quantization}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (compat) RiskLow else RiskMedium,
                                            )
                                            if (!compat) {
                                                Text(note, style = MaterialTheme.typography.bodySmall, color = RiskMedium)
                                            }
                                            DownloadOrApplyControl(
                                                dl = dl,
                                                isInstalled = isInstalled,
                                                isActive = isActive,
                                                enabled = !detail.summary.gated || hasSecret("token_huggingface"),
                                                onStartOrResume = { onDownloadGguf(detail.summary, file) },
                                                onPause = { onPauseDownload(dlId) },
                                                onCancel = { onCancelDownload(detail.summary, file) },
                                                onActivate = {
                                                    installedModels.firstOrNull { it.id == dlId }?.let(onLoadLocalModel)
                                                },
                                            )
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    "No standalone single-file GGUF found in this repository.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = RiskMedium,
                                )
                            }

                            // Grouped multi-part split models notice (never shown as broken separate parts!)
                            if (detail.splitGroups.isNotEmpty()) {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = RiskMedium.copy(alpha = 0.1f),
                                    border = BorderStroke(1.dp, RiskMedium.copy(alpha = 0.35f)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.Info, contentDescription = null, tint = RiskMedium, modifier = Modifier.size(16.dp))
                                            Text(
                                                "Split models hidden (${detail.splitGroups.size})",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = RiskMedium,
                                            )
                                        }
                                        Text(
                                            "Multi-part shards are merged into one entry below and require a desktop engine. Use a single-file model above for mobile offline AI.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        detail.splitGroups.take(4).forEach { grp ->
                                            Text(
                                                "• ${grp.groupName} (${grp.partCount} parts · ${formatBytes(grp.totalSizeBytes)} total)",
                                                style = MonoCodeStyle,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }

                            if (detail.hiddenAuxiliaryCount > 0) {
                                Text(
                                    "${detail.hiddenAuxiliaryCount} LoRA/adapter file(s) hidden (not standalone models).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onHfDismissDetail) { Text("Close") }
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Active Offline Engine Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    if (localRuntime.loadedModelId != null) RiskLow.copy(alpha = 0.5f)
                    else MaterialTheme.colorScheme.outlineVariant,
                ),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.Memory,
                                contentDescription = null,
                                tint = if (localRuntime.loadedModelId != null) RiskLow else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text("Offline AI Engine", style = MaterialTheme.typography.titleMedium)
                        }
                        if (localRuntime.isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else if (localRuntime.loadedModelId != null) {
                            StatusBadge("ACTIVE", RiskLow, Icons.Filled.CheckCircle)
                        }
                    }
                    Text(
                        text = localRuntime.loadedModelName ?: "Pick a model below to download & auto-activate.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (localRuntime.loadedModelId != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = buildString {
                            append("${hardware.totalRamMb} MB RAM · ${hardware.freeStorageMb} MB free")
                            if (localRuntime.lastTokensPerSecond > 0f) {
                                append(" · ${String.format(Locale.US, "%.1f", localRuntime.lastTokensPerSecond)} tok/s")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    localRuntime.lastError?.let { err ->
                        SelectionContainer {
                            Text(err, style = MaterialTheme.typography.bodySmall, color = RiskHigh)
                        }
                    }
                    if (!quickTestError.isNullOrBlank()) {
                        SelectionContainer {
                            Text(quickTestError, style = MaterialTheme.typography.bodySmall, color = RiskHigh)
                        }
                    } else if (!quickTestReply.isNullOrBlank()) {
                        Text(
                            text = "AI reply: $quickTestReply",
                            style = MaterialTheme.typography.bodySmall,
                            color = RiskLow,
                        )
                    }
                    if (localRuntime.loadedModelId != null) {
                        Row(
                            modifier = Modifier.align(Alignment.End),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = onQuickTestOfflineAi,
                                enabled = !isQuickTesting && !localRuntime.isLoading,
                                modifier = Modifier.testTag("offline_ai_quick_test_button"),
                            ) {
                                if (isQuickTesting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Testing...")
                                } else {
                                    Text("Test AI")
                                }
                            }
                            OutlinedButton(onClick = onUnloadLocalModel) {
                                Text("Unload")
                            }
                        }
                    }
                }
            }
        }

        // One-click Offline Voice Control Pack & 3D Cursor Style Pack
        item {
            com.example.ui.components.OfflineVoiceAndStyleCard(
                voicePackStates = voicePackStates,
                activeVoicePackId = settings.activeVoicePackId,
                bgVoiceEnabled = settings.backgroundVoiceEnabled,
                bgVoiceRunning = bgVoiceRunning,
                bgVoicePaused = bgVoicePaused,
                bgVoiceTranscript = bgVoiceTranscript,
                bgVoiceStatus = bgVoiceStatus,
                bgVoiceError = bgVoiceError,
                micGranted = micGranted,
                requireWakeWord = settings.requireWakeWord,
                wakeWords = settings.wakeWords,
                selectedCursorStyleId = settings.cursorStylePack,
                onDownloadVoicePack = onDownloadVoicePack,
                onCancelVoicePack = onCancelVoicePack,
                onDeleteVoicePack = onDeleteVoicePack,
                onSelectVoicePack = onSelectVoicePack,
                onToggleBgVoice = onToggleBgVoice,
                onToggleBgVoicePause = onToggleBgVoicePause,
                onToggleWakeWord = onToggleWakeWord,
                onAddWakeWord = onAddWakeWord,
                onRemoveWakeWord = onRemoveWakeWord,
                onResetWakeWords = onResetWakeWords,
                onSelectCursorStyle = onSelectCursorStyle,
                onPreviewCursor = onPreviewCursor,
            )
        }

        // Download readiness & live Hugging Face connection probe
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                Icons.Filled.NetworkCheck,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Column {
                                Text("Private App Storage · Direct HF Download", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    if (hardware.freeStorageMb > 0L) "Free: ${hardware.freeStorageMb} MB · No storage/APK permission needed"
                                    else "No broad storage or 'Install unknown apps' permission needed",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = onTestHfConnection,
                            enabled = !isProbingHf,
                            modifier = Modifier.testTag("hf_test_connection_button"),
                        ) {
                            if (isProbingHf) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Test")
                            }
                        }
                    }
                    hfProbeResult?.let { (ok, msg) ->
                        SelectionContainer {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (ok) RiskLow else RiskHigh,
                            )
                        }
                    }
                }
            }
        }

        // Installed Models (1-tap Use Offline / Active)
        if (installedModels.isNotEmpty()) {
            item {
                Text("Installed (${installedModels.size})", style = MaterialTheme.typography.titleSmall)
            }
            items(installedModels, key = { it.id }) { m ->
                val isActive = localRuntime.loadedModelId == m.id
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        width = if (isActive) 1.5.dp else 1.dp,
                        color = if (isActive) RiskLow else MaterialTheme.colorScheme.outlineVariant,
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(m.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${formatBytes(m.sizeBytes)} · ${m.quantization}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (isActive) {
                            StatusBadge("ACTIVE", RiskLow, Icons.Filled.CheckCircle)
                        } else {
                            Button(
                                onClick = { onLoadLocalModel(m) },
                                enabled = !localRuntime.isLoading,
                            ) {
                                Text("Use Offline")
                            }
                        }
                        IconButton(onClick = { onDeleteLocalModel(m) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete model", tint = RiskHigh)
                        }
                    }
                }
            }
        }

        // One-Click Recommended Offline Models (live-verified single-file GGUF)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Recommended Offline Models", style = MaterialTheme.typography.titleSmall)
                Text(
                    "One tap downloads, verifies, and activates on your phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        items(RecommendedOfflineModels.catalog, key = { it.id }) { item ->
            val dlId = "${item.summary.repoId}::${item.file.fileName}"
            val dl = downloads[dlId]
            val installedEntity = installedModels.firstOrNull { it.id == dlId }
            val isActive = localRuntime.loadedModelId == dlId

            RecommendedModelCard(
                item = item,
                dl = dl,
                isInstalled = installedEntity != null,
                isActive = isActive,
                onDownload = { onDownloadGguf(item.summary, item.file) },
                onPause = { onPauseDownload(dlId) },
                onCancel = { onCancelDownload(item.summary, item.file) },
                onActivate = { installedEntity?.let(onLoadLocalModel) },
            )
        }

        // Search More from Hugging Face
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Text("Search Hugging Face", style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = hfState.query,
                    onValueChange = onHfQueryChange,
                    placeholder = { Text("Search GGUF models...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("hf_search_input"),
                )
                Button(
                    onClick = onHfSearch,
                    modifier = Modifier
                        .height(54.dp)
                        .testTag("hf_search_button"),
                ) {
                    Text("Go")
                }
            }
        }

        if (hfState.isLoading) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
        } else if (hfState.error != null) {
            item {
                Text(hfState.error, color = RiskHigh, style = MaterialTheme.typography.bodySmall)
            }
        } else {
            items(hfState.results.take(12), key = { it.repoId }) { model ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onHfOpenDetail(model) },
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(model.repoId, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${model.architecture.uppercase()} · ${model.license} · ${model.downloads} downloads",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (model.gated) {
                            Icon(Icons.Filled.Lock, contentDescription = "Gated", tint = RiskMedium, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // Collapsible optional cloud providers
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showCloudProviders = !showCloudProviders },
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Cloud Providers (Optional)", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Not required for offline AI. Add an API key or LAN endpoint only if you want cloud models.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = if (showCloudProviders) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                    )
                }
            }
        }

        item {
            AnimatedVisibility(visible = showCloudProviders) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    providers.filter { it.id != "local_offline" && it.availableInCurrentBuild }.forEach { desc ->
                        OptionalProviderCard(
                            desc = desc,
                            settings = settings,
                            selected = settings.selectedProviderId == desc.id,
                            status = providerStatuses[desc.id],
                            isTesting = testingProviderId == desc.id,
                            secretRefreshTick = secretRefreshTick,
                            maskedSecret = maskedSecret,
                            hasSecret = hasSecret,
                            onSelect = { onSelectProvider(desc.id, desc.defaultModel) },
                            onSaveSecret = onSaveSecret,
                            onUpdateEndpoint = onUpdateEndpoint,
                            onTest = { onTestProvider(desc.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecommendedModelCard(
    item: RecommendedOfflineModel,
    dl: DownloadTaskState?,
    isInstalled: Boolean,
    isActive: Boolean,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    onCancel: () -> Unit,
    onActivate: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) RiskLow else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.displayName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        item.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                StatusBadge(
                    label = item.sizeLabel,
                    color = if (item.badge == "RECOMMENDED") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                )
            }
            Text(
                "${item.badge} · ${item.file.quantization} · ${item.ramNeededLabel} · Single file",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            DownloadOrApplyControl(
                dl = dl,
                isInstalled = isInstalled,
                isActive = isActive,
                enabled = true,
                onStartOrResume = onDownload,
                onPause = onPause,
                onCancel = onCancel,
                onActivate = onActivate,
            )
        }
    }
}

@Composable
private fun DownloadOrApplyControl(
    dl: DownloadTaskState?,
    isInstalled: Boolean,
    isActive: Boolean,
    enabled: Boolean,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onCancel: () -> Unit,
    onActivate: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    when {
        isActive -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = RiskLow, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Active Offline", style = MaterialTheme.typography.labelLarge, color = RiskLow)
            }
        }
        isInstalled -> {
            Button(onClick = onActivate, modifier = Modifier.fillMaxWidth()) {
                Text("Use Offline")
            }
        }
        dl != null && (
            dl.status == DownloadStatus.QUEUED ||
                dl.status == DownloadStatus.DOWNLOADING ||
                dl.status == DownloadStatus.PAUSED ||
                dl.status == DownloadStatus.VERIFYING
            ) -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (dl.status == DownloadStatus.QUEUED || dl.totalBytes <= 0L) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(progress = { dl.progress }, modifier = Modifier.fillMaxWidth())
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val sizeSummary = when {
                        dl.totalBytes > 0L && dl.bytesDownloaded > 0L ->
                            "${ModelDownloadManager.formatSize(dl.bytesDownloaded)} / ${ModelDownloadManager.formatSize(dl.totalBytes)}"
                        dl.bytesDownloaded > 0L ->
                            ModelDownloadManager.formatSize(dl.bytesDownloaded)
                        else -> ""
                    }
                    val statusLine = buildString {
                        if (dl.totalBytes > 0L && dl.status != DownloadStatus.QUEUED) {
                            append("${(dl.progress * 100).toInt()}% · ")
                        }
                        if (sizeSummary.isNotEmpty() && dl.status != DownloadStatus.VERIFYING) {
                            append("$sizeSummary · ")
                        }
                        append(dl.message)
                    }
                    Text(
                        text = statusLine,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f),
                    )
                    if (dl.status == DownloadStatus.DOWNLOADING || dl.status == DownloadStatus.QUEUED) {
                        IconButton(onClick = onPause) {
                            Icon(Icons.Filled.Pause, contentDescription = "Pause download")
                        }
                    } else if (dl.status == DownloadStatus.PAUSED) {
                        TextButton(onClick = onStartOrResume) { Text("Resume") }
                    }
                    TextButton(onClick = onCancel) { Text("Cancel") }
                }
            }
        }
        else -> {
            if (dl?.status == DownloadStatus.FAILED && dl.message.isNotBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = RiskHigh.copy(alpha = 0.1f),
                    border = BorderStroke(1.dp, RiskHigh.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, top = 4.dp, bottom = 4.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SelectionContainer(modifier = Modifier.weight(1f)) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = dl.message,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = RiskHigh,
                                )
                                if (dl.bytesDownloaded > 0L && dl.totalBytes > 0L) {
                                    Text(
                                        text = "Saved ${ModelDownloadManager.formatSize(dl.bytesDownloaded)} of ${ModelDownloadManager.formatSize(dl.totalBytes)} (resumable)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = { clipboard.setText(AnnotatedString(dl.message)) },
                        ) {
                            Icon(
                                Icons.Filled.ContentCopy,
                                contentDescription = "Copy error message",
                                tint = RiskHigh,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
            val label = when {
                dl?.status == DownloadStatus.FAILED && dl.bytesDownloaded > 0L -> "Resume Download"
                dl?.status == DownloadStatus.FAILED -> "Retry Download"
                else -> "Download & Use"
            }
            Button(
                onClick = onStartOrResume,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(label)
            }
        }
    }
}

@Composable
private fun OptionalProviderCard(
    desc: ProviderDescriptor,
    settings: AppSettings,
    selected: Boolean,
    status: ProviderStatus?,
    isTesting: Boolean,
    secretRefreshTick: Int,
    maskedSecret: (String) -> String,
    hasSecret: (String) -> Boolean,
    onSelect: () -> Unit,
    onSaveSecret: (String, String) -> Unit,
    onUpdateEndpoint: (String, String) -> Unit,
    onTest: () -> Unit,
) {
    val currentEndpoint = when (desc.id) {
        "ollama" -> settings.ollamaEndpointUrl
        "lmstudio" -> settings.lmStudioEndpointUrl
        "vllm" -> settings.vllmEndpointUrl
        "custom" -> settings.customEndpointUrl
        else -> desc.defaultEndpoint
    }
    var endpointDraft by remember(currentEndpoint) { mutableStateOf(currentEndpoint) }
    var keyDraft by remember { mutableStateOf("") }
    val keyPresent = remember(secretRefreshTick) { desc.secretKeyName?.let(hasSecret) == true }
    val masked = remember(secretRefreshTick) { desc.secretKeyName?.let(maskedSecret).orEmpty() }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(desc.displayName, style = MaterialTheme.typography.titleSmall)
                if (selected) StatusBadge("ACTIVE", RiskLow, Icons.Filled.CheckCircle)
            }
            if (desc.capabilities.isLocalEndpoint) {
                OutlinedTextField(
                    value = endpointDraft,
                    onValueChange = { endpointDraft = it },
                    label = { Text("Endpoint URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (desc.secretKeyName != null) {
                OutlinedTextField(
                    value = keyDraft,
                    onValueChange = { keyDraft = it },
                    label = { Text(if (keyPresent) "API Key ($masked)" else "API Key") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (desc.capabilities.isLocalEndpoint) {
                    OutlinedButton(onClick = { onUpdateEndpoint(desc.id, endpointDraft) }) { Text("Save URL") }
                }
                if (desc.secretKeyName != null) {
                    OutlinedButton(
                        onClick = {
                            if (keyDraft.isNotBlank()) {
                                onSaveSecret(desc.secretKeyName, keyDraft)
                                keyDraft = ""
                            }
                        },
                        enabled = keyDraft.isNotBlank(),
                    ) { Text("Save Key") }
                }
                OutlinedButton(onClick = onTest, enabled = !isTesting) {
                    Text(if (isTesting) "Testing..." else "Test")
                }
            }
            status?.let { s ->
                val (msg, color) = when (s) {
                    is ProviderStatus.Connected -> "Connected (${s.latencyMs} ms)" to RiskLow
                    is ProviderStatus.MissingConfig -> s.reason to RiskMedium
                    is ProviderStatus.Unavailable -> s.reason to RiskHigh
                }
                Text(msg, style = MaterialTheme.typography.bodySmall, color = color)
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "Unknown size"
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    return if (gb >= 1.0) String.format(Locale.US, "%.2f GB", gb)
    else String.format(Locale.US, "%.0f MB", bytes / (1024.0 * 1024.0))
}
