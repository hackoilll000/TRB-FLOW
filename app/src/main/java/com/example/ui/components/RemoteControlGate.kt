package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.domain.remote.RemoteGateEvaluation
import com.example.domain.remote.RemoteGateMode
import com.example.ui.theme.RiskHigh
import com.example.ui.theme.RiskMedium

/**
 * Full-screen gate shown when a remote policy disables the app, enforces a mandatory
 * APK update, or activates a future paid-access notice.
 */
@Composable
fun RemoteControlBlockingScreen(
    evaluation: RemoteGateEvaluation,
    isChecking: Boolean,
    onOpenUrl: (String) -> Unit,
    onCheckAgain: () -> Unit,
    onExit: () -> Unit,
) {
    val icon = when (evaluation.mode) {
        RemoteGateMode.FACILITY_OFF -> Icons.Filled.Block
        RemoteGateMode.FORCE_UPDATE -> Icons.Filled.SystemUpdate
        RemoteGateMode.PAYWALL -> Icons.Filled.Lock
        RemoteGateMode.NONE -> Icons.Filled.SystemUpdate
    }
    val accent = when (evaluation.mode) {
        RemoteGateMode.FACILITY_OFF -> RiskHigh
        RemoteGateMode.FORCE_UPDATE -> MaterialTheme.colorScheme.primary
        RemoteGateMode.PAYWALL -> RiskMedium
        RemoteGateMode.NONE -> MaterialTheme.colorScheme.primary
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        accent.copy(alpha = 0.08f),
                        MaterialTheme.colorScheme.background,
                    )
                )
            )
            .safeDrawingPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier.padding(26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(32.dp),
                    )
                }

                Text(
                    text = evaluation.title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    textAlign = TextAlign.Center,
                )

                Text(
                    text = evaluation.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                if (evaluation.actionUrl.isNotBlank()) {
                    Button(
                        onClick = { onOpenUrl(evaluation.actionUrl) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("remote_gate_primary_button"),
                    ) {
                        Text(evaluation.actionLabel.ifBlank { "Open Update" })
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onExit,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("remote_gate_exit_button"),
                    ) {
                        Text("Exit")
                    }
                    OutlinedButton(
                        onClick = onCheckAgain,
                        enabled = !isChecking,
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("remote_gate_retry_button"),
                    ) {
                        if (isChecking) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(" Check Again")
                        }
                    }
                }
            }
        }
    }
}

/** Dismissible non-blocking update/announcement banner. */
@Composable
fun OptionalUpdateBanner(
    message: String,
    updateUrl: String,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clickable(enabled = updateUrl.isNotBlank()) { onOpenUrl(updateUrl) },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.40f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = "Dismiss update banner", modifier = Modifier.size(18.dp))
            }
        }
    }
}

/**
 * Automatic non-blocking Pop-Out Update Recommendation Dialog shown when a newer release
 * or recommended version is detected. Lets the user jump straight to download or snooze with "Later".
 */
@Composable
fun UpdateAvailablePopOutDialog(
    title: String,
    versionLabel: String,
    message: String,
    downloadUrl: String,
    assetName: String = "",
    onUpdateNow: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.SystemUpdate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
            }
        },
        title = {
            Text(
                text = if (versionLabel.isNotBlank()) "$title ($versionLabel)" else title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (assetName.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = "Package: $assetName",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onUpdateNow(downloadUrl) },
                enabled = downloadUrl.isNotBlank(),
                modifier = Modifier.testTag("update_popout_confirm_button"),
            ) {
                Text("Update Now")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("update_popout_later_button"),
            ) {
                Text("Later")
            }
        },
    )
}
