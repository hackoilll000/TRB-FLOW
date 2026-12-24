package io.github.hackoilll000.trbflow.platform.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.graphics.toColorInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

data class CursorHudState(
    val normX: Int = 500,
    val normY: Int = 500,
    val visible: Boolean = false,
    val isClicking: Boolean = false,
    val label: String = "TRB Flow Ready",
    val styleId: String = "aurora_3d",
)

class AgentCursorOverlay(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager: WindowManager? =
        context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private val _hudState = MutableStateFlow(CursorHudState())
    val hudState: StateFlow<CursorHudState> = _hudState.asStateFlow()

    private var cursorView: CursorCanvasView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var activeStyleId: String = "aurora_3d"
    private var currentRenderedX: Int = 500
    private var currentRenderedY: Int = 500
    private var glideToken: Int = 0

    fun setStyleId(styleId: String) {
        activeStyleId = styleId
        _hudState.value = _hudState.value.copy(styleId = styleId)
        mainHandler.post { cursorView?.updateState(_hudState.value) }
    }

    fun showLiveHud(label: String, normX: Int = _hudState.value.normX, normY: Int = _hudState.value.normY, clicking: Boolean = false) {
        val targetX = normX.coerceIn(20, 980)
        val targetY = normY.coerceIn(20, 980)
        _hudState.value = CursorHudState(
            normX = targetX,
            normY = targetY,
            visible = true,
            isClicking = clicking,
            label = label,
            styleId = activeStyleId,
        )
        if (!Settings.canDrawOverlays(context)) return

        mainHandler.post {
            ensureAttached()
            val startX = currentRenderedX
            val startY = currentRenderedY
            val myToken = ++glideToken
            val steps = 8
            val stepDelayMs = 22L

            fun postFrame(step: Int) {
                if (myToken != glideToken) return
                val t = step.toFloat() / steps.toFloat()
                // Smooth cubic ease-out curve
                val eased = 1f - (1f - t) * (1f - t) * (1f - t)
                val nx = (startX + (targetX - startX) * eased).roundToInt()
                val ny = (startY + (targetY - startY) * eased).roundToInt()
                currentRenderedX = nx
                currentRenderedY = ny

                val dm = context.resources.displayMetrics
                val px = ((nx / 1000f) * dm.widthPixels).roundToInt()
                val py = ((ny / 1000f) * dm.heightPixels).roundToInt()
                layoutParams?.let { lp ->
                    lp.x = px
                    lp.y = py
                    runCatching { windowManager?.updateViewLayout(cursorView, lp) }
                }
                cursorView?.updateState(_hudState.value)
                if (step < steps) {
                    mainHandler.postDelayed({ postFrame(step + 1) }, stepDelayMs)
                }
            }

            postFrame(1)
        }
    }

    fun pulseClick(normX: Int, normY: Int, label: String) {
        showLiveHud(label, normX, normY, clicking = true)
        mainHandler.postDelayed({
            _hudState.value = _hudState.value.copy(isClicking = false)
            cursorView?.updateState(_hudState.value)
        }, 320L)
    }

    fun hide() {
        _hudState.value = _hudState.value.copy(visible = false, isClicking = false)
        mainHandler.post {
            glideToken++
            cursorView?.let { v ->
                runCatching { windowManager?.removeViewImmediate(v) }
            }
            cursorView = null
            layoutParams = null
        }
    }

    private fun ensureAttached() {
        val wm = windowManager ?: return
        if (cursorView != null) return
        val dp = { v: Float ->
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, context.resources.displayMetrics)
        }
        val sizePx = dp(200f).roundToInt()
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val lp = WindowManager.LayoutParams(
            sizePx,
            dp(96f).roundToInt(),
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = ((currentRenderedX / 1000f) * context.resources.displayMetrics.widthPixels).roundToInt()
            y = ((currentRenderedY / 1000f) * context.resources.displayMetrics.heightPixels).roundToInt()
        }
        val view = CursorCanvasView(context)
        runCatching {
            wm.addView(view, lp)
            cursorView = view
            layoutParams = lp
        }
    }

    private class CursorCanvasView(context: Context) : View(context) {
        private var state = CursorHudState()
        private val d = resources.displayMetrics.density

        private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(130, 2, 6, 23)
            style = Paint.Style.FILL
        }
        private val extrusionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = "#060B12".toColorInt()
            style = Paint.Style.FILL
        }
        private val leftFacetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val rightFacetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 2.4f * d
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = "#00E5D1".toColorInt()
            style = Paint.Style.STROKE
            strokeWidth = 3.2f * d
        }
        private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(236, 11, 17, 26)
            style = Paint.Style.FILL
        }
        private val pillStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = "#00E5D1".toColorInt()
            style = Paint.Style.STROKE
            strokeWidth = 1.4f * d
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 12f * d
            isFakeBoldText = true
        }

        private val extrusionPath = Path().apply {
            moveTo(6f * d, 7f * d)
            lineTo(6f * d, 43f * d)
            lineTo(16f * d, 33f * d)
            lineTo(24f * d, 47f * d)
            lineTo(29f * d, 44f * d)
            lineTo(21f * d, 30f * d)
            lineTo(35f * d, 29f * d)
            close()
        }
        private val leftFacetPath = Path().apply {
            moveTo(4f * d, 4f * d)
            lineTo(4f * d, 40f * d)
            lineTo(14f * d, 30f * d)
            lineTo(20f * d, 43f * d)
            close()
        }
        private val rightFacetPath = Path().apply {
            moveTo(4f * d, 4f * d)
            lineTo(20f * d, 43f * d)
            lineTo(25f * d, 40f * d)
            lineTo(18f * d, 27f * d)
            lineTo(32f * d, 26f * d)
            close()
        }
        private val arrowPath = Path().apply {
            moveTo(4f * d, 4f * d)
            lineTo(4f * d, 40f * d)
            lineTo(14f * d, 30f * d)
            lineTo(20f * d, 43f * d)
            lineTo(25f * d, 40f * d)
            lineTo(18f * d, 27f * d)
            lineTo(32f * d, 26f * d)
            close()
        }
        private val auroraHiShader = LinearGradient(0f, 0f, 22f * d, 42f * d, "#5CF9EA".toColorInt(), "#00E5D1".toColorInt(), Shader.TileMode.CLAMP)
        private val auroraShadeShader = LinearGradient(0f, 0f, 34f * d, 42f * d, "#0284C7".toColorInt(), "#0369A1".toColorInt(), Shader.TileMode.CLAMP)

        fun updateState(newState: CursorHudState) {
            state = newState
            when (state.styleId) {
                "obsidian_pulse" -> {
                    leftFacetPaint.shader = null
                    rightFacetPaint.shader = null
                    leftFacetPaint.color = "#E2E8F0".toColorInt()
                    rightFacetPaint.color = "#475569".toColorInt()
                    ringPaint.color = "#6366F1".toColorInt()
                }
                "emerald_laser" -> {
                    leftFacetPaint.shader = null
                    rightFacetPaint.shader = null
                    leftFacetPaint.color = "#34D399".toColorInt()
                    rightFacetPaint.color = "#059669".toColorInt()
                    ringPaint.color = "#00E5D1".toColorInt()
                }
                else -> {
                    leftFacetPaint.shader = auroraHiShader
                    rightFacetPaint.shader = auroraShadeShader
                    ringPaint.color = "#00E5D1".toColorInt()
                }
            }
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (leftFacetPaint.shader == null && state.styleId == "aurora_3d") {
                leftFacetPaint.shader = auroraHiShader
                rightFacetPaint.shader = auroraShadeShader
            }
            if (state.isClicking) {
                canvas.drawCircle(10f * d, 10f * d, 16f * d, ringPaint)
            }
            canvas.drawCircle(14f * d, 20f * d, 18f * d, shadowPaint)
            canvas.drawPath(extrusionPath, extrusionPaint)
            canvas.drawPath(leftFacetPath, leftFacetPaint)
            canvas.drawPath(rightFacetPath, rightFacetPaint)
            canvas.drawPath(arrowPath, strokePaint)

            if (state.label.isNotBlank()) {
                val msg = state.label.take(26)
                val tw = textPaint.measureText(msg)
                val left = 36f * d
                val top = 14f * d
                val right = (left + tw + 18f * d).coerceAtMost(width.toFloat() - 4f)
                val bottom = top + 26f * d
                canvas.drawRoundRect(left, top, right, bottom, 13f * d, 13f * d, pillPaint)
                canvas.drawRoundRect(left, top, right, bottom, 13f * d, 13f * d, pillStrokePaint)
                canvas.drawText(msg, left + 9f * d, top + 17f * d, textPaint)
            }
        }
    }
}
