package com.example.platform.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import com.example.core.logging.SanitizedLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

/**
 * Native Android 3D AI arrow cursor overlay for Freefall.
 *
 * Uses a full-screen, non-touch-blocking transparent canvas attached via
 * `TYPE_ACCESSIBILITY_OVERLAY` (preferred — works seamlessly over any app with
 * zero extra overlay permission popup) or `TYPE_APPLICATION_OVERLAY` when
 * "Display over other apps" is granted.
 *
 * Renders an original multi-facet 3D-shaded arrow cursor with underside
 * extrusion, specular ridge highlight, dynamic elevation shadow, press-down
 * spring scaling, dual-layer motion trail, tap ripple rings, glowing target
 * lock brackets, breathing screen-edge aura, and a live voice-to-text HUD pill.
 */
enum class CursorStylePack(
    val id: String,
    val displayName: String,
    val primaryColor: Int,
    val secondaryColor: Int,
    val bodyTintEnd: Int,
    val shadeTintEnd: Int,
    val badgeBorderColor: Int,
    val subtitle: String,
) {
    AURORA_3D(
        id = "aurora_3d",
        displayName = "Aurora 3D",
        primaryColor = Color.rgb(0, 229, 209),
        secondaryColor = Color.rgb(138, 110, 255),
        bodyTintEnd = Color.rgb(212, 248, 255),
        shadeTintEnd = Color.rgb(26, 134, 168),
        badgeBorderColor = Color.argb(225, 0, 229, 209),
        subtitle = "Prism bevel · 3D shadow · Silk trail",
    ),
    OBSIDIAN_CHROME(
        id = "obsidian_chrome",
        displayName = "Obsidian Chrome",
        primaryColor = Color.rgb(16, 224, 152),
        secondaryColor = Color.rgb(226, 232, 240),
        bodyTintEnd = Color.rgb(232, 250, 242),
        shadeTintEnd = Color.rgb(24, 98, 78),
        badgeBorderColor = Color.argb(225, 16, 224, 152),
        subtitle = "Sculpted chrome · Emerald pulse",
    ),
    NOVA_RETICLE(
        id = "nova_reticle",
        displayName = "Nova Reticle",
        primaryColor = Color.rgb(56, 189, 248),
        secondaryColor = Color.rgb(245, 158, 11),
        bodyTintEnd = Color.rgb(219, 238, 254),
        shadeTintEnd = Color.rgb(28, 102, 178),
        badgeBorderColor = Color.argb(225, 56, 189, 248),
        subtitle = "Precision crest · Amber brackets",
    );

    companion object {
        fun fromId(id: String?): CursorStylePack =
            entries.firstOrNull { it.id == id } ?: AURORA_3D
    }
}

data class CursorTelemetry(
    val active: Boolean = false,
    val normX: Float = 0.5f,
    val normY: Float = 0.45f,
    val pixelX: Int = 0,
    val pixelY: Int = 0,
    val label: String = "Idle",
    val actionKind: String = "idle",
    val sessionRunning: Boolean = false,
    val updatedAtMs: Long = 0L,
)

object AgentCursorOverlay {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var cursorView: AgentCursorView? = null
    private var isAccessibilityAttached = false

    private val _isVisible = MutableStateFlow(false)
    val isVisible: StateFlow<Boolean> = _isVisible.asStateFlow()

    private val _isEnabled = MutableStateFlow(true)
    val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

    private val _stylePack = MutableStateFlow(CursorStylePack.AURORA_3D)
    val stylePack: StateFlow<CursorStylePack> = _stylePack.asStateFlow()

    private val _telemetry = MutableStateFlow(CursorTelemetry())
    val telemetry: StateFlow<CursorTelemetry> = _telemetry.asStateFlow()

    private val autoHideRunnable = Runnable {
        if (!_telemetry.value.sessionRunning && cursorView?.isVoiceHudShowing() != true) {
            cursorView?.fadeOut()
            _isVisible.value = false
            _telemetry.value = _telemetry.value.copy(active = false, label = "Idle", actionKind = "idle")
        }
    }

    private val hideVoiceHudRunnable = Runnable {
        cursorView?.hideVoiceHud()
        if (!_telemetry.value.sessionRunning) {
            scheduleAutoHide(1400L)
        }
    }

    fun setEnabled(enabled: Boolean) {
        _isEnabled.value = enabled
        if (!enabled) hide()
    }

    fun setStylePack(pack: CursorStylePack) {
        _stylePack.value = pack
        mainHandler.post {
            cursorView?.applyStyle(pack)
        }
    }

    fun showVoiceHud(context: Context, transcript: String, isListening: Boolean) {
        if (!_isEnabled.value) return
        ensureAttachedForShow(context) { view ->
            view.visibility = View.VISIBLE
            _isVisible.value = true
            mainHandler.removeCallbacks(autoHideRunnable)
            mainHandler.removeCallbacks(hideVoiceHudRunnable)
            view.applyStyle(_stylePack.value)
            view.showVoiceHud(transcript, isListening)
            if (!isListening) {
                mainHandler.postDelayed(hideVoiceHudRunnable, 2600L)
            }
        }
    }

    fun hideVoiceHud() {
        mainHandler.post {
            mainHandler.removeCallbacks(hideVoiceHudRunnable)
            cursorView?.hideVoiceHud()
        }
    }

    /** Keeps a crisp subtle live indicator active across all apps while TRB Flow is actively controlling the phone. */
    fun setSessionActive(context: Context, active: Boolean, statusLabel: String = "AI Active") {
        _telemetry.value = _telemetry.value.copy(
            sessionRunning = active,
            active = active || _telemetry.value.active,
            label = if (active) statusLabel else "Idle",
            actionKind = if (active) "session" else "idle",
            updatedAtMs = System.currentTimeMillis(),
        )
        if (!_isEnabled.value) return
        if (active) {
            ensureAttachedForShow(context) { view ->
                view.visibility = View.VISIBLE
                _isVisible.value = true
                mainHandler.removeCallbacks(autoHideRunnable)
                view.setControlBorderActive(true)
                view.showBadgeOnly(statusLabel)
            }
        } else {
            mainHandler.post {
                cursorView?.setControlBorderActive(false)
                scheduleAutoHide(1800L)
            }
        }
    }

    /** Preferred attach path: call from AccessibilityService.onServiceConnected(). */
    fun attachToAccessibilityService(context: Context): Boolean {
        return attachInternal(context, useAccessibilityLayer = true)
    }

    /** Fallback attach path: call from FloatingOverlayService or in-app Preview. */
    fun attachWithOverlayPermission(context: Context): Boolean {
        if (!Settings.canDrawOverlays(context)) return false
        return attachInternal(context.applicationContext ?: context, useAccessibilityLayer = false)
    }

    fun detach() {
        mainHandler.post {
            mainHandler.removeCallbacks(autoHideRunnable)
            mainHandler.removeCallbacks(hideVoiceHudRunnable)
            val v = cursorView
            cursorView = null
            if (v != null) {
                v.cancelAnimations()
                runCatching { windowManager?.removeViewImmediate(v) }
                    .onFailure { runCatching { windowManager?.removeView(v) } }
            }
            windowManager = null
            isAccessibilityAttached = false
            _isVisible.value = false
        }
    }

    fun hide() {
        mainHandler.post {
            mainHandler.removeCallbacks(autoHideRunnable)
            mainHandler.removeCallbacks(hideVoiceHudRunnable)
            cursorView?.setControlBorderActive(false)
            cursorView?.hideVoiceHud()
            cursorView?.fadeOut()
            _isVisible.value = false
            _telemetry.value = _telemetry.value.copy(active = false, sessionRunning = false, label = "Idle", actionKind = "idle")
        }
    }

    /** Smoothly glides the arrow cursor to (x, y) and triggers a tap ripple, target box highlight, & action badge. */
    fun moveToAndTap(
        context: Context,
        x: Float,
        y: Float,
        label: String = "Tap",
        longPress: Boolean = false,
        targetRect: RectF? = null,
        autoHideMs: Long = 3500L,
        durationOverrideMs: Long? = null,
    ): Long {
        val dm = context.resources.displayMetrics
        val w = dm.widthPixels.toFloat().coerceAtLeast(1f)
        val h = dm.heightPixels.toFloat().coerceAtLeast(1f)
        val curPx = _telemetry.value.pixelX.toFloat().takeIf { it > 0f } ?: (w * 0.5f)
        val curPy = _telemetry.value.pixelY.toFloat().takeIf { it > 0f } ?: (h * 0.45f)
        val estDist = hypot(x - curPx, y - curPy)
        val estDur = durationOverrideMs ?: (340L + (estDist * 0.36f).toLong()).coerceIn(360L, 680L)

        _telemetry.value = _telemetry.value.copy(
            active = true,
            normX = (x / w).coerceIn(0f, 1f),
            normY = (y / h).coerceIn(0f, 1f),
            pixelX = x.toInt(),
            pixelY = y.toInt(),
            label = label,
            actionKind = if (longPress) "long_press" else "tap",
            updatedAtMs = System.currentTimeMillis(),
        )
        if (!_isEnabled.value) return 0L
        ensureAttachedForShow(context) { view ->
            _isVisible.value = true
            view.setTargetHighlight(targetRect)
            view.animateTo(x, y, label = label, rippleAfter = true, longPress = longPress, durationOverrideMs = estDur)
            scheduleAutoHide(autoHideMs)
        }
        return estDur
    }

    /** Animates the arrow sweeping along a swipe or scroll path. */
    fun animateSwipe(
        context: Context,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        durationMs: Long,
        label: String = "Swipe",
        autoHideMs: Long = 3200L,
    ) {
        val dm = context.resources.displayMetrics
        val w = dm.widthPixels.toFloat().coerceAtLeast(1f)
        val h = dm.heightPixels.toFloat().coerceAtLeast(1f)
        _telemetry.value = _telemetry.value.copy(
            active = true,
            normX = (x2 / w).coerceIn(0f, 1f),
            normY = (y2 / h).coerceIn(0f, 1f),
            pixelX = x2.toInt(),
            pixelY = y2.toInt(),
            label = label,
            actionKind = "swipe",
            updatedAtMs = System.currentTimeMillis(),
        )
        if (!_isEnabled.value) return
        ensureAttachedForShow(context) { view ->
            _isVisible.value = true
            view.setTargetHighlight(null)
            view.animateSwipe(x1, y1, x2, y2, durationMs.coerceIn(240L, 1600L), label)
            scheduleAutoHide(autoHideMs + durationMs)
        }
    }

    /** Shows a brief status pill at the cursor's current location (e.g. "Back", "Home", "Opening Settings…"). */
    fun showStatus(context: Context, label: String, autoHideMs: Long = 2800L) {
        _telemetry.value = _telemetry.value.copy(
            active = true,
            label = label,
            actionKind = "status",
            updatedAtMs = System.currentTimeMillis(),
        )
        if (!_isEnabled.value) return
        ensureAttachedForShow(context) { view ->
            _isVisible.value = true
            view.showBadgeOnly(label)
            scheduleAutoHide(autoHideMs)
        }
    }

    /**
     * Plays a smooth live demo showing the AI arrow cursor gliding across the phone,
     * tapping points with cyan ripple rings, and performing a scroll gesture.
     */
    fun runDemoTour(context: Context, onUnavailable: (() -> Unit)? = null) {
        if (!_isEnabled.value) _isEnabled.value = true
        mainHandler.post {
            val ready = cursorView != null ||
                (isAccessibilityAttached) ||
                (Settings.canDrawOverlays(context) && attachInternalSync(context, useAccessibilityLayer = false))

            val view = cursorView
            if (!ready || view == null) {
                onUnavailable?.invoke()
                return@post
            }

            val dm = context.resources.displayMetrics
            val w = dm.widthPixels.toFloat().coerceAtLeast(360f)
            val h = dm.heightPixels.toFloat().coerceAtLeast(640f)

            _isVisible.value = true
            mainHandler.removeCallbacks(autoHideRunnable)

            view.animateTo(w * 0.50f, h * 0.24f, label = "AI Cursor Ready", rippleAfter = true)
            mainHandler.postDelayed({
                view.animateTo(w * 0.78f, h * 0.42f, label = "Target", rippleAfter = true)
            }, 900L)
            mainHandler.postDelayed({
                view.animateSwipe(w * 0.50f, h * 0.70f, w * 0.50f, h * 0.34f, 650L, "Scroll ↓")
            }, 1850L)
            mainHandler.postDelayed({
                view.animateTo(w * 0.26f, h * 0.58f, label = "Tap", rippleAfter = true)
            }, 2800L)
            mainHandler.postDelayed({
                view.fadeOut()
                _isVisible.value = false
            }, 4400L)
        }
    }

    private fun scheduleAutoHide(delayMs: Long) {
        mainHandler.removeCallbacks(autoHideRunnable)
        if (delayMs > 0L) {
            mainHandler.postDelayed(autoHideRunnable, delayMs)
        }
    }

    private fun ensureAttachedForShow(context: Context, block: (AgentCursorView) -> Unit) {
        val safeAppCtx = context.applicationContext ?: context
        mainHandler.post {
            val existing = cursorView
            if (existing != null) {
                existing.visibility = View.VISIBLE
                block(existing)
                return@post
            }
            val axService = com.example.platform.accessibility.FreefallAccessibilityService.instance
            if (axService != null && attachInternalSync(axService, useAccessibilityLayer = true)) {
                cursorView?.let {
                    it.visibility = View.VISIBLE
                    block(it)
                }
                return@post
            }
            if (Settings.canDrawOverlays(safeAppCtx) && attachInternalSync(safeAppCtx, useAccessibilityLayer = false)) {
                cursorView?.let {
                    it.visibility = View.VISIBLE
                    block(it)
                }
            }
        }
    }

    private fun attachInternal(context: Context, useAccessibilityLayer: Boolean): Boolean {
        var result = false
        if (Looper.myLooper() == Looper.getMainLooper()) {
            result = attachInternalSync(context, useAccessibilityLayer)
        } else {
            mainHandler.post { attachInternalSync(context, useAccessibilityLayer) }
            result = true
        }
        return result
    }

    private fun isEmulatorEnvironment(): Boolean {
        val fp = Build.FINGERPRINT.lowercase()
        val model = Build.MODEL.lowercase()
        val hw = Build.HARDWARE.lowercase()
        return fp.contains("generic") || fp.contains("emulator") || fp.contains("sdk_gphone") ||
            model.contains("emulator") || model.contains("sdk_gphone") || hw.contains("ranchu") || hw.contains("goldfish")
    }

    @SuppressLint("RtlHardcoded")
    private fun attachInternalSync(context: Context, useAccessibilityLayer: Boolean): Boolean {
        if (cursorView != null) {
            if (useAccessibilityLayer && !isAccessibilityAttached) {
                runCatching { windowManager?.removeViewImmediate(cursorView) }
                cursorView = null
            } else {
                return true
            }
        }

        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return false
        val layerType = when {
            useAccessibilityLayer -> WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else -> {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
        }

        // Avoid FLAG_LAYOUT_NO_LIMITS + forced FLAG_HARDWARE_ACCELERATED which cause SwiftShader/emulator blackouts
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            layerType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val view = AgentCursorView(context, _stylePack.value).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setWillNotDraw(false)
            // Software layer on emulators prevents full-screen hardware texture black-frame glitches
            if (isEmulatorEnvironment()) {
                setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            }
            visibility = View.GONE
        }
        return runCatching {
            wm.addView(view, params)
            windowManager = wm
            cursorView = view
            isAccessibilityAttached = useAccessibilityLayer
            SanitizedLogger.i(
                "AgentCursor",
                "Attached AI arrow cursor (${if (useAccessibilityLayer) "Accessibility" else "Overlay"} layer)."
            )
            true
        }.onFailure { e ->
            SanitizedLogger.w("AgentCursor", "Could not attach cursor overlay: ${e.message}")
        }.getOrDefault(false)
    }

    /**
     * Hardware-accelerated Canvas drawing the precision AI arrow pointer,
     * fading trajectory trail, click ripple pulses, and floating status pill.
     */
    private class AgentCursorView(
        context: Context,
        initialStyle: CursorStylePack = CursorStylePack.AURORA_3D,
    ) : View(context) {

        private val density = context.resources.displayMetrics.density
        private fun dp(value: Float): Float = value * density

        private var style: CursorStylePack = initialStyle
        private var cursorX = context.resources.displayMetrics.widthPixels * 0.5f
        private var cursorY = context.resources.displayMetrics.heightPixels * 0.45f
        private var viewAlpha = 0f
        private var actionLabel = ""
        private var tiltDeg = 0f
        private var liftFactor = 0f // 0 = resting on screen, 1 = lifted while gliding
        private var pressScale = 1f // 1.0 = normal, 0.84 = pressed into glass

        private var rippleX = 0f
        private var rippleY = 0f
        private var rippleProgress = 1f
        private var rippleIsLongPress = false

        private var highlightRect: RectF? = null
        private var controlBorderActive = false
        private var voiceHudText = ""
        private var voiceHudVisible = false
        private var voiceHudListening = false
        private var auraPhase = 0f

        private val trailPoints = ArrayDeque<Pair<Float, Float>>(24)

        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(145, 0, 229, 209)
            style = Paint.Style.STROKE
            strokeWidth = dp(4f)
        }

        private val reticlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(170, 0, 229, 209)
            style = Paint.Style.STROKE
            strokeWidth = dp(1.4f)
        }

        private val voiceBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        private val voicePillRect = RectF()
        private var auraAnimator: ValueAnimator? = null
        private var moveAnimator: ValueAnimator? = null
        private var rippleAnimator: ValueAnimator? = null
        private var fadeAnimator: ValueAnimator? = null

        private val arrowPath = Path()
        private val arrowExtrudePath = Path()
        private val arrowLeftBevelPath = Path()
        private val arrowRightBevelPath = Path()
        private val pillRect = RectF()

        private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 2, 6, 14)
            style = Paint.Style.FILL
        }
        private val shadowWidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(62, 2, 6, 14)
            style = Paint.Style.FILL
        }
        private val extrudePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(12, 20, 34)
            style = Paint.Style.FILL
        }
        private val rightBevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val crestPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = dp(1.35f)
            strokeCap = Paint.Cap.ROUND
        }
        private val trailGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 0, 229, 209)
            style = Paint.Style.FILL
        }

        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(11, 17, 26)
            style = Paint.Style.STROKE
            strokeWidth = dp(2.0f)
            strokeJoin = Paint.Join.ROUND
        }

        private val cyanStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 229, 209)
            style = Paint.Style.STROKE
            strokeWidth = dp(1.2f)
            strokeJoin = Paint.Join.ROUND
        }

        private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        private val facetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(230, 0, 229, 209)
            style = Paint.Style.FILL
        }

        private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }

        private val rippleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        private val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(232, 11, 17, 26)
            style = Paint.Style.FILL
        }

        private val pillBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(210, 0, 229, 209)
            style = Paint.Style.STROKE
            strokeWidth = dp(1.2f)
        }

        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 229, 209)
            style = Paint.Style.FILL
        }

        private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = dp(11.5f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        private val bracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 0, 229, 209)
            style = Paint.Style.STROKE
            strokeWidth = dp(2.4f)
            strokeCap = Paint.Cap.ROUND
        }

        private val highlightFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(38, 0, 229, 209)
            style = Paint.Style.FILL
        }

        init {
            // Sculpted 3D faceted arrow pointer with exact click hotspot at (0, 0)
            arrowPath.apply {
                moveTo(0f, 0f)
                lineTo(dp(7.2f), dp(29f))
                lineTo(dp(12.6f), dp(20.6f))
                lineTo(dp(23.5f), dp(19.0f))
                close()
            }
            // Underside extrusion lip giving real 3D physical thickness
            arrowExtrudePath.apply {
                moveTo(dp(0.8f), dp(3.0f))
                lineTo(dp(7.6f), dp(31.8f))
                lineTo(dp(13.2f), dp(23.1f))
                lineTo(dp(23.8f), dp(21.4f))
                lineTo(dp(23.5f), dp(19.0f))
                lineTo(dp(12.6f), dp(20.6f))
                lineTo(dp(7.2f), dp(29f))
                close()
            }
            // Lit left bevel plane (key light from top-left)
            arrowLeftBevelPath.apply {
                moveTo(0f, 0f)
                lineTo(dp(7.2f), dp(29f))
                lineTo(dp(12.6f), dp(20.6f))
                close()
            }
            // Shaded right bevel plane (cool depth falloff)
            arrowRightBevelPath.apply {
                moveTo(0f, 0f)
                lineTo(dp(12.6f), dp(20.6f))
                lineTo(dp(23.5f), dp(19.0f))
                close()
            }
            applyStyle(initialStyle)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        fun applyStyle(pack: CursorStylePack) {
            style = pack
            val p = pack.primaryColor
            val pr = Color.red(p)
            val pg = Color.green(p)
            val pb = Color.blue(p)
            facetPaint.shader = LinearGradient(
                0f, 0f, dp(13f), dp(28f),
                Color.WHITE,
                pack.bodyTintEnd,
                Shader.TileMode.CLAMP,
            )
            rightBevelPaint.shader = LinearGradient(
                0f, 0f, dp(23f), dp(21f),
                p,
                pack.shadeTintEnd,
                Shader.TileMode.CLAMP,
            )
            extrudePaint.color = Color.rgb(
                (Color.red(pack.shadeTintEnd) * 0.42f).toInt(),
                (Color.green(pack.shadeTintEnd) * 0.42f).toInt(),
                (Color.blue(pack.shadeTintEnd) * 0.48f).toInt(),
            )
            cyanStrokePaint.color = Color.argb(210, pr, pg, pb)
            glowPaint.color = Color.argb(135, pr, pg, pb)
            reticlePaint.color = Color.argb(185, pr, pg, pb)
            pillBorderPaint.color = pack.badgeBorderColor
            dotPaint.color = p
            bracketPaint.color = Color.argb(240, pr, pg, pb)
            highlightFillPaint.color = Color.argb(40, pr, pg, pb)
            bodyPaint.shader = LinearGradient(
                0f, 0f, dp(24f), dp(29f),
                Color.WHITE,
                pack.bodyTintEnd,
                Shader.TileMode.CLAMP,
            )
            if (width > 0 && height > 0) {
                borderPaint.shader = LinearGradient(
                    0f, 0f, width.toFloat(), height.toFloat(),
                    pack.primaryColor,
                    pack.secondaryColor,
                    Shader.TileMode.CLAMP,
                )
            }
            invalidate()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (w > 0 && h > 0) {
                borderPaint.shader = LinearGradient(
                    0f, 0f, w.toFloat(), h.toFloat(),
                    style.primaryColor,
                    style.secondaryColor,
                    Shader.TileMode.CLAMP,
                )
            }
        }

        override fun onDetachedFromWindow() {
            cancelAnimations()
            super.onDetachedFromWindow()
        }

        fun isVoiceHudShowing(): Boolean = voiceHudVisible

        fun showVoiceHud(text: String, isListening: Boolean) {
            visibility = VISIBLE
            voiceHudText = text
            voiceHudVisible = true
            voiceHudListening = isListening
            fadeIn()
            updateAuraAnimatorState()
            invalidate()
        }

        fun hideVoiceHud() {
            voiceHudVisible = false
            voiceHudListening = false
            voiceHudText = ""
            updateAuraAnimatorState()
            if (viewAlpha <= 0.01f && !controlBorderActive) {
                visibility = GONE
            } else {
                invalidate()
            }
        }

        private fun updateAuraAnimatorState() {
            val needAura = controlBorderActive || voiceHudListening
            if (needAura && auraAnimator?.isRunning != true) {
                auraAnimator?.cancel()
                auraAnimator = ValueAnimator.ofFloat(0f, (Math.PI * 2.0).toFloat()).apply {
                    duration = 2200L
                    repeatCount = ValueAnimator.INFINITE
                    addUpdateListener {
                        auraPhase = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            } else if (!needAura && auraAnimator != null) {
                auraAnimator?.cancel()
                auraAnimator = null
            }
        }

        fun setControlBorderActive(active: Boolean) {
            controlBorderActive = active
            if (active) visibility = VISIBLE
            updateAuraAnimatorState()
            if (!active && viewAlpha <= 0.01f && !voiceHudVisible) {
                visibility = GONE
            } else {
                invalidate()
            }
        }

        fun animateTo(
            targetX: Float,
            targetY: Float,
            label: String,
            rippleAfter: Boolean,
            longPress: Boolean = false,
            durationOverrideMs: Long? = null,
        ) {
            visibility = VISIBLE
            actionLabel = label
            fadeIn()
            moveAnimator?.cancel()

            val startX = cursorX
            val startY = cursorY
            val dx = targetX - startX
            val dy = targetY - startY
            val dist = hypot(dx, dy)
            val dur = durationOverrideMs ?: (240L + (dist * 0.30f).toLong()).coerceIn(260L, 560L)
            val targetTilt = (atan2(dx.toDouble(), (-dy).toDouble()).toFloat() * 0.12f)
                .coerceIn(-10f, 10f)

            trailPoints.clear()
            moveAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = dur
                interpolator = PathInterpolator(0.4f, 0.0f, 0.2f, 1.0f)
                addUpdateListener { anim ->
                    val t = anim.animatedValue as Float
                    // Slight smooth quadratic bow for natural human-like agent motion
                    val arc = (1f - t) * t * dp(18f)
                    val perpX = if (dist > 1f) (-dy / dist) * arc else 0f
                    val perpY = if (dist > 1f) (dx / dist) * arc else 0f

                    cursorX = startX + dx * t + perpX
                    cursorY = startY + dy * t + perpY
                    liftFactor = kotlin.math.sin(t * Math.PI).toFloat()
                    tiltDeg = targetTilt * (1f - t)
                    recordTrail(cursorX, cursorY)

                    if (t >= 0.99f && rippleAfter) {
                        liftFactor = 0f
                        rippleAfterOnce(targetX, targetY, longPress)
                    }
                    invalidate()
                }
                start()
            }
        }

        private var lastRippleStamp = 0L
        private fun rippleAfterOnce(x: Float, y: Float, longPress: Boolean) {
            val now = android.os.SystemClock.uptimeMillis()
            if (now - lastRippleStamp < 180L) return
            lastRippleStamp = now
            triggerRipple(x, y, longPress)
        }

        fun animateSwipe(
            x1: Float,
            y1: Float,
            x2: Float,
            y2: Float,
            durationMs: Long,
            label: String,
        ) {
            visibility = VISIBLE
            actionLabel = label
            fadeIn()
            moveAnimator?.cancel()
            cursorX = x1
            cursorY = y1
            trailPoints.clear()
            recordTrail(x1, y1)
            triggerRipple(x1, y1, longPress = false)

            moveAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = durationMs
                interpolator = PathInterpolator(0.4f, 0.0f, 0.2f, 1.0f)
                addUpdateListener { anim ->
                    val t = anim.animatedValue as Float
                    cursorX = x1 + (x2 - x1) * t
                    cursorY = y1 + (y2 - y1) * t
                    recordTrail(cursorX, cursorY)
                    if (t >= 0.99f) {
                        rippleAfterOnce(x2, y2, longPress = false)
                    }
                    invalidate()
                }
                start()
            }
        }

        fun setTargetHighlight(rect: RectF?) {
            highlightRect = rect?.let { RectF(it) }
            invalidate()
        }

        fun showBadgeOnly(label: String) {
            visibility = VISIBLE
            actionLabel = label
            highlightRect = null
            fadeIn()
            invalidate()
        }

        private fun triggerRipple(x: Float, y: Float, longPress: Boolean) {
            rippleX = x
            rippleY = y
            rippleIsLongPress = longPress
            rippleAnimator?.cancel()
            rippleAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = if (longPress) 760L else 540L
                interpolator = DecelerateInterpolator()
                addUpdateListener { anim ->
                    val p = anim.animatedValue as Float
                    rippleProgress = p
                    pressScale = when {
                        p < 0.22f -> 1f - (p / 0.22f) * 0.16f
                        p < 0.55f -> 0.84f + ((p - 0.22f) / 0.33f) * 0.20f
                        else -> 1.04f - ((p - 0.55f) / 0.45f) * 0.04f
                    }
                    invalidate()
                }
                start()
            }
        }

        private fun fadeIn() {
            visibility = VISIBLE
            if (viewAlpha >= 0.98f) return
            fadeAnimator?.cancel()
            fadeAnimator = ValueAnimator.ofFloat(viewAlpha, 1f).apply {
                duration = 160L
                addUpdateListener {
                    viewAlpha = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        fun fadeOut() {
            if (viewAlpha <= 0.01f) {
                trailPoints.clear()
                if (!controlBorderActive && !voiceHudVisible) visibility = GONE
                return
            }
            fadeAnimator?.cancel()
            fadeAnimator = ValueAnimator.ofFloat(viewAlpha, 0f).apply {
                duration = 260L
                addUpdateListener {
                    viewAlpha = it.animatedValue as Float
                    if (viewAlpha <= 0.01f) {
                        trailPoints.clear()
                        if (!controlBorderActive && !voiceHudVisible) visibility = GONE
                    }
                    invalidate()
                }
                start()
            }
        }

        fun cancelAnimations() {
            moveAnimator?.cancel()
            rippleAnimator?.cancel()
            fadeAnimator?.cancel()
            auraAnimator?.cancel()
            auraAnimator = null
        }

        private val maxTrailPoints: Int = com.example.core.diagnostics.DevicePerformanceProfileSelector
            .detect(context)
            .cursorTrailPoints

        private fun recordTrail(x: Float, y: Float) {
            if (trailPoints.size >= maxTrailPoints) trailPoints.removeFirst()
            trailPoints.addLast(x to y)
        }

        override fun onDraw(canvas: Canvas) {
            if (viewAlpha <= 0.01f && !controlBorderActive && !voiceHudVisible) return
            runCatching {
                drawOverlayContent(canvas)
            }.onFailure { err ->
                SanitizedLogger.w("AgentCursor", "Safe draw recovery: ${err.message}")
            }
        }

        private fun drawOverlayContent(canvas: Canvas) {
            val master = (viewAlpha * 255f).toInt().coerceIn(0, 255)
            val pColor = style.primaryColor
            val pr = Color.red(pColor)
            val pg = Color.green(pColor)
            val pb = Color.blue(pColor)
            val sColor = style.secondaryColor

            // -1. Breathing screen-edge aura while listening or controlling (shader cached in onSizeChanged)
            if (controlBorderActive || voiceHudListening) {
                val pulse = 0.65f + 0.35f * kotlin.math.sin(auraPhase.toDouble()).toFloat()
                borderPaint.strokeWidth = dp(3.5f + 2.5f * pulse)
                borderPaint.alpha = (155f * pulse).toInt().coerceIn(55, 220)
                canvas.drawRoundRect(dp(2f), dp(2f), width - dp(2f), height - dp(2f), dp(26f), dp(26f), borderPaint)
            }

            // -0.5. Floating live offline voice-to-text HUD pill (top center)
            if (voiceHudVisible && voiceHudText.isNotBlank()) {
                val display = if (voiceHudText.length > 44) "…" + voiceHudText.takeLast(42) else voiceHudText
                val textW = labelPaint.measureText(display)
                val barZoneW = if (voiceHudListening) dp(24f) else dp(12f)
                val vPillW = (barZoneW + textW + dp(28f)).coerceAtMost(width - dp(32f))
                val vPillH = dp(36f)
                val vx = (width - vPillW) * 0.5f
                val vy = dp(46f)
                voicePillRect.set(vx, vy, vx + vPillW, vy + vPillH)
                val r = vPillH * 0.5f
                pillBgPaint.alpha = 236
                pillBorderPaint.alpha = 230
                canvas.drawRoundRect(voicePillRect, r, r, pillBgPaint)
                canvas.drawRoundRect(voicePillRect, r, r, pillBorderPaint)

                if (voiceHudListening) {
                    val baseX = vx + dp(14f)
                    val cyBar = vy + vPillH * 0.5f
                    for (i in 0..3) {
                        val wave = kotlin.math.abs(kotlin.math.sin((auraPhase + i * 0.85f).toDouble())).toFloat()
                        val bh = dp(5f + wave * 12f)
                        voiceBarPaint.color = if (i % 2 == 0) pColor else sColor
                        canvas.drawRoundRect(
                            baseX + i * dp(5f),
                            cyBar - bh * 0.5f,
                            baseX + i * dp(5f) + dp(3f),
                            cyBar + bh * 0.5f,
                            dp(1.5f),
                            dp(1.5f),
                            voiceBarPaint,
                        )
                    }
                } else {
                    dotPaint.alpha = 255
                    canvas.drawCircle(vx + dp(16f), vy + vPillH * 0.5f, dp(4f), dotPaint)
                }
                labelPaint.alpha = 255
                val ty = vy + vPillH * 0.5f - (labelPaint.descent() + labelPaint.ascent()) * 0.5f
                canvas.drawText(display, vx + dp(14f) + barZoneW, ty, labelPaint)
            }

            // 0. Glowing target bounding-box lock brackets
            highlightRect?.let { r ->
                val pad = dp(4f)
                val l = r.left - pad
                val t = r.top - pad
                val ri = r.right + pad
                val b = r.bottom + pad
                val cornerLen = min(dp(16f), min((ri - l) * 0.35f, (b - t) * 0.35f))
                highlightFillPaint.alpha = (38 * viewAlpha).toInt()
                canvas.drawRoundRect(l, t, ri, b, dp(10f), dp(10f), highlightFillPaint)
                bracketPaint.alpha = (235 * viewAlpha).toInt()
                canvas.drawLine(l, t + cornerLen, l, t, bracketPaint)
                canvas.drawLine(l, t, l + cornerLen, t, bracketPaint)
                canvas.drawLine(ri - cornerLen, t, ri, t, bracketPaint)
                canvas.drawLine(ri, t, ri, t + cornerLen, bracketPaint)
                canvas.drawLine(l, b - cornerLen, l, b, bracketPaint)
                canvas.drawLine(l, b, l + cornerLen, b, bracketPaint)
                canvas.drawLine(ri - cornerLen, b, ri, b, bracketPaint)
                canvas.drawLine(ri, b, ri, b - cornerLen, bracketPaint)
            }

            // 1. Dual-layer silk trajectory ribbon (soft outer aura + sharp inner filament)
            if (trailPoints.size >= 2) {
                var prev = trailPoints.first()
                var idx = 0
                val count = trailPoints.size
                val sr = Color.red(sColor)
                val sg = Color.green(sColor)
                val sb = Color.blue(sColor)
                for (pt in trailPoints) {
                    if (idx > 0) {
                        val frac = idx.toFloat() / count.toFloat()
                        trailGlowPaint.color = Color.argb((frac * 65f * viewAlpha).toInt(), sr, sg, sb)
                        trailGlowPaint.strokeWidth = dp(4.5f + frac * 7.5f)
                        canvas.drawLine(prev.first, prev.second, pt.first, pt.second, trailGlowPaint)
                        trailPaint.color = Color.argb((frac * 195f * viewAlpha).toInt(), pr, pg, pb)
                        trailPaint.strokeWidth = dp(1.4f + frac * 2.8f)
                        canvas.drawLine(prev.first, prev.second, pt.first, pt.second, trailPaint)
                    }
                    prev = pt
                    idx++
                }
            }

            // 2. Concentric tap / long-press ripple burst at exact hotspot
            if (rippleProgress < 1f) {
                val p = rippleProgress
                val maxR = if (rippleIsLongPress) dp(44f) else dp(32f)
                val r = dp(6f) + maxR * p
                val alpha = ((1f - p) * 220f * viewAlpha).toInt().coerceIn(0, 255)
                rippleFillPaint.color = Color.argb((alpha * 0.24f).toInt(), pr, pg, pb)
                canvas.drawCircle(rippleX, rippleY, r, rippleFillPaint)
                ripplePaint.color = Color.argb(alpha, pr, pg, pb)
                ripplePaint.strokeWidth = dp(2.4f * (1f - p * 0.45f))
                canvas.drawCircle(rippleX, rippleY, r, ripplePaint)
                if (p > 0.18f) {
                    val p2 = (p - 0.18f) / 0.82f
                    ripplePaint.color = Color.argb(((1f - p2) * 165f * viewAlpha).toInt(), 255, 255, 255)
                    ripplePaint.strokeWidth = dp(1.4f * (1f - p2 * 0.5f))
                    canvas.drawCircle(rippleX, rippleY, dp(4f) + maxR * 0.72f * p2, ripplePaint)
                }
            }

            // 3. Sculpted 3D faceted arrow cursor with dynamic elevation shadow & press scale
            val floatLift = dp(liftFactor * 3.8f)
            canvas.save()
            canvas.translate(cursorX, cursorY)
            canvas.rotate(tiltDeg)
            canvas.scale(pressScale, pressScale)

            // Ambient glowing hotspot aura
            glowPaint.alpha = (105 * viewAlpha).toInt()
            canvas.drawCircle(dp(2f), dp(2f), dp(13.5f + liftFactor * 3f), glowPaint)
            reticlePaint.alpha = (175 * viewAlpha).toInt()
            canvas.drawCircle(0f, 0f, dp(6.2f), reticlePaint)

            // Two-tier soft dynamic drop shadow (shifts away smoothly when cursor lifts)
            canvas.save()
            canvas.translate(dp(2.6f) + floatLift * 0.7f, dp(5.2f) + floatLift)
            canvas.scale(1.06f + liftFactor * 0.05f, 1.06f + liftFactor * 0.05f)
            shadowWidePaint.alpha = (72 * viewAlpha).toInt()
            canvas.drawPath(arrowPath, shadowWidePaint)
            canvas.restore()

            canvas.save()
            canvas.translate(dp(1.8f) + floatLift * 0.45f, dp(3.4f) + floatLift * 0.65f)
            shadowPaint.alpha = (132 * viewAlpha).toInt()
            canvas.drawPath(arrowPath, shadowPaint)
            canvas.restore()

            // 3D extruded underside wall
            extrudePaint.alpha = master
            canvas.drawPath(arrowExtrudePath, extrudePaint)

            // Dual bevel 3D planes (lit left plane + shaded right plane)
            facetPaint.alpha = master
            rightBevelPaint.alpha = master
            canvas.drawPath(arrowLeftBevelPath, facetPaint)
            canvas.drawPath(arrowRightBevelPath, rightBevelPaint)

            // Crisp specular spine crest + outer contour rim
            crestPaint.alpha = (235 * viewAlpha).toInt()
            canvas.drawLine(dp(0.8f), dp(1.8f), dp(12.3f), dp(20.1f), crestPaint)
            strokePaint.alpha = (205 * viewAlpha).toInt()
            strokePaint.strokeWidth = dp(1.6f)
            canvas.drawPath(arrowPath, strokePaint)
            cyanStrokePaint.alpha = (200 * viewAlpha).toInt()
            cyanStrokePaint.strokeWidth = dp(0.95f)
            canvas.drawPath(arrowPath, cyanStrokePaint)

            // Specular tip glint
            dotPaint.color = Color.WHITE
            dotPaint.alpha = (240 * viewAlpha).toInt()
            canvas.drawCircle(dp(1.2f), dp(2.0f), dp(1.5f), dotPaint)
            dotPaint.color = pColor
            canvas.restore()

            // 4. Compact dark glass action pill beside the cursor
            if (actionLabel.isNotBlank()) {
                val textW = labelPaint.measureText(actionLabel)
                val padH = dp(10f)
                val pillW = textW + padH * 2f + dp(10f)
                val pillH = dp(24f)

                val margin = dp(12f)
                var px = cursorX + dp(20f)
                var py = cursorY + dp(20f)
                if (px + pillW > width - margin) px = cursorX - pillW - dp(8f)
                if (py + pillH > height - margin) py = cursorY - pillH - dp(8f)
                px = px.coerceAtLeast(margin)
                py = py.coerceAtLeast(margin)

                pillRect.set(px, py, px + pillW, py + pillH)
                val corner = min(pillH * 0.5f, dp(12f))
                pillBgPaint.alpha = (232 * viewAlpha).toInt()
                pillBorderPaint.alpha = (210 * viewAlpha).toInt()
                dotPaint.alpha = master
                labelPaint.alpha = master

                canvas.drawRoundRect(pillRect, corner, corner, pillBgPaint)
                canvas.drawRoundRect(pillRect, corner, corner, pillBorderPaint)
                canvas.drawCircle(px + dp(10f), py + pillH * 0.5f, dp(3.0f), dotPaint)
                val textY = py + pillH * 0.5f - (labelPaint.descent() + labelPaint.ascent()) * 0.5f
                canvas.drawText(actionLabel, px + dp(17f), textY, labelPaint)
            }
        }
    }
}
