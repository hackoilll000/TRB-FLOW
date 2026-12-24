package io.github.hackoilll000.trbflow.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import io.github.hackoilll000.trbflow.ui.theme.TrbIcons

data class MoreRouteItem(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

@Composable
fun MoreScreen(
    onOpenHistory: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val entries = listOf(
        MoreRouteItem("Task History", "Audit trail of voice & text automations", TrbIcons.History, onOpenHistory),
        MoreRouteItem("Universal Repo Scanner", "Inspect GitHub, GitLab & Codeberg releases", TrbIcons.Code, onOpenScanner),
        MoreRouteItem("Device Diagnostics", "RAM tier, CPU ABI & runtime telemetry", Icons.Filled.Build, onOpenDiagnostics),
        MoreRouteItem("Privacy & Security", "Zero-trust permissions, keystore & Play Protect hardening", TrbIcons.Security, onOpenPrivacy),
        MoreRouteItem("Setup Walkthrough", "Quick guide to ZArchiver coding & offline voice", TrbIcons.RocketLaunch, onOpenOnboarding),
        MoreRouteItem("About & Creator Credits", "Ayush Mondal • @trbfireops • TRB Flow", Icons.Filled.Info, onOpenAbout),
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(entries, key = { it.title }) { item ->
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = item.onClick),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Icon(item.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(item.title, style = MaterialTheme.typography.titleMedium)
                            Text(item.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Open ${item.title}")
                }
            }
        }
    }
}
