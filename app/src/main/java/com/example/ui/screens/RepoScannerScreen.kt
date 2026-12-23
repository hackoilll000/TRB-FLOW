package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.scanner.DiscoveredPackage
import com.example.domain.scanner.RepoScanResult
import com.example.domain.scanner.TargetPlatform
import com.example.ui.components.SectionHeader
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.RiskHigh
import com.example.ui.theme.RiskLow

@Composable
fun RepoScannerScreen(
    isScanning: Boolean,
    scanError: String?,
    result: RepoScanResult?,
    onScan: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    var urlInput by rememberSaveable { mutableStateOf(result?.repo?.originalUrl ?: "") }
    var selectedPlatform by remember { mutableStateOf<TargetPlatform?>(null) }

    val filtered = remember(result, selectedPlatform) {
        val list = result?.packages.orEmpty()
        if (selectedPlatform == null) list else list.filter { it.platform == selectedPlatform }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionHeader(
                title = "Universal Repo Scanner",
                subtitle = "Find APKs & builds in Releases AND nested folders on GitHub, GitLab, or Codeberg.",
            )
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("Repository URL or owner/repo") },
                        placeholder = { Text("https://github.com/owner/repo") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("repo_scanner_url_input"),
                    )
                    Button(
                        onClick = { onScan(urlInput) },
                        enabled = !isScanning && urlInput.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("repo_scanner_scan_button"),
                    ) {
                        if (isScanning) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("  Scanning Releases & File Tree…")
                        } else {
                            Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("  Scan Repository")
                        }
                    }
                    if (!scanError.isNullOrBlank()) {
                        Text(
                            text = scanError,
                            style = MaterialTheme.typography.bodySmall,
                            color = RiskHigh,
                        )
                    }
                }
            }
        }

        if (result != null) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "${result.repo.host.label} · ${result.repo.slug}",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        )
                        if (result.description.isNotBlank()) {
                            Text(result.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            text = buildString {
                                append("Branch: ${result.defaultBranch}")
                                result.latestReleaseTag?.let { append(" · Latest: $it") }
                                if (result.stars > 0) append(" · ★ ${result.stars}")
                                if (result.licenseName.isNotBlank()) append(" · ${result.licenseName}")
                                append(" · ${result.packages.size} files")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = RiskLow,
                        )
                        if (result.truncatedTree) {
                            Text(
                                text = "Large repository tree was truncated by API limits. Releases are still included.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(onClick = { onOpenUrl(result.repo.originalUrl) }) {
                            Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("  Open Repository")
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = selectedPlatform == null,
                        onClick = { selectedPlatform = null },
                        label = { Text("All (${result.packages.size})") },
                    )
                    TargetPlatform.entries.forEach { platform ->
                        val count = result.packages.count { it.platform == platform }
                        if (count > 0) {
                            FilterChip(
                                selected = selectedPlatform == platform,
                                onClick = { selectedPlatform = platform },
                                label = { Text("${platform.label} ($count)") },
                            )
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Text(
                            text = "No matching installable packages found in this repository.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            } else {
                items(filtered, key = { it.downloadUrl }) { pkg ->
                    DiscoveredPackageCard(pkg = pkg, onDownload = { onOpenUrl(pkg.downloadUrl) })
                }
            }
        }
    }
}

@Composable
private fun DiscoveredPackageCard(
    pkg: DiscoveredPackage,
    onDownload: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = pkg.fileName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = pkg.formatLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = "${pkg.sourceKind.label} · ${pkg.branchOrTag} · ${pkg.archHint} · ${pkg.buildTypeHint}${if (pkg.sizeBytes > 0L) " · ${formatBytes(pkg.sizeBytes)}" else ""}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (pkg.path != pkg.fileName) {
                Text(
                    text = pkg.path,
                    style = MonoCodeStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Button(
                onClick = onDownload,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(if (pkg.isDirectlyInstallable) "  Download Package" else "  Open Artifact")
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}
