package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.TaskStepLog
import com.example.ui.theme.CyanAccentDark
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.RiskLow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.min

private data class CursorTarget(
    val id: String,
    val label: String,
    val badge: String,
    val nx: Float, // normalized 0..1 inside stage
    val ny: Float,
    val wFrac: Float,
    val hFrac: Float,
)

private val StageTargets = listOf(
    CursorTarget("search", "Search", "Typing…", 0.50f, 0.17f, 0.88f, 0.17f),
    CursorTarget("wifi", "Wi-Fi", "Toggle Wi-Fi", 0.28f, 0.42f, 0.43f, 0.18f),
    CursorTarget("focus", "Focus", "Toggle Focus", 0.72f, 0.42f, 0.43f, 0.18f),
    CursorTarget("settings", "Settings", "Tap Settings", 0.16f, 0.67f, 0.20f, 0.22f),
    CursorTarget("messages", "Messages", "Tap Messages", 0.39f, 0.67f, 0.20f, 0.22f),
    CursorTarget("browser", "Browser", "Tap Browser", 0.61f, 0.67f, 0.20f, 0.22f),
    CursorTarget("music", "Music", "Tap Music", 0.84f, 0.67f, 0.20f, 0.22f),
    CursorTarget("feed", "Feed", "Scrolling ↓", 0.50f, 0.90f, 0.88f, 0.15f),
)

/**
 * Interactive in-app live 3D AI arrow cursor stage.
 * Runs immediately inside the app with ZERO sign-in, ZERO API key, and ZERO overlay setup,
 * and mirrors every step the offline AI agent executes.
 */
@Composable
fun InteractiveCursorStage(
    latestStep: TaskStepLog?,
    isOfflineActive: Boolean,
    onLaunchSystemCursor: () -> Unit,
    telemetry: com.example.platform.overlay.CursorTelemetry? = null,
    stylePack: com.example.platform.overlay.CursorStylePack = com.example.platform.overlay.CursorStylePack.AURORA_3D,
    accessibilityConnected: Boolean = false,
    onEnableAccessibility: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val accentColor = Color(stylePack.primaryColor)
    val scope = rememberCoroutineScope()
    val cursorX = remember { Animatable(0.50f) }
    val cursorY = remember { Animatable(0.50f) }
    val ripple = remember { Animatable(1f) }
    val trail = remember { mutableStateListOf<Offset>() }

    var activeTargetId by remember { mutableStateOf<String?>(null) }
    var caption by remember { mutableStateOf("Ready · Offline AI") }
    var searchText by remember { mutableStateOf("") }
    var wifiOn by remember { mutableStateOf(true) }
    var focusOn by remember { mutableStateOf(false) }
    var activeApp by remember { mutableStateOf<String?>(null) }
    var feedOffset by remember { mutableIntStateOf(0) }
    var tiltDeg by remember { mutableFloatStateOf(0f) }
    var demoRunning by remember { mutableStateOf(false) }

    val pulseTransition = rememberInfiniteTransition(label = "cursor_pulse")
    val pulse by pulseTransition.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse_alpha",
    )

    suspend fun glideToTarget(target: CursorTarget, customBadge: String? = null, durationMs: Int = 520) {
        activeTargetId = target.id
        caption = customBadge ?: target.badge
        val sx = cursorX.value
        val sy = cursorY.value
        val dx = target.nx - sx
        val dy = target.ny - sy
        val dist = hypot(dx, dy)
        tiltDeg = (dx * 16f).coerceIn(-12f, 12f)
        trail.clear()

        val steps = 16
        val stepDelay = (durationMs / steps).coerceAtLeast(16).toLong()
        for (i in 1..steps) {
            val t = FastOutSlowInEasing.transform(i.toFloat() / steps.toFloat())
            val arc = (1f - t) * t * 0.045f
            val px = if (dist > 0.01f) (-dy / dist) * arc else 0f
            val py = if (dist > 0.01f) (dx / dist) * arc else 0f
            val nx = sx + dx * t + px
            val ny = sy + dy * t + py
            cursorX.snapTo(nx)
            cursorY.snapTo(ny)
            if (trail.size >= 18) trail.removeAt(0)
            trail.add(Offset(nx, ny))
            delay(stepDelay)
        }
        tiltDeg = 0f
        ripple.snapTo(0f)
        ripple.animateTo(1f, animationSpec = tween(480, easing = FastOutSlowInEasing))
    }

    fun triggerAction(id: String) {
        if (demoRunning) return
        val target = StageTargets.firstOrNull { it.id == id } ?: return
        scope.launch {
            glideToTarget(target)
            when (id) {
                "wifi" -> wifiOn = !wifiOn
                "focus" -> focusOn = !focusOn
                "settings", "messages", "browser", "music" -> activeApp = target.label
                "search" -> {
                    val text = "Open Settings"
                    searchText = ""
                    text.forEach { ch ->
                        searchText += ch
                        delay(42L)
                    }
                }
                "feed" -> {
                    feedOffset = (feedOffset + 1) % 3
                }
            }
            delay(300L)
            activeTargetId = null
        }
    }

    fun runFullDemo() {
        if (demoRunning) return
        demoRunning = true
        scope.launch {
            try {
                // 1. Search bar typing
                val searchTarget = StageTargets.first { it.id == "search" }
                glideToTarget(searchTarget, "Typing query…", 480)
                searchText = ""
                "Check Wi-Fi".forEach { ch ->
                    searchText += ch
                    delay(48L)
                }
                delay(280L)

                // 2. Toggle Wi-Fi
                val wifiTarget = StageTargets.first { it.id == "wifi" }
                glideToTarget(wifiTarget, "Toggling Wi-Fi", 520)
                wifiOn = !wifiOn
                delay(380L)

                // 3. Tap Settings tile
                val settingsTarget = StageTargets.first { it.id == "settings" }
                glideToTarget(settingsTarget, "Opening Settings", 520)
                activeApp = "Settings"
                delay(420L)

                // 4. Scroll feed strip
                val feedTarget = StageTargets.first { it.id == "feed" }
                glideToTarget(feedTarget, "Scrolling ↓", 480)
                feedOffset = (feedOffset + 1) % 3
                caption = "Offline AI Control Active"
                delay(550L)
                activeTargetId = null
            } finally {
                demoRunning = false
            }
        }
    }

    // Mirror real on-screen AI cursor telemetry (exact coordinates & action badge) in real time
    LaunchedEffect(telemetry?.updatedAtMs) {
        val t = telemetry ?: return@LaunchedEffect
        if (!t.active || demoRunning) return@LaunchedEffect
        caption = if (t.pixelX > 0 && t.pixelY > 0) "${t.label} · (${t.pixelX}, ${t.pixelY})" else t.label
        val sx = cursorX.value
        val sy = cursorY.value
        val tx = t.normX.coerceIn(0.05f, 0.95f)
        val ty = t.normY.coerceIn(0.08f, 0.92f)
        val dx = tx - sx
        val dy = ty - sy
        if (hypot(dx, dy) > 0.015f) {
            tiltDeg = (dx * 16f).coerceIn(-12f, 12f)
            trail.clear()
            for (i in 1..12) {
                val f = FastOutSlowInEasing.transform(i / 12f)
                val nx = sx + dx * f
                val ny = sy + dy * f
                cursorX.snapTo(nx)
                cursorY.snapTo(ny)
                if (trail.size >= 16) trail.removeAt(0)
                trail.add(Offset(nx, ny))
                delay(18L)
            }
            tiltDeg = 0f
            if (t.actionKind == "tap" || t.actionKind == "long_press" || t.actionKind == "swipe") {
                ripple.snapTo(0f)
                ripple.animateTo(1f, animationSpec = tween(420, easing = FastOutSlowInEasing))
            }
        }
    }

    // Automatically animate the cursor whenever the real offline agent emits a step!
    LaunchedEffect(latestStep?.index, latestStep?.timestampMs) {
        val step = latestStep ?: return@LaunchedEffect
        if (telemetry?.active == true && (System.currentTimeMillis() - telemetry.updatedAtMs) < 1200L) return@LaunchedEffect
        val mapped = when {
            step.verb == "scroll" || step.verb == "swipe" -> "feed"
            step.verb == "type" || step.verb == "el_type" -> "search"
            step.rawCommand.contains("setting", ignoreCase = true) -> "settings"
            step.rawCommand.contains("message", ignoreCase = true) -> "messages"
            step.rawCommand.contains("music", ignoreCase = true) -> "music"
            step.rawCommand.contains("browser", ignoreCase = true) || step.rawCommand.contains("chrome", ignoreCase = true) -> "browser"
            step.rawCommand.contains("wifi", ignoreCase = true) -> "wifi"
            else -> "settings"
        }
        val target = StageTargets.firstOrNull { it.id == mapped } ?: return@LaunchedEffect
        glideToTarget(target, customBadge = step.verb.replaceFirstChar { it.uppercase() } + " · Live", durationMs = 460)
        if (mapped == "feed") feedOffset = (feedOffset + 1) % 3
        activeApp = target.label
    }

    val feedItems = listOf(
        "Offline AI: Ready for voice & tap commands",
        "Zero sign-in: All actions run locally on device",
        "Safety Gate: Password & bank fields blocked",
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("interactive_cursor_stage"),
        shape = RoundedCornerShape(22.dp),
        color = Color(0xFF0B111A),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF0F1926), Color(0xFF090E16))
                    )
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Top frosted status bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background((if (accessibilityConnected) RiskLow else CyanAccentDark).copy(alpha = pulse))
                    )
                    Text(
                        text = when {
                            accessibilityConnected && isOfflineActive -> "LIVE SCREEN CONTROL · ON"
                            accessibilityConnected -> "SCREEN CONTROL · READY"
                            else -> "ENABLE CONTROL · TAP"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
                        color = if (accessibilityConnected) RiskLow else CyanAccentDark,
                        modifier = if (!accessibilityConnected) Modifier.clickable(onClick = onEnableAccessibility) else Modifier,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color(0xFF162334),
                    border = BorderStroke(1.dp, Color(0xFF283A52)),
                ) {
                    Text(
                        text = caption,
                        style = MonoCodeStyle.copy(fontSize = 10.sp),
                        color = Color(0xFFE6EDF5),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                }
            }

            // Interactive mini Android control surface + animated Canvas AI Arrow Cursor overlay
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF0D141F))
                    .border(1.dp, Color(0xFF1E2B3D), RoundedCornerShape(16.dp)),
            ) {
                // Background simulated Android UI controls
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    // Search bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF16202F))
                            .border(
                                1.dp,
                                if (activeTargetId == "search") CyanAccentDark else Color(0xFF24344B),
                                RoundedCornerShape(12.dp),
                            )
                            .clickable { triggerAction("search") }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = CyanAccentDark, modifier = Modifier.size(16.dp))
                        Text(
                            text = searchText.ifBlank { "Search or type command…" },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (searchText.isNotBlank()) Color.White else Color(0xFF8FA3BA),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Quick toggle row (Wi-Fi / Focus)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        StageToggleTile(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Filled.Wifi,
                            label = "Wi-Fi",
                            active = wifiOn,
                            highlighted = activeTargetId == "wifi",
                            onClick = { triggerAction("wifi") },
                        )
                        StageToggleTile(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Filled.NearMe,
                            label = "Focus",
                            active = focusOn,
                            highlighted = activeTargetId == "focus",
                            onClick = { triggerAction("focus") },
                        )
                    }

                    // App dock row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StageAppTile(Icons.Filled.Settings, "Settings", activeApp == "Settings", activeTargetId == "settings", Modifier.weight(1f)) {
                            triggerAction("settings")
                        }
                        StageAppTile(Icons.Filled.ChatBubbleOutline, "Messages", activeApp == "Messages", activeTargetId == "messages", Modifier.weight(1f)) {
                            triggerAction("messages")
                        }
                        StageAppTile(Icons.Filled.Language, "Browser", activeApp == "Browser", activeTargetId == "browser", Modifier.weight(1f)) {
                            triggerAction("browser")
                        }
                        StageAppTile(Icons.Filled.MusicNote, "Music", activeApp == "Music", activeTargetId == "music", Modifier.weight(1f)) {
                            triggerAction("music")
                        }
                    }

                    // Scrollable mini feed strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF141E2C))
                            .border(
                                1.dp,
                                if (activeTargetId == "feed") CyanAccentDark else Color(0xFF203047),
                                RoundedCornerShape(10.dp),
                            )
                            .clickable { triggerAction("feed") }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = feedItems[feedOffset],
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFD5E1EE),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${feedOffset + 1}/3",
                            style = MonoCodeStyle.copy(fontSize = 10.sp),
                            color = CyanAccentDark,
                        )
                    }
                }

                // Live 3D animated AI arrow cursor Canvas overlay
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val cx = cursorX.value * w
                    val cy = cursorY.value * h
                    val secondaryColor = Color(stylePack.secondaryColor)
                    val shadeColor = Color(stylePack.shadeTintEnd)

                    // 1. Target bounding-box corner brackets
                    val target = StageTargets.firstOrNull { it.id == activeTargetId }
                    if (target != null) {
                        val bw = target.wFrac * w
                        val bh = target.hFrac * h
                        val left = (target.nx * w - bw * 0.5f).coerceAtLeast(4f)
                        val top = (target.ny * h - bh * 0.5f).coerceAtLeast(4f)
                        val right = (left + bw).coerceAtMost(w - 4f)
                        val bottom = (top + bh).coerceAtMost(h - 4f)
                        val rect = Rect(left, top, right, bottom)
                        val cLen = min(14.dp.toPx(), min(rect.width, rect.height) * 0.35f)
                        drawRoundRect(
                            color = accentColor.copy(alpha = 0.14f),
                            topLeft = rect.topLeft,
                            size = Size(rect.width, rect.height),
                            cornerRadius = CornerRadius(10.dp.toPx()),
                        )
                        val stroke = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                        drawLine(accentColor, Offset(left, top + cLen), Offset(left, top), stroke.width)
                        drawLine(accentColor, Offset(left, top), Offset(left + cLen, top), stroke.width)
                        drawLine(accentColor, Offset(right - cLen, top), Offset(right, top), stroke.width)
                        drawLine(accentColor, Offset(right, top), Offset(right, top + cLen), stroke.width)
                        drawLine(accentColor, Offset(left, bottom - cLen), Offset(left, bottom), stroke.width)
                        drawLine(accentColor, Offset(left, bottom), Offset(left + cLen, bottom), stroke.width)
                        drawLine(accentColor, Offset(right - cLen, bottom), Offset(right, bottom), stroke.width)
                        drawLine(accentColor, Offset(right, bottom), Offset(right, bottom - cLen), stroke.width)
                    }

                    // 2. Dual-layer luminous silk trajectory trail
                    if (trail.size >= 2) {
                        for (i in 1 until trail.size) {
                            val frac = i.toFloat() / trail.size.toFloat()
                            val p0 = Offset(trail[i - 1].x * w, trail[i - 1].y * h)
                            val p1 = Offset(trail[i].x * w, trail[i].y * h)
                            drawLine(
                                color = secondaryColor.copy(alpha = frac * 0.30f),
                                start = p0,
                                end = p1,
                                strokeWidth = (4.5f + frac * 7.0f).dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = accentColor.copy(alpha = frac * 0.85f),
                                start = p0,
                                end = p1,
                                strokeWidth = (1.4f + frac * 2.8f).dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    }

                    // 3. Concentric tap ripple burst
                    val rp = ripple.value
                    val pressScale = if (rp < 1f) {
                        when {
                            rp < 0.22f -> 1f - (rp / 0.22f) * 0.16f
                            rp < 0.55f -> 0.84f + ((rp - 0.22f) / 0.33f) * 0.20f
                            else -> 1.04f - ((rp - 0.55f) / 0.45f) * 0.04f
                        }
                    } else 1f
                    if (rp < 1f) {
                        val radius = (6f + rp * 30f).dp.toPx()
                        drawCircle(
                            color = accentColor.copy(alpha = (1f - rp) * 0.28f),
                            radius = radius,
                            center = Offset(cx, cy),
                        )
                        drawCircle(
                            color = accentColor.copy(alpha = (1f - rp) * 0.92f),
                            radius = radius,
                            center = Offset(cx, cy),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                        if (rp > 0.18f) {
                            val rp2 = (rp - 0.18f) / 0.82f
                            drawCircle(
                                color = Color.White.copy(alpha = (1f - rp2) * 0.65f),
                                radius = (4f + rp2 * 22f).dp.toPx(),
                                center = Offset(cx, cy),
                                style = Stroke(width = 1.4.dp.toPx()),
                            )
                        }
                    }

                    // 4. Sculpted 3D faceted AI arrow cursor (exact tip at hotspot 0,0)
                    val s = density
                    val arrow = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(6.6f * s, 26.5f * s)
                        lineTo(11.6f * s, 18.8f * s)
                        lineTo(21.5f * s, 17.4f * s)
                        close()
                    }
                    val extrude = Path().apply {
                        moveTo(0.8f * s, 2.7f * s)
                        lineTo(7.0f * s, 29.0f * s)
                        lineTo(12.2f * s, 21.1f * s)
                        lineTo(21.8f * s, 19.6f * s)
                        lineTo(21.5f * s, 17.4f * s)
                        lineTo(11.6f * s, 18.8f * s)
                        lineTo(6.6f * s, 26.5f * s)
                        close()
                    }
                    val leftBevel = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(6.6f * s, 26.5f * s)
                        lineTo(11.6f * s, 18.8f * s)
                        close()
                    }
                    val rightBevel = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(11.6f * s, 18.8f * s)
                        lineTo(21.5f * s, 17.4f * s)
                        close()
                    }

                    translate(cx, cy) {
                        rotate(tiltDeg, Offset.Zero) {
                            // Ambient glow halo at hotspot tip
                            drawCircle(
                                color = accentColor.copy(alpha = 0.44f * pulse),
                                radius = 12.dp.toPx() * pressScale,
                                center = Offset(2.dp.toPx(), 2.dp.toPx()),
                            )
                            // Two-tier soft elevation drop shadow
                            translate(2.5f * s, 4.8f * s) {
                                drawPath(arrow, color = Color.Black.copy(alpha = 0.28f))
                            }
                            translate(1.6f * s, 3.0f * s) {
                                drawPath(arrow, color = Color.Black.copy(alpha = 0.48f))
                            }
                            // 3D underside thickness wall
                            drawPath(
                                extrude,
                                color = Color(
                                    red = shadeColor.red * 0.42f,
                                    green = shadeColor.green * 0.42f,
                                    blue = shadeColor.blue * 0.48f,
                                ),
                            )
                            // Lit left bevel plane + shaded right bevel plane
                            drawPath(
                                leftBevel,
                                brush = Brush.linearGradient(
                                    colors = listOf(Color.White, Color(stylePack.bodyTintEnd)),
                                    start = Offset.Zero,
                                    end = Offset(12f * s, 26f * s),
                                ),
                            )
                            drawPath(
                                rightBevel,
                                brush = Brush.linearGradient(
                                    colors = listOf(accentColor, shadeColor),
                                    start = Offset.Zero,
                                    end = Offset(21f * s, 19f * s),
                                ),
                            )
                            // Specular spine ridge & rim stroke
                            drawLine(
                                color = Color.White.copy(alpha = 0.92f),
                                start = Offset(0.8f * s, 1.6f * s),
                                end = Offset(11.3f * s, 18.4f * s),
                                strokeWidth = 1.25f * s,
                                cap = StrokeCap.Round,
                            )
                            drawPath(
                                arrow,
                                color = Color(0xFF0B111A),
                                style = Stroke(width = 1.45f * s, join = StrokeJoin.Round),
                            )
                            drawPath(
                                arrow,
                                color = accentColor.copy(alpha = 0.85f),
                                style = Stroke(width = 0.85f * s, join = StrokeJoin.Round),
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 1.4f * s,
                                center = Offset(1.1f * s, 1.8f * s),
                            )
                        }
                    }
                }
            }

            // One-tap interactive controls row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = accentColor,
                    modifier = Modifier
                        .clickable { runFullDemo() }
                        .testTag("cursor_stage_run_demo"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color(0xFF002D2A), modifier = Modifier.size(16.dp))
                        Text(
                            text = if (demoRunning) "Running…" else "Run Demo",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color(0xFF002D2A),
                        )
                    }
                }
                OutlinedButton(
                    onClick = onLaunchSystemCursor,
                    modifier = Modifier.testTag("cursor_stage_over_apps"),
                ) {
                    Icon(Icons.Filled.NearMe, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Test Cursor (YT)", style = MaterialTheme.typography.labelMedium)
                }
                listOf("wifi" to "Wi-Fi", "settings" to "Settings", "feed" to "Scroll").forEach { (id, lbl) ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0xFF162231),
                        border = BorderStroke(1.dp, Color(0xFF283A52)),
                        modifier = Modifier.clickable { triggerAction(id) },
                    ) {
                        Text(
                            text = lbl,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFFDDE7F2),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StageToggleTile(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    active: Boolean,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) CyanAccentDark.copy(alpha = 0.20f) else Color(0xFF16202F))
            .border(
                1.dp,
                when {
                    highlighted -> CyanAccentDark
                    active -> CyanAccentDark.copy(alpha = 0.5f)
                    else -> Color(0xFF24344B)
                },
                RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) CyanAccentDark else Color(0xFF8FA3BA),
            modifier = Modifier.size(18.dp),
        )
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
            Text(
                text = if (active) "On" else "Off",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = if (active) CyanAccentDark else Color(0xFF7B90A8),
            )
        }
    }
}

@Composable
private fun StageAppTile(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .height(58.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Color(0xFF1C2E43) else Color(0xFF16202F))
            .border(
                1.dp,
                when {
                    highlighted -> CyanAccentDark
                    selected -> CyanAccentDark.copy(alpha = 0.55f)
                    else -> Color(0xFF24344B)
                },
                RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected || highlighted) CyanAccentDark else Color(0xFFBDD0E4),
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = Color(0xFFD5E1EE),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
