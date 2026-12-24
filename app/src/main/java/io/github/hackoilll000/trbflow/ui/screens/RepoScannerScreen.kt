package io.github.hackoilll000.trbflow.ui.screens

import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hackoilll000.trbflow.ui.FreefallViewModel
import io.github.hackoilll000.trbflow.ui.components.TrbSectionCard

@Composable
fun RepoScannerScreen(viewModel: FreefallViewModel) {
    val context = LocalContext.current
    val result by viewModel.repoScanResult.collectAsStateWithLifecycle()
    val error by viewModel.repoScanError.collectAsStateWithLifecycle()
    val loading by viewModel.repoScanLoading.collectAsStateWithLifecycle()
    var urlInput by rememberSaveable { mutableStateOf("https://github.com/hackoilll000/TRB-Flow") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            TrbSectionCard(
                title = "Universal Repo & Release Scanner",
                subtitle = "Scan GitHub, GitLab, or Codeberg URLs to inspect READMEs, GGUF files, and release APKs.",
                icon = Icons.Filled.Code,
            ) {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Repository URL") },
                    singleLine = true,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(onClick = { viewModel.scanRepository(urlInput) }, enabled = !loading) {
                    Text(if (loading) "Scanning…" else "Scan Repository")
                }
                if (loading) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (!error.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                }
            }
        }

        result?.let { scan ->
            item {
                TrbSectionCard(title = "${scan.owner}/${scan.name} (${scan.defaultBranch})", subtitle = scan.summary) {
                    Text("Host: ${scan.host.name} • Stars: ${scan.stars} • License: ${scan.licenseName}", style = MaterialTheme.typography.labelMedium)
                    if (scan.description.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(scan.description, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (scan.releaseAssets.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Release Assets (${scan.releaseTag}):", style = MaterialTheme.typography.titleMedium)
                        scan.releaseAssets.forEach { asset ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${asset.name} (${asset.category})", modifier = Modifier.weight(1f))
                                OutlinedButton(onClick = {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, asset.url.toUri())) }
                                }) { Text("Open") }
                            }
                        }
                    }
                    if (scan.readmePreview.isNotBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant) {
                            Text(scan.readmePreview, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(10.dp))
                        }
                    }
                }
            }
        }
    }
}
