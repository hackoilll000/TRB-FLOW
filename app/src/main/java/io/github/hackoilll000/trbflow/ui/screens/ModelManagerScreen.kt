package io.github.hackoilll000.trbflow.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hackoilll000.trbflow.R
import io.github.hackoilll000.trbflow.ui.FreefallViewModel
import io.github.hackoilll000.trbflow.ui.components.OfflineVoicePackCard
import io.github.hackoilll000.trbflow.ui.components.TrbSectionCard
import java.util.Locale

@Composable
fun ModelManagerScreen(viewModel: FreefallViewModel) {
    val runtime by viewModel.localRuntimeState.collectAsStateWithLifecycle()
    val download by viewModel.downloadState.collectAsStateWithLifecycle()
    val downloaded by viewModel.downloadedModels.collectAsStateWithLifecycle()
    val hfRepos by viewModel.hfSearchResults.collectAsStateWithLifecycle()
    val hfFiles by viewModel.hfSelectedRepoFiles.collectAsStateWithLifecycle()
    val hfBusy by viewModel.hfBusyMessage.collectAsStateWithLifecycle()
    val voicePackState by viewModel.voicePackState.collectAsStateWithLifecycle()

    var searchQuery by rememberSaveable { mutableStateOf("Qwen2.5 0.5B GGUF") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .clip(MaterialTheme.shapes.large),
            ) {
                Image(
                    painter = painterResource(R.drawable.img_hf_models_banner),
                    contentDescription = "Offline Models Banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background.copy(alpha = 0.58f),
                ) {}
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(14.dp),
                ) {
                    Text("Offline AI & Voice Hub", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("Keep the APK lean — download GGUF brains & Vosk voice packs here.", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        item {
            TrbSectionCard(title = "Local GGUF Runtime", subtitle = runtime.statusMessage, icon = Icons.Filled.Memory) {
                if (runtime.loadedModelId != null) {
                    OutlinedButton(onClick = viewModel::unloadLocalModel) {
                        Text("Unload ${runtime.loadedModelName}")
                    }
                }
                if (download.isDownloading) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("${download.activeFileName}: ${download.statusText}", style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(progress = { download.progress }, modifier = Modifier.fillMaxWidth())
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        String.format(Locale.US, "%.1f / %.1f MB • %.2f MB/s", download.downloadedMb, download.totalMb, download.speedMbps),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                if (!download.errorText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(download.errorText!!, color = MaterialTheme.colorScheme.error)
                }
            }
        }

        item {
            OfflineVoicePackCard(
                packs = viewModel.availableVoicePacks,
                state = voicePackState,
                onDownload = viewModel::downloadVoicePack,
                onSelect = viewModel::selectVoicePack,
                onDelete = viewModel::deleteVoicePack,
            )
        }

        item {
            TrbSectionCard(
                title = "Recommended Offline LLMs",
                subtitle = "Verified compact GGUF models tailored for mobile RAM.",
                icon = Icons.Filled.CloudDownload,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    viewModel.recommendedModels.forEach { spec ->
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
                                    Text(spec.title, style = MaterialTheme.typography.titleMedium)
                                    Text("${spec.sizeMb} MB • ${spec.minTierNote} • ${spec.quantization}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    Text(spec.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = { viewModel.downloadRecommendedModel(spec) },
                                    enabled = !download.isDownloading,
                                ) { Text("Install") }
                            }
                        }
                    }
                }
            }
        }

        if (downloaded.isNotEmpty()) {
            item {
                Text("Installed GGUF Models", style = MaterialTheme.typography.titleLarge)
            }
            items(downloaded, key = { it.id }) { m ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(m.fileName, style = MaterialTheme.typography.titleMedium)
                            Text("${m.sizeBytes / (1024 * 1024)} MB • ${m.quantization}", style = MaterialTheme.typography.labelMedium)
                        }
                        Row {
                            if (m.isLoaded) {
                                OutlinedButton(onClick = viewModel::unloadLocalModel) { Text("Loaded") }
                            } else {
                                Button(onClick = { viewModel.loadDownloadedModel(m) }) { Text("Load") }
                            }
                            IconButton(onClick = { viewModel.deleteDownloadedModel(m) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete model")
                            }
                        }
                    }
                }
            }
        }

        item {
            TrbSectionCard(title = "Hugging Face GGUF Browser", subtitle = hfBusy.ifBlank { "Search community GGUF models directly" }, icon = Icons.Filled.Search) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text("Search Hub") },
                    )
                    Button(onClick = { viewModel.searchHuggingFace(searchQuery) }) { Text("Search") }
                }
                if (hfRepos.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    hfRepos.take(6).forEach { repo ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(repo.repoId, style = MaterialTheme.typography.titleMedium)
                                Text("Downloads: ${repo.downloads}", style = MaterialTheme.typography.labelMedium)
                            }
                            OutlinedButton(onClick = { viewModel.inspectHfRepo(repo.repoId) }) { Text("Files") }
                        }
                    }
                }
                if (hfFiles.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    hfFiles.take(8).forEach { f ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(f.fileName, style = MaterialTheme.typography.bodyMedium)
                                Text("${f.sizeBytes / (1024 * 1024)} MB • ${f.quantization}", style = MaterialTheme.typography.labelSmall)
                            }
                            Button(onClick = { viewModel.downloadHfFile(f) }, enabled = !download.isDownloading) {
                                Text("Download")
                            }
                        }
                    }
                }
            }
        }
    }
}
