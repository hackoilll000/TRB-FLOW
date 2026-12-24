package io.github.hackoilll000.trbflow.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdsClick
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

@Composable
fun InteractiveCursorStage(
    cursorStyleId: String,
    testStatus: String,
    onSelectStyle: (String) -> Unit,
    onRunCursorSelfTest: () -> Unit,
) {
    var prevX by remember { mutableFloatStateOf(0.50f) }
    var prevY by remember { mutableFloatStateOf(0.50f) }
    var targetX by remember { mutableFloatStateOf(0.28f) }
    var targetY by remember { mutableFloatStateOf(0.48f) }
    var tapPulseCount by remember { mutableStateOf(0) }
    var tapFeedback by remember { mutableStateOf("Tap Target A/B to preview sculpted 3D bevel cursor + dual ripples") }

    val animX by animateFloatAsState(targetValue = targetX, animationSpec = tween(420), label = "cursorX")
    val animY by animateFloatAsState(targetValue = targetY, animationSpec = tween(420), label = "cursorY")
    val rippleProgress = remember { Animatable(1f) }

    LaunchedEffect(tapPulseCount) {
        if (tapPulseCount > 0) {
            rippleProgress.snapTo(0f)
            rippleProgress.animateTo(1f, animationSpec = tween(520))
        }
    }

    val extrusionPath = remember { Path() }
    val leftFacetPath = remember { Path() }
    val rightFacetPath = remember { Path() }
    val outlinePath = remember { Path() }
    val rimStroke = remember { Stroke(width = 2.2f) }
    val bracketStroke = remember { Stroke(width = 2.5f) }

    TrbSectionCard(
        title = "Sculpted 3D AI Cursor",
        subtitle = "Dual bevel planes, underside extrusion, elevation shadow & dual-layer trail.",
        icon = Icons.Filled.AdsClick,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(156.dp),
            shape = MaterialTheme.shapes.medium,
            color = Color(0xFF080E16),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    OutlinedButton(
                        onClick = {
                            prevX = targetX
                            prevY = targetY
                            targetX = 0.25f
                            targetY = 0.48f
                            tapPulseCount++
                            tapFeedback = "Target locked (A) -> sculpted press + ripple fired"
                        },
                        modifier = Modifier.testTag("cursor_target_a"),
                    ) { Text("Target A") }

                    OutlinedButton(
                        onClick = {
                            prevX = targetX
                            prevY = targetY
                            targetX = 0.75f
                            targetY = 0.48f
                            tapPulseCount++
                            tapFeedback = "Target locked (B) -> sculpted press + ripple fired"
                        },
                        modifier = Modifier.testTag("cursor_target_b"),
                    ) { Text("Target B") }
                }

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width * animX
                    val cy = size.height * animY
                    val px = size.width * prevX
                    val py = size.height * prevY

                    val (highlightColor, shadeColor, tailColor) = when (cursorStyleId) {
                        "obsidian_pulse" -> Triple(Color(0xFFE2E8F0), Color(0xFF475569), Color(0xFF6366F1))
                        "emerald_laser" -> Triple(Color(0xFF34D399), Color(0xFF059669), Color(0xFF00E5D1))
                        else -> Triple(Color(0xFF5CF9EA), Color(0xFF0284C7), Color(0xFF00E5D1))
                    }

                    // Dual-layer glow trail
                    drawLine(
                        brush = Brush.linearGradient(
                            listOf(tailColor.copy(alpha = 0f), tailColor.copy(alpha = 0.35f)),
                            start = Offset(px, py),
                            end = Offset(cx, cy),
                        ),
                        start = Offset(px, py),
                        end = Offset(cx, cy),
                        strokeWidth = 10f,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        brush = Brush.linearGradient(
                            listOf(Color.Transparent, highlightColor.copy(alpha = 0.85f)),
                            start = Offset(px, py),
                            end = Offset(cx, cy),
                        ),
                        start = Offset(px, py),
                        end = Offset(cx, cy),
                        strokeWidth = 3f,
                        cap = StrokeCap.Round,
                    )

                    // Target lock corner brackets & concentric tap ripples
                    val rp = rippleProgress.value
                    if (rp < 0.99f) {
                        drawCircle(
                            color = tailColor.copy(alpha = (1f - rp) * 0.65f),
                            radius = 12f + rp * 42f,
                            center = Offset(cx, cy),
                            style = bracketStroke,
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = (1f - rp) * 0.45f),
                            radius = 6f + rp * 24f,
                            center = Offset(cx, cy),
                            style = rimStroke,
                        )
                    }

                    val pressScale = if (rp < 0.35f) 0.86f else 1f
                    val sx = cx
                    val sy = cy

                    // Dynamic elevation drop shadow
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.45f),
                        radius = 24f * pressScale,
                        center = Offset(sx + 10f, sy + 18f),
                    )

                    // 3D underside extrusion layer
                    extrusionPath.reset()
                    extrusionPath.moveTo(sx + 3f, sy + 5f)
                    extrusionPath.lineTo(sx + 3f, sy + 46f * pressScale)
                    extrusionPath.lineTo(sx + 15f * pressScale, sy + 35f * pressScale)
                    extrusionPath.lineTo(sx + 25f * pressScale, sy + 51f * pressScale)
                    extrusionPath.lineTo(sx + 31f * pressScale, sy + 48f * pressScale)
                    extrusionPath.lineTo(sx + 21f * pressScale, sy + 32f * pressScale)
                    extrusionPath.lineTo(sx + 38f * pressScale, sy + 31f * pressScale)
                    extrusionPath.close()
                    drawPath(extrusionPath, Color(0xFF060B12))

                    // Left bright bevel facet
                    leftFacetPath.reset()
                    leftFacetPath.moveTo(sx, sy)
                    leftFacetPath.lineTo(sx, sy + 42f * pressScale)
                    leftFacetPath.lineTo(sx + 12f * pressScale, sy + 31f * pressScale)
                    leftFacetPath.lineTo(sx + 20f * pressScale, sy + 46f * pressScale)
                    leftFacetPath.close()
                    drawPath(leftFacetPath, highlightColor)

                    // Right shaded bevel facet
                    rightFacetPath.reset()
                    rightFacetPath.moveTo(sx, sy)
                    rightFacetPath.lineTo(sx + 20f * pressScale, sy + 46f * pressScale)
                    rightFacetPath.lineTo(sx + 26f * pressScale, sy + 43f * pressScale)
                    rightFacetPath.lineTo(sx + 17f * pressScale, sy + 28f * pressScale)
                    rightFacetPath.lineTo(sx + 34f * pressScale, sy + 27f * pressScale)
                    rightFacetPath.close()
                    drawPath(rightFacetPath, shadeColor)

                    // Specular white rim outline
                    outlinePath.reset()
                    outlinePath.moveTo(sx, sy)
                    outlinePath.lineTo(sx, sy + 42f * pressScale)
                    outlinePath.lineTo(sx + 12f * pressScale, sy + 31f * pressScale)
                    outlinePath.lineTo(sx + 20f * pressScale, sy + 46f * pressScale)
                    outlinePath.lineTo(sx + 26f * pressScale, sy + 43f * pressScale)
                    outlinePath.lineTo(sx + 17f * pressScale, sy + 28f * pressScale)
                    outlinePath.lineTo(sx + 34f * pressScale, sy + 27f * pressScale)
                    outlinePath.close()
                    drawPath(outlinePath, Color.White.copy(alpha = 0.92f), style = rimStroke)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = testStatus.ifBlank { tapFeedback },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "aurora_3d" to "Aurora 3D",
                "obsidian_pulse" to "Obsidian Chrome",
                "emerald_laser" to "Nova Reticle",
            ).forEach { (id, label) ->
                FilterChip(
                    selected = cursorStyleId == id,
                    onClick = { onSelectStyle(id) },
                    label = { Text(label) },
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onRunCursorSelfTest,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("run_cursor_test_button"),
        ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null)
            Text("  Run Live Cursor Test (@trbfireops)")
        }
    }
}
