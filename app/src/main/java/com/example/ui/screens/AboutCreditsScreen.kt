package com.example.ui.screens

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.core.diagnostics.DevicePerformanceProfile
import com.example.core.security.IntegrityReport
import com.example.core.security.IntegrityStatus
import com.example.ui.components.SectionHeader
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.RiskHigh
import com.example.ui.theme.RiskLow
import com.example.ui.theme.RiskMedium

const val CREATOR_YOUTUBE_SUBSCRIBE_URL = "https://youtube.com/@trbfireops?sub_confirmation=1"

@Suppress("DEPRECATION")
@Composable
fun AboutCreditsScreen(
    integrityReport: IntegrityReport,
    performanceProfile: DevicePerformanceProfile,
    githubUpdateRepo: String,
    isCheckingGitHubUpdate: Boolean,
    githubUpdateMessage: String?,
    onSaveGitHubUpdateRepo: (String) -> Unit,
    onCheckGitHubUpdate: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenRepoScanner: () -> Unit,
    onNotify: (String) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var repoDraft by rememberSaveable(githubUpdateRepo) { mutableStateOf(githubUpdateRepo) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionHeader(
                title = "About & Credits",
                subtitle = "TRB Flow Beta v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
            )
        }

        // Developer Credit & Official Red YouTube Subscribe Button
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Created & Maintained By",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "AYUSH MONDAL",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("about_creator_name"),
                            )
                        }
                    }

                    Button(
                        onClick = { onOpenUrl(CREATOR_YOUTUBE_SUBSCRIBE_URL) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFFF0000),
                            contentColor = Color.White,
                        ),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("about_youtube_subscribe_button"),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "SUBSCRIBE ON YOUTUBE (@trbfireops)",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                    Text(
                        text = "Opens YouTube with the official Subscribe confirmation dialog.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // GitHub Direct Update Detector
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("GitHub Update Detector", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "Automatically checks Releases and repository APK trees for newer versions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = repoDraft,
                        onValueChange = { repoDraft = it },
                        label = { Text("GitHub Repo (owner/repo or URL)") },
                        placeholder = { Text("https://github.com/hackoilll000/TRB-Flow") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { onSaveGitHubUpdateRepo(repoDraft) },
                            modifier = Modifier.weight(1f),
                        ) { Text("Save Repo") }
                        Button(
                            onClick = { onCheckGitHubUpdate(repoDraft) },
                            enabled = !isCheckingGitHubUpdate && repoDraft.isNotBlank(),
                            modifier = Modifier.weight(1f),
                        ) { Text(if (isCheckingGitHubUpdate) "Checking…" else "Check Update") }
                    }
                    if (!githubUpdateMessage.isNullOrBlank()) {
                        Text(
                            text = githubUpdateMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    OutlinedButton(onClick = onOpenRepoScanner, modifier = Modifier.fillMaxWidth()) {
                        Text("Open Universal Repository APK Scanner")
                    }
                }
            }
        }

        // Anti-Tamper Signature Integrity
        item {
            val statusColor = when (integrityReport.status) {
                IntegrityStatus.VERIFIED -> RiskLow
                IntegrityStatus.UNPINNED_DEV -> RiskMedium
                IntegrityStatus.TAMPER_DETECTED -> RiskHigh
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Security, contentDescription = null, tint = statusColor)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("APK Integrity Protection", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = integrityReport.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (integrityReport.currentCertSha256.isNotBlank()) {
                        Text(
                            text = integrityReport.currentCertSha256,
                            style = MonoCodeStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(integrityReport.currentCertSha256))
                                onNotify("SHA-256 signing fingerprint copied.")
                            },
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy SHA-256 Fingerprint")
                        }
                    }
                }
            }
        }

        // Universal Device Optimization Tier
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Adaptive Performance Profile", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "Tier: ${performanceProfile.tier.label} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                        style = MaterialTheme.typography.bodySmall,
                        color = RiskLow,
                    )
                    Text(
                        text = "${performanceProfile.totalRamMb} MB RAM · ${performanceProfile.cpuCores} CPU cores · ${performanceProfile.cursorTrailPoints}-pt cursor trail · ${performanceProfile.recommendedLlmThreads} AI threads · ${performanceProfile.recommendedContextTokens} ctx",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Supports Android 7.0 (API 24) through Android 16+. Modern Compose, Vosk, and llama.cpp native libraries cannot run below Android 7.0.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Open-Source Credits
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Open-Source Credits", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "• On-device LLM: llama.cpp / llamacpp-kotlin (MIT)\n" +
                            "• Offline Speech-to-Text: Alpha Cephei Vosk (Apache 2.0)\n" +
                            "• Networking & UI: OkHttp, Android Jetpack Compose, Material 3\n" +
                            "• TRB Flow Brand, 3D Cursor, Voice Cue & Android Architecture: AYUSH MONDAL (TRB FireOps · github.com/hackoilll000)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
