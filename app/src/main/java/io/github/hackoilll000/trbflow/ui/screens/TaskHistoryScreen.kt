package io.github.hackoilll000.trbflow.ui.screens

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
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hackoilll000.trbflow.ui.FreefallViewModel
import io.github.hackoilll000.trbflow.ui.components.TrbSectionCard
import java.text.SimpleDateFormat
import java.util.Date

@Composable
fun TaskHistoryScreen(viewModel: FreefallViewModel) {
    val tasks by viewModel.taskHistory.collectAsStateWithLifecycle()
    val platformLocale = LocalLocale.current.platformLocale
    val fmt = remember(platformLocale) { SimpleDateFormat("MMM dd, HH:mm", platformLocale) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TrbSectionCard(
                title = "Task Execution History",
                subtitle = "${tasks.size} recorded automation(s)",
                icon = Icons.Filled.History,
            ) {
                if (tasks.isNotEmpty()) {
                    OutlinedButton(onClick = viewModel::clearAllTasks) {
                        Text("Clear All History")
                    }
                } else {
                    Text("Run a voice or text command to record audit entries.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        items(tasks, key = { it.id }) { item ->
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(item.goal, style = MaterialTheme.typography.titleMedium)
                        Text(item.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "${item.status} • ${item.mode} • ${item.stepCount} step(s) • ${fmt.format(Date(item.createdAtMs))}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(onClick = { viewModel.deleteTask(item.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete history item")
                    }
                }
            }
        }
    }
}
