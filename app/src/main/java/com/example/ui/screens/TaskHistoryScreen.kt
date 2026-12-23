package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.database.TaskEntity
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.RiskHigh
import com.example.ui.theme.RiskLow
import com.example.ui.theme.RiskMedium
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TaskHistoryScreen(
    tasks: List<TaskEntity>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onDeleteTask: (String) -> Unit,
    onClearAll: () -> Unit,
    onExportText: () -> String,
) {
    val context = LocalContext.current
    var selectedTask by remember { mutableStateOf<TaskEntity?>(null) }
    val sdf = remember { SimpleDateFormat("MMM d, HH:mm", Locale.US) }

    selectedTask?.let { task ->
        AlertDialog(
            onDismissRequest = { selectedTask = null },
            title = { Text("Task Details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(task.prompt, style = MaterialTheme.typography.titleSmall)
                    Text("Mode: ${task.executionMode} · ${task.providerId}:${task.modelId}", style = MonoCodeStyle)
                    Text("Status: ${task.status} · Steps: ${task.completedCount}/${task.plannedCount} (${task.failedCount} failed/blocked)", style = MaterialTheme.typography.bodySmall)
                    task.completionSummary?.let { Text("Summary: $it", style = MaterialTheme.typography.bodySmall) }
                    task.errorSummary?.let { Text("Error: $it", style = MaterialTheme.typography.bodySmall, color = RiskHigh) }
                    Text("Confirmations triggered: ${task.confirmationRequiredCount}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedTask = null }) { Text("Close") }
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionHeader(title = "Task History", subtitle = "${tasks.size} sanitized local records", modifier = Modifier.weight(1f))
                if (tasks.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, onExportText())
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Export Sanitized Task Logs"))
                        },
                        modifier = Modifier.testTag("export_history_button"),
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = "Export sanitized task logs")
                    }
                    IconButton(
                        onClick = onClearAll,
                        modifier = Modifier.testTag("clear_history_button"),
                    ) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear all task history")
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search tasks or models...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("history_search_input"),
            )
        }

        if (tasks.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.History,
                    title = "No matching tasks",
                    description = "Completed, stopped, and dry-run tasks appear here. Sensitive screenshots and API keys are never stored.",
                )
            }
        } else {
            items(tasks, key = { it.id }) { task ->
                val badgeColor = when (task.status) {
                    "COMPLETED" -> RiskLow
                    "FAILED" -> RiskHigh
                    else -> RiskMedium
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedTask = task },
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                StatusBadge(label = task.status, color = badgeColor)
                                Text(
                                    text = sdf.format(Date(task.createdAtMs)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(task.prompt, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "${task.executionMode} · ${task.providerId}:${task.modelId} · ${task.completedCount}/${task.plannedCount}",
                                style = MonoCodeStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        IconButton(onClick = { onDeleteTask(task.id) }) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = "Delete task",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
