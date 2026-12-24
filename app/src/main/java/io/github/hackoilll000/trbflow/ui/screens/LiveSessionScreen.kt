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
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hackoilll000.trbflow.ui.FreefallViewModel
import io.github.hackoilll000.trbflow.ui.components.InteractiveCursorStage
import io.github.hackoilll000.trbflow.ui.components.TrbSectionCard

@Composable
fun LiveSessionScreen(viewModel: FreefallViewModel) {
    val session by viewModel.sessionState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val cursorStatus by viewModel.cursorTestStatus.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            InteractiveCursorStage(
                cursorStyleId = settings.cursorStyleId,
                testStatus = cursorStatus,
                onSelectStyle = viewModel::setCursorStyle,
                onRunCursorSelfTest = viewModel::runCursorSelfTest,
            )
        }

        item {
            TrbSectionCard(
                title = "Live Session State: ${session.sessionState.name}",
                subtitle = session.statusBanner,
                icon = Icons.Filled.Terminal,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = viewModel::togglePause) { Text("Pause / Resume") }
                    Button(
                        onClick = viewModel::emergencyStop,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    ) { Text("Emergency Stop") }
                }
                if (session.streamingModelText.isNotBlank()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Text(
                            text = session.streamingModelText,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        }

        val obsNodes = session.currentObservation?.nodes.orEmpty()
        if (obsNodes.isNotEmpty()) {
            item {
                TrbSectionCard(
                    title = "Observed UI Tree (${obsNodes.size} nodes)",
                    subtitle = "Package: ${session.currentObservation?.activePackage.orEmpty()}",
                    icon = Icons.Filled.Visibility,
                ) {}
            }
            items(obsNodes.take(20), key = { it.id }) { n ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("[${n.id}] ${n.label.ifBlank { n.viewIdName }}", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "(${n.normCenterX}, ${n.normCenterY}) clickable=${n.isClickable} editable=${n.isEditable}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
