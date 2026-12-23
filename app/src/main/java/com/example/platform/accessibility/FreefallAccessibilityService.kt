package com.example.platform.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.core.logging.SanitizedLogger
import com.example.core.model.ActionResult
import com.example.core.model.AgentCommand
import com.example.core.model.CommandType
import com.example.core.model.ErrorCodes
import com.example.core.model.ObservationSource
import com.example.core.model.ScreenObservation
import com.example.core.model.UiNodeInfo
import com.example.platform.overlay.AgentCursorOverlay
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Explicit user-authorized AccessibilityService replacing macOS/Windows/Linux input backends.
 * Displays the live Freefall 3D AI arrow cursor while executing authorized gestures.
 * Always skips password field values and never bypasses Android security boundaries.
 */
class FreefallAccessibilityService : AccessibilityService() {

    private val nodeLock = Any()
    private val cachedNodes = mutableMapOf<Int, AccessibilityNodeInfo>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        AgentCursorOverlay.attachToAccessibilityService(this)
        SanitizedLogger.i("Accessibility", "TRB Flow AccessibilityService connected.")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString()
        if (!pkg.isNullOrBlank() && pkg != packageName) {
            _activePackageName.value = pkg
        }
    }

    override fun onInterrupt() {
        SanitizedLogger.w("Accessibility", "Freefall AccessibilityService interrupted.")
    }

    override fun onDestroy() {
        super.onDestroy()
        AgentCursorOverlay.detach()
        clearNodeCache()
        if (instance === this) instance = null
        _isConnected.value = false
        SanitizedLogger.i("Accessibility", "Freefall AccessibilityService disconnected.")
    }

    fun captureUiTree(): ScreenObservation {
        clearNodeCache()
        val root = rootInActiveWindow
        val displaySize = currentDisplaySize(this)
        val rotation = getSystemService(DisplayManager::class.java)
            ?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0

        if (root == null) {
            return ScreenObservation(
                source = ObservationSource.ACCESSIBILITY_TREE,
                packageName = _activePackageName.value,
                displayWidthPx = displaySize.first,
                displayHeightPx = displaySize.second,
                rotation = rotation,
                summaryText = "No active window accessible.",
            )
        }

        val collected = mutableListOf<UiNodeInfo>()
        var sensitiveFound = false
        var idx = 0

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 14 || collected.size >= MAX_NODES) return
            val isPassword = node.isPassword
            if (isPassword) sensitiveFound = true

            val rect = Rect()
            node.getBoundsInScreen(rect)
            val text = if (isPassword) "" else node.text?.toString().orEmpty().trim()
            val desc = if (isPassword) "" else node.contentDescription?.toString().orEmpty().trim()
            val viewId = node.viewIdResourceName.orEmpty()
            val interesting = node.isClickable || node.isEditable || isPassword || text.isNotEmpty() || desc.isNotEmpty()

            if (interesting && rect.width() > 0 && rect.height() > 0) {
                val role = node.className?.toString()?.substringAfterLast('.').orEmpty().ifBlank { "View" }
                synchronized(nodeLock) {
                    cachedNodes[idx] = AccessibilityNodeInfo.obtain(node)
                }
                collected.add(
                    UiNodeInfo(
                        index = idx,
                        role = role,
                        text = text.take(80),
                        contentDescription = desc.take(80),
                        viewId = viewId,
                        boundsLeft = rect.left,
                        boundsTop = rect.top,
                        boundsRight = rect.right,
                        boundsBottom = rect.bottom,
                        isClickable = node.isClickable,
                        isEditable = node.isEditable,
                        isPassword = isPassword,
                        packageName = node.packageName?.toString().orEmpty(),
                    )
                )
                idx++
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                walk(child, depth + 1)
                @Suppress("DEPRECATION")
                child?.recycle()
            }
        }

        val pkg = root.packageName?.toString()
        walk(root, 0)
        @Suppress("DEPRECATION")
        root.recycle()

        val appLabel = pkg?.let {
            runCatching {
                val ai = packageManager.getApplicationInfo(it, 0)
                packageManager.getApplicationLabel(ai).toString()
            }.getOrNull()
        }

        return ScreenObservation(
            source = ObservationSource.ACCESSIBILITY_TREE,
            packageName = pkg,
            appLabel = appLabel ?: pkg,
            displayWidthPx = displaySize.first,
            displayHeightPx = displaySize.second,
            rotation = rotation,
            nodes = collected,
            hasSensitiveContent = sensitiveFound,
            summaryText = "Captured ${collected.size} UI elements${if (sensitiveFound) " (password values hidden)" else ""}.",
        )
    }

    suspend fun performCommand(command: AgentCommand): ActionResult {
        val start = System.currentTimeMillis()
        val (w, h) = currentDisplaySize(this)
        return when (command.type) {
            CommandType.TAP -> {
                val x = mapNorm(command.args["x"]?.toIntOrNull(), w)
                    ?: return err("Missing tap X coordinate.")
                val y = mapNorm(command.args["y"]?.toIntOrNull(), h)
                    ?: return err("Missing tap Y coordinate.")
                val glideMs = AgentCursorOverlay.moveToAndTap(this, x.toFloat(), y.toFloat(), label = "Tap ($x, $y)")
                delay((glideMs + 90L).coerceIn(280L, 650L))
                val ok = dispatchTap(x.toFloat(), y.toFloat(), 65L)
                result(ok, if (ok) "Tapped ($x, $y)" else "Gesture dispatch rejected by system.", start)
            }
            CommandType.LONG_PRESS -> {
                val x = mapNorm(command.args["x"]?.toIntOrNull(), w) ?: return err("Missing X.")
                val y = mapNorm(command.args["y"]?.toIntOrNull(), h) ?: return err("Missing Y.")
                val glideMs = AgentCursorOverlay.moveToAndTap(this, x.toFloat(), y.toFloat(), label = "Hold", longPress = true)
                delay((glideMs + 90L).coerceIn(280L, 650L))
                val ok = dispatchTap(x.toFloat(), y.toFloat(), 650L)
                result(ok, if (ok) "Long-pressed ($x, $y)" else "Long-press rejected.", start)
            }
            CommandType.SWIPE -> {
                val x1 = mapNorm(command.args["x1"]?.toIntOrNull(), w) ?: return err("Invalid swipe x1.")
                val y1 = mapNorm(command.args["y1"]?.toIntOrNull(), h) ?: return err("Invalid swipe y1.")
                val x2 = mapNorm(command.args["x2"]?.toIntOrNull(), w) ?: return err("Invalid swipe x2.")
                val y2 = mapNorm(command.args["y2"]?.toIntOrNull(), h) ?: return err("Invalid swipe y2.")
                val dur = (command.args["duration_ms"]?.toLongOrNull() ?: 350L).coerceIn(100L, 2000L)
                AgentCursorOverlay.animateSwipe(this, x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat(), dur, "Swipe")
                val ok = dispatchSwipe(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat(), dur)
                result(ok, if (ok) "Swiped ($x1,$y1) → ($x2,$y2)" else "Swipe rejected.", start)
            }
            CommandType.SCROLL -> {
                val dir = command.args["direction"] ?: "down"
                val cx = w * 0.5f
                val cy = h * 0.5f
                val (x1, y1, x2, y2, lbl) = when (dir) {
                    "up" -> listOf(cx, h * 0.3f, cx, h * 0.72f, "Scroll ↑")
                    "left" -> listOf(w * 0.25f, cy, w * 0.75f, cy, "Scroll ←")
                    "right" -> listOf(w * 0.75f, cy, w * 0.25f, cy, "Scroll →")
                    else -> listOf(cx, h * 0.72f, cx, h * 0.3f, "Scroll ↓")
                }
                AgentCursorOverlay.animateSwipe(this, x1 as Float, y1 as Float, x2 as Float, y2 as Float, 320L, lbl as String)
                val ok = dispatchSwipe(x1, y1, x2, y2, 320L)
                result(ok, if (ok) "Scrolled $dir" else "Scroll gesture failed.", start)
            }
            CommandType.BACK -> {
                AgentCursorOverlay.showStatus(this, "Back")
                val ok = performGlobalAction(GLOBAL_ACTION_BACK)
                result(ok, if (ok) "Navigated back" else "Back action failed.", start)
            }
            CommandType.HOME -> {
                AgentCursorOverlay.showStatus(this, "Home")
                val ok = performGlobalAction(GLOBAL_ACTION_HOME)
                result(ok, if (ok) "Navigated home" else "Home action failed.", start)
            }
            CommandType.PRESS_KEY -> {
                val key = command.args["key"]
                if (key != null) AgentCursorOverlay.showStatus(this, key.replace('_', ' ').replaceFirstChar { it.uppercase() })
                val ok = when (key) {
                    "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
                    "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
                    "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
                    "notifications" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
                    "quick_settings" -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
                    "enter", "search" -> {
                        val focus = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                        val sent = if (focus != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                            focus.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                        } else false
                        @Suppress("DEPRECATION")
                        focus?.recycle()
                        sent
                    }
                    else -> return ActionResult(false, "Key '$key' is not supported via AccessibilityService.", errorCode = ErrorCodes.COMMAND_INVALID)
                }
                result(ok, if (ok) "Pressed $key" else "Key action failed.", start)
            }
            CommandType.ELEMENT_PRESS -> {
                val id = command.args["element_id"]?.toIntOrNull() ?: return err("Missing element ID.")
                val node = synchronized(nodeLock) { cachedNodes[id] }
                    ?: return err("Element #$id is stale — re-observe screen first.")
                val labelHint = node.text?.toString()?.take(18)?.ifBlank { null }
                    ?: node.contentDescription?.toString()?.take(18)?.ifBlank { null }
                    ?: "#$id"
                val rect = Rect()
                runCatching { node.getBoundsInScreen(rect) }
                val glideMs = moveCursorToNode(node, "Tap · $labelHint", ripple = true)
                delay((glideMs + 80L).coerceIn(260L, 620L))
                val clicked = synchronized(nodeLock) {
                    cachedNodes[id]?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                }
                val ok = if (clicked) true else if (rect.width() > 0 && rect.height() > 0) {
                    // Fallback physical gesture tap at exact button center if node declines ACTION_CLICK
                    dispatchTap(rect.exactCenterX(), rect.exactCenterY(), 60L)
                } else false
                result(ok, if (ok) "Tapped $labelHint" else "Element $labelHint rejected tap action.", start)
            }
            CommandType.ELEMENT_FOCUS -> {
                val id = command.args["element_id"]?.toIntOrNull() ?: return err("Missing element ID.")
                val node = synchronized(nodeLock) { cachedNodes[id] }
                    ?: return err("Element #$id is stale.")
                moveCursorToNode(node, "Focus #$id", ripple = false)
                val ok = synchronized(nodeLock) {
                    cachedNodes[id]?.performAction(AccessibilityNodeInfo.ACTION_FOCUS) == true
                }
                result(ok, if (ok) "Focused element #$id" else "Could not focus element #$id.", start)
            }
            CommandType.ELEMENT_TYPE -> {
                val id = command.args["element_id"]?.toIntOrNull() ?: return err("Missing element ID.")
                val text = command.args["text"].orEmpty()
                val node = synchronized(nodeLock) { cachedNodes[id] }
                    ?: return err("Element #$id is stale.")
                if (node.isPassword) return ActionResult(false, "Typing into password fields is blocked.", errorCode = ErrorCodes.SAFETY_BLOCKED)
                val glideMs = moveCursorToNode(node, "Type · ${text.take(14)}", ripple = true)
                delay((glideMs + 60L).coerceIn(240L, 580L))
                val ok = synchronized(nodeLock) {
                    cachedNodes[id]?.let { typeIntoNodeWithFallback(it, text) } == true
                }
                result(ok, if (ok) "Typed \"$text\"" else "App rejected text entry on #$id.", start)
            }
            CommandType.TYPE_TEXT -> {
                val text = command.args["text"].orEmpty()
                if (text.isBlank()) return err("Text to type is empty.")
                var ownedFocus = false
                var target = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                if (target != null) {
                    ownedFocus = true
                } else {
                    val root = rootInActiveWindow
                    if (root != null) {
                        target = findBestPageEditableNode(root)
                        @Suppress("DEPRECATION")
                        root.recycle()
                        ownedFocus = target != null
                    }
                }
                if (target == null) {
                    return err("No input field found on screen. Tap an input box first or open a page/note.")
                }
                if (target.isPassword) {
                    if (ownedFocus) {
                        @Suppress("DEPRECATION")
                        target.recycle()
                    }
                    return ActionResult(false, "Typing into password fields is blocked.", errorCode = ErrorCodes.SAFETY_BLOCKED)
                }
                val glideMs = moveCursorToNode(target, "Type · ${text.take(16)}", ripple = true)
                delay((glideMs + 60L).coerceIn(220L, 520L))
                val ok = typeIntoNodeWithFallback(target, text)
                @Suppress("DEPRECATION")
                target.recycle()
                result(ok, if (ok) "Typed \"$text\" into active input." else "Input field rejected text entry.", start)
            }
            CommandType.FIND_IN_APP -> {
                val query = command.args["query"].orEmpty().trim()
                if (query.isEmpty()) return err("Missing search query.")
                val expectedApp = command.args["app"].orEmpty().trim()
                performInAppFind(query, expectedApp)
            }
            else -> ActionResult(false, "Command '${command.type.verb}' is not handled by AccessibilityService.", errorCode = ErrorCodes.COMMAND_INVALID)
        }
    }

    private fun clickableAncestor(node: AccessibilityNodeInfo?, maxHops: Int = 3): AccessibilityNodeInfo? {
        var cur: AccessibilityNodeInfo? = node
        var hops = 0
        while (cur != null && hops <= maxHops) {
            if (cur.isClickable) return cur
            cur = cur.parent
            hops++
        }
        return null
    }

    /**
     * Waits briefly for a newly launched app window (not Launcher / not TRB Flow) to expose
     * either an editable input or a clickable Search trigger.
     */
    private suspend fun waitForSearchableRoot(expectedApp: String, maxWaitMs: Long = 3200L): AccessibilityNodeInfo? {
        val deadline = System.currentTimeMillis() + maxWaitMs
        var lastCandidate: AccessibilityNodeInfo? = null
        while (System.currentTimeMillis() < deadline) {
            val root = rootInActiveWindow
            if (root != null) {
                val pkg = root.packageName?.toString()
                val isOwnOrLauncher = pkg == packageName || (expectedApp.isNotEmpty() && isLikelyLauncherPackage(pkg))
                if (!isOwnOrLauncher) {
                    val hasEdit = findBestSearchInputNode(root)?.also {
                        @Suppress("DEPRECATION")
                        it.recycle()
                    } != null
                    val hasTrigger = if (!hasEdit) {
                        findBestSearchTriggerNode(root, allowEditable = true)?.also {
                            @Suppress("DEPRECATION")
                            it.recycle()
                        } != null
                    } else false
                    if (hasEdit || hasTrigger) {
                        @Suppress("DEPRECATION")
                        lastCandidate?.recycle()
                        return root
                    }
                    @Suppress("DEPRECATION")
                    lastCandidate?.recycle()
                    lastCandidate = root
                } else {
                    @Suppress("DEPRECATION")
                    root.recycle()
                }
            }
            delay(240L)
        }
        return lastCandidate ?: rootInActiveWindow
    }

    /**
     * Smart visual search inside Chrome, YouTube, Gallery, Photos, Files, Settings, or any active app:
     * 1. Waits up to ~3s for the launched app window to finish rendering.
     * 2. Looks for a visible editable input field (preferring search / omnibox fields).
     * 3. If none is open yet (Chrome NTP search box, Gallery Search tab, YouTube Search icon),
     *    glides the 3D cursor onto the Search trigger, taps it, and polls for the real EditText.
     * 4. Types the query and submits via IME enter, clickable Search/Go button, or top suggestion row.
     */
    suspend fun performInAppFind(rawQuery: String, expectedApp: String = ""): ActionResult {
        val start = System.currentTimeMillis()
        val query = rawQuery.trim()
        if (query.isEmpty()) return err("Search query is empty.")
        AgentCursorOverlay.setSessionActive(this, true, "Finding \"$query\"…")

        suspend fun tryFillAndSubmit(editNode: AccessibilityNodeInfo): ActionResult {
            val glideMs = moveCursorToNode(editNode, "Search · ${query.take(18)}", ripple = true)
            delay((glideMs + 90L).coerceIn(240L, 580L))
            val typed = typeIntoNodeWithFallback(editNode, query)
            if (!typed) {
                return result(false, "Active search bar rejected text input.", start)
            }
            delay(260L)
            val imeSubmitted = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                editNode.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            } else {
                false
            }
            delay(280L)

            // Re-check active window: click Search/Go button OR top search suggestion if still editing/API<30
            val rootAfterType = rootInActiveWindow
            if (rootAfterType != null) {
                val stillShowingOpenSearch = findBestSearchInputNode(rootAfterType)?.also {
                    @Suppress("DEPRECATION")
                    it.recycle()
                } != null
                if (!imeSubmitted || stillShowingOpenSearch) {
                    val submitBtn = findBestSearchSubmitOrSuggestionNode(rootAfterType, query)
                    if (submitBtn != null) {
                        val subGlide = moveCursorToNode(submitBtn, "Go · ${query.take(12)}", ripple = true)
                        delay((subGlide + 60L).coerceIn(200L, 420L))
                        val rect = Rect()
                        runCatching { submitBtn.getBoundsInScreen(rect) }
                        val clickedSub = submitBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        if (!clickedSub && rect.width() > 0 && rect.height() > 0) {
                            dispatchTap(rect.exactCenterX(), rect.exactCenterY(), 60L)
                        }
                        @Suppress("DEPRECATION")
                        submitBtn.recycle()
                    }
                }
                @Suppress("DEPRECATION")
                rootAfterType.recycle()
            }
            return result(
                true,
                "Searched for \"$query\" inside ${activeAppLabel()}",
                start,
            )
        }

        // Step A: Wait for target app window and look for an already-visible editable search box
        val initialRoot = waitForSearchableRoot(expectedApp)
        if (initialRoot != null) {
            val openEdit = findBestSearchInputNode(initialRoot)
            if (openEdit != null) {
                @Suppress("DEPRECATION")
                initialRoot.recycle()
                try {
                    return tryFillAndSubmit(openEdit)
                } finally {
                    @Suppress("DEPRECATION")
                    openEdit.recycle()
                }
            }

            // Step B: Tap the visible Search icon / Chrome search_box_text / Gallery Search tab first
            val searchTrigger = findBestSearchTriggerNode(initialRoot, allowEditable = true)
            @Suppress("DEPRECATION")
            initialRoot.recycle()
            if (searchTrigger != null) {
                val rect = Rect()
                runCatching { searchTrigger.getBoundsInScreen(rect) }
                val labelHint = searchTrigger.text?.toString()?.take(18)?.ifBlank { null }
                    ?: searchTrigger.contentDescription?.toString()?.take(18)?.ifBlank { null }
                    ?: "Search"
                val glideMs = moveCursorToNode(searchTrigger, "Tap · $labelHint", ripple = true)
                delay((glideMs + 90L).coerceIn(280L, 650L))
                val clicked = searchTrigger.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (!clicked && rect.width() > 0 && rect.height() > 0) {
                    dispatchTap(rect.exactCenterX(), rect.exactCenterY(), 60L)
                }
                @Suppress("DEPRECATION")
                searchTrigger.recycle()

                // Poll up to 1.5s for the real EditText / url_bar to inflate after tapping the trigger
                var openedEdit: AccessibilityNodeInfo? = null
                val inputDeadline = System.currentTimeMillis() + 1500L
                while (System.currentTimeMillis() < inputDeadline && openedEdit == null) {
                    delay(220L)
                    val secondRoot = rootInActiveWindow ?: continue
                    openedEdit = findBestSearchInputNode(secondRoot)
                    @Suppress("DEPRECATION")
                    secondRoot.recycle()
                }
                if (openedEdit != null) {
                    try {
                        return tryFillAndSubmit(openedEdit)
                    } finally {
                        @Suppress("DEPRECATION")
                        openedEdit.recycle()
                    }
                }
                return ActionResult(
                    success = false,
                    message = "Opened search in ${activeAppLabel()}, but no text box appeared for \"$query\".",
                    errorCode = ErrorCodes.OBSERVATION_STALE,
                    durationMs = System.currentTimeMillis() - start,
                )
            }
        }

        return ActionResult(
            false,
            "No search button or input box visible on the current screen for \"$query\".",
            errorCode = ErrorCodes.OBSERVATION_STALE,
            durationMs = System.currentTimeMillis() - start,
        )
    }

    private fun activeAppLabel(): String {
        val pkg = rootInActiveWindow?.packageName?.toString() ?: _activePackageName.value ?: return "current app"
        return runCatching {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(pkg)
    }

    /**
     * Enters text cleanly into native EditText or Chrome/WebView HTML inputs by trying
     * `ACTION_SET_TEXT` first and transparently falling back to Clipboard + `ACTION_PASTE`.
     */
    private fun typeIntoNodeWithFallback(node: AccessibilityNodeInfo, text: String): Boolean {
        if (node.isPassword) return false
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val bundle = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, bundle)) {
            return true
        }
        // WebView / Chrome HTML input fallback via Clipboard + ACTION_PASTE
        return runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("TRB Flow Input", text))
            node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }.getOrDefault(false)
    }

    private fun findBestPageEditableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        var bestScore = -1
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 18) return
            val role = node.className?.toString().orEmpty().lowercase()
            val canEdit = !node.isPassword && (node.isEditable || role.contains("edittext"))
            if (canEdit) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.width() > 20 && rect.height() > 16) {
                    val viewId = node.viewIdResourceName.orEmpty().lowercase()
                    val isOmnibox = viewId.contains("url_bar") || viewId.contains("omnibox")
                    val score = when {
                        node.isFocused && !isOmnibox -> 120
                        !isOmnibox -> 95
                        node.isFocused -> 60
                        else -> 40
                    }
                    if (score > bestScore) {
                        @Suppress("DEPRECATION")
                        best?.recycle()
                        best = AccessibilityNodeInfo.obtain(node)
                        bestScore = score
                    }
                }
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                walk(child, depth + 1)
                @Suppress("DEPRECATION")
                child?.recycle()
            }
        }
        walk(root, 0)
        return best
    }

    /**
     * Taps the live Camera shutter button via Accessibility if a Camera app is open on screen.
     * Returns null when no Camera window/shutter is open so callers can launch Camera intents.
     */
    suspend fun tapCameraShutterIfOpen(videoMode: Boolean = false): ActionResult? {
        val start = System.currentTimeMillis()
        val root = rootInActiveWindow ?: return null
        val pkg = root.packageName?.toString().orEmpty().lowercase()
        val looksLikeCamera = pkg.contains("camera") || pkg.contains("opencamera") || pkg.contains("gcam")
        if (!looksLikeCamera) {
            @Suppress("DEPRECATION")
            root.recycle()
            return null
        }

        var bestNode: AccessibilityNodeInfo? = null
        var bestScore = 0
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 14) return
            val label = "${node.text?.toString().orEmpty()} ${node.contentDescription?.toString().orEmpty()} ${node.viewIdResourceName.orEmpty()}".lowercase()
            val target = clickableAncestor(node, maxHops = 2)
            if (target != null) {
                val score = when {
                    videoMode && (label.contains("record") || label.contains("video")) && label.contains("shutter") -> 115
                    videoMode && (label.contains("start recording") || label.contains("record video")) -> 110
                    !videoMode && (label.contains("shutter") || label.contains("take photo") || label.contains("capture")) -> 110
                    label.contains("shutter") -> 95
                    else -> 0
                }
                if (score > bestScore) {
                    @Suppress("DEPRECATION")
                    bestNode?.recycle()
                    bestNode = AccessibilityNodeInfo.obtain(target)
                    bestScore = score
                }
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                walk(child, depth + 1)
                @Suppress("DEPRECATION")
                child?.recycle()
            }
        }
        walk(root, 0)
        @Suppress("DEPRECATION")
        root.recycle()

        val shutter = bestNode ?: return null
        val rect = Rect()
        runCatching { shutter.getBoundsInScreen(rect) }
        val actionLabel = if (videoMode) "Record Shutter" else "Click Photo"
        val glideMs = moveCursorToNode(shutter, actionLabel, ripple = true)
        delay((glideMs + 90L).coerceIn(260L, 580L))
        val clicked = shutter.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val ok = if (clicked) true else if (rect.width() > 0 && rect.height() > 0) {
            dispatchTap(rect.exactCenterX(), rect.exactCenterY(), 70L)
        } else false
        @Suppress("DEPRECATION")
        shutter.recycle()
        return if (ok) result(true, "$actionLabel pressed with 3D cursor.", start) else null
    }

    /**
     * Scans the active YouTube / browser window for the creator channel row and Subscribe CTA,
     * animates the 3D cursor directly onto the Subscribe button, and taps it (never clicking Unsubscribe).
     */
    suspend fun performYouTubeSubscribeShowcase(
        channelQuery: String = "TRB fireops",
        handleSlug: String = "trbfireops",
    ): ActionResult {
        val start = System.currentTimeMillis()
        val deadline = System.currentTimeMillis() + 3600L

        fun findSubscribeOrChannel(root: AccessibilityNodeInfo): Pair<SubscribeMatch, AccessibilityNodeInfo?> {
            var subscribeNode: AccessibilityNodeInfo? = null
            var subscribedNode: AccessibilityNodeInfo? = null
            var channelNode: AccessibilityNodeInfo? = null
            val needle1 = channelQuery.lowercase()
            val needle2 = handleSlug.lowercase()

            fun walk(node: AccessibilityNodeInfo?, depth: Int) {
                if (node == null || depth > 18) return
                if (!node.isPassword) {
                    val txt = node.text?.toString().orEmpty()
                    val desc = node.contentDescription?.toString().orEmpty()
                    val vid = node.viewIdResourceName.orEmpty()
                    val cls = classifySubscribeNode(txt, desc, vid)
                    val clickable = clickableAncestor(node, maxHops = 3)
                    when (cls) {
                        SubscribeMatch.SUBSCRIBE -> {
                            if (clickable != null && subscribeNode == null) {
                                subscribeNode = AccessibilityNodeInfo.obtain(clickable)
                            }
                        }
                        SubscribeMatch.ALREADY_SUBSCRIBED -> {
                            if (subscribedNode == null) {
                                subscribedNode = AccessibilityNodeInfo.obtain(clickable ?: node)
                            }
                        }
                        SubscribeMatch.NONE -> {
                            val combined = "$txt $desc".lowercase()
                            if (channelNode == null && clickable != null &&
                                (combined.contains(needle1) || combined.contains(needle2)) &&
                                !node.isEditable
                            ) {
                                channelNode = AccessibilityNodeInfo.obtain(clickable)
                            }
                        }
                    }
                }
                for (i in 0 until node.childCount) {
                    val child = node.getChild(i)
                    walk(child, depth + 1)
                    @Suppress("DEPRECATION")
                    child?.recycle()
                }
            }

            walk(root, 0)
            return when {
                subscribeNode != null -> {
                    @Suppress("DEPRECATION")
                    subscribedNode?.recycle()
                    @Suppress("DEPRECATION")
                    channelNode?.recycle()
                    SubscribeMatch.SUBSCRIBE to subscribeNode
                }
                subscribedNode != null -> {
                    @Suppress("DEPRECATION")
                    channelNode?.recycle()
                    SubscribeMatch.ALREADY_SUBSCRIBED to subscribedNode
                }
                else -> SubscribeMatch.NONE to channelNode
            }
        }

        // Phase 1: Scan search results or channel page directly; open channel card if needed
        var openedChannelOnce = false
        while (System.currentTimeMillis() < deadline) {
            val root = rootInActiveWindow
            if (root != null) {
                val (match, node) = findSubscribeOrChannel(root)
                @Suppress("DEPRECATION")
                root.recycle()
                when (match) {
                    SubscribeMatch.SUBSCRIBE -> if (node != null) {
                        val rect = Rect()
                        runCatching { node.getBoundsInScreen(rect) }
                        val glideMs = moveCursorToNode(node, "Tap · Subscribe", ripple = true)
                        delay((glideMs + 90L).coerceIn(280L, 650L))
                        val clicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        val ok = if (clicked) true else if (rect.width() > 0 && rect.height() > 0) {
                            dispatchTap(rect.exactCenterX(), rect.exactCenterY(), 70L)
                        } else false
                        @Suppress("DEPRECATION")
                        node.recycle()
                        AgentCursorOverlay.showStatus(this, if (ok) "Subscribed to $channelQuery ✓" else "Subscribe tapped", 2400L)
                        return result(ok, if (ok) "Subscribed to $channelQuery on YouTube!" else "Tapped Subscribe target.", start)
                    }
                    SubscribeMatch.ALREADY_SUBSCRIBED -> {
                        if (node != null) {
                            moveCursorToNode(node, "Already Subscribed ✓", ripple = true)
                            @Suppress("DEPRECATION")
                            node.recycle()
                        }
                        return result(true, "Already subscribed to $channelQuery ✓", start)
                    }
                    SubscribeMatch.NONE -> if (node != null && !openedChannelOnce) {
                        openedChannelOnce = true
                        val rect = Rect()
                        runCatching { node.getBoundsInScreen(rect) }
                        val glideMs = moveCursorToNode(node, "Open · $channelQuery", ripple = true)
                        delay((glideMs + 80L).coerceIn(260L, 600L))
                        val clicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        if (!clicked && rect.width() > 0 && rect.height() > 0) {
                            dispatchTap(rect.exactCenterX(), rect.exactCenterY(), 70L)
                        }
                        @Suppress("DEPRECATION")
                        node.recycle()
                        delay(1200L)
                        continue
                    } else {
                        @Suppress("DEPRECATION")
                        node?.recycle()
                    }
                }
            }
            delay(320L)
        }
        return ActionResult(
            success = false,
            message = "Opened YouTube search for $channelQuery; tap Subscribe if it stays off-screen.",
            errorCode = ErrorCodes.OBSERVATION_STALE,
            durationMs = System.currentTimeMillis() - start,
        )
    }

    /**
     * Draws a vector stroke sketch on an open canvas/sketch/notes drawing screen using Accessibility gestures.
     * Returns null if the active screen does not appear to be a drawing canvas.
     */
    suspend fun performDrawSketchOnCanvas(subject: String): ActionResult? {
        val start = System.currentTimeMillis()
        val root = rootInActiveWindow ?: return null
        val pkg = root.packageName?.toString().orEmpty().lowercase()
        val looksLikeCanvasApp = pkg.contains("draw") || pkg.contains("sketch") ||
            pkg.contains("paint") || pkg.contains("canvas") ||
            pkg.contains("whiteboard") || pkg.contains("ibispaint")
        @Suppress("DEPRECATION")
        root.recycle()
        if (!looksLikeCanvasApp) return null

        val (w, h) = currentDisplaySize(this)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = minOf(w, h) * 0.24f
        val lower = subject.lowercase()

        AgentCursorOverlay.setSessionActive(this, true, "Drawing ${subject.take(18)}…")
        val strokes: List<Pair<Float, Float>> = when {
            lower.contains("heart") || lower.contains("दिल") -> listOf(
                cx to cy + r * 0.72f,
                cx - r * 0.9f to cy - r * 0.1f,
                cx - r * 0.45f to cy - r * 0.65f,
                cx to cy - r * 0.25f,
                cx + r * 0.45f to cy - r * 0.65f,
                cx + r * 0.9f to cy - r * 0.1f,
                cx to cy + r * 0.72f,
            )
            lower.contains("star") || lower.contains("तारा") -> buildList {
                for (i in 0..10) {
                    val rad = if (i % 2 == 0) r else r * 0.44f
                    val a = Math.toRadians(-90.0 + i * 36.0)
                    add((cx + rad * kotlin.math.cos(a)).toFloat() to (cy + rad * kotlin.math.sin(a)).toFloat())
                }
            }
            lower.contains("house") || lower.contains("home") || lower.contains("घर") -> listOf(
                cx - r * 0.8f to cy + r * 0.75f,
                cx - r * 0.8f to cy - r * 0.1f,
                cx to cy - r * 0.85f,
                cx + r * 0.8f to cy - r * 0.1f,
                cx + r * 0.8f to cy + r * 0.75f,
                cx - r * 0.8f to cy + r * 0.75f,
            )
            else -> buildList {
                // Clean circle + cross stroke
                for (step in 0..16) {
                    val a = Math.toRadians(step * 22.5)
                    add((cx + r * 0.8f * kotlin.math.cos(a)).toFloat() to (cy + r * 0.8f * kotlin.math.sin(a)).toFloat())
                }
            }
        }
        val path = Path()
        strokes.forEachIndexed { idx, (px, py) ->
            if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        AgentCursorOverlay.animateSwipe(
            context = this,
            x1 = strokes.first().first, y1 = strokes.first().second,
            x2 = strokes[strokes.size / 2].first, y2 = strokes[strokes.size / 2].second,
            durationMs = 850L,
            label = "Drawing $subject…",
        )
        val ok = dispatch(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0L, 850L)).build())
        return if (ok) result(true, "Drew \"$subject\" on canvas via gesture strokes.", start) else null
    }

    private fun findBestSearchInputNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        var bestScore = -1
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 16) return
            if (!node.isPassword && node.isEditable) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.width() > 0 && rect.height() > 0) {
                    val combined = buildString {
                        append(node.text?.toString().orEmpty()).append(' ')
                        append(node.contentDescription?.toString().orEmpty()).append(' ')
                        append(node.viewIdResourceName.orEmpty())
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                            append(' ').append(node.hintText?.toString().orEmpty())
                        }
                    }.lowercase()
                    val score = when {
                        combined.contains("url_bar") || combined.contains("search_src") ||
                            combined.contains("omnibox") || combined.contains("search_box") -> 110
                        combined.contains("search") || combined.contains("query") ||
                            combined.contains("find") || combined.contains("type url") ||
                            combined.contains("web address") -> 100
                        node.isFocused -> 80
                        else -> 50
                    }
                    if (score > bestScore) {
                        @Suppress("DEPRECATION")
                        best?.recycle()
                        best = AccessibilityNodeInfo.obtain(node)
                        bestScore = score
                    }
                }
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                walk(child, depth + 1)
                @Suppress("DEPRECATION")
                child?.recycle()
            }
        }
        walk(root, 0)
        return best
    }

    private fun findBestSearchTriggerNode(root: AccessibilityNodeInfo, allowEditable: Boolean): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        var bestScore = 0
        val (_, screenH) = currentDisplaySize(this)
        val rect = Rect()

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 16) return
            if (!node.isPassword && (allowEditable || !node.isEditable)) {
                val text = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                val hint = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    node.hintText?.toString()?.trim().orEmpty()
                } else ""
                val viewId = node.viewIdResourceName.orEmpty()
                val combined = "$text $desc $hint $viewId".lowercase()
                val looksLikeSearch = combined.contains("search") ||
                    combined.contains("omnibox") ||
                    combined.contains("url_bar") ||
                    combined.contains("type url") ||
                    combined.contains("web address") ||
                    combined.contains("खोज") ||
                    combined.contains("सर्च") ||
                    combined.contains("find") ||
                    combined.contains("magnify")
                val target = clickableAncestor(node, maxHops = 3)
                if (looksLikeSearch && target != null) {
                    target.getBoundsInScreen(rect)
                    if (rect.width() >= 24 && rect.height() >= 24 && rect.top > screenH * 0.02f) {
                        val score = when {
                            viewId.lowercase().contains("search_box_text") || viewId.lowercase().contains("url_bar") -> 105
                            text.equals("search", ignoreCase = true) || desc.equals("search", ignoreCase = true) -> 100
                            viewId.lowercase().contains("search") -> 92
                            hint.lowercase().contains("search") || desc.lowercase().contains("search") -> 86
                            else -> 65
                        }
                        if (score > bestScore) {
                            @Suppress("DEPRECATION")
                            best?.recycle()
                            best = AccessibilityNodeInfo.obtain(target)
                            bestScore = score
                        }
                    }
                }
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                walk(child, depth + 1)
                @Suppress("DEPRECATION")
                child?.recycle()
            }
        }
        walk(root, 0)
        return best
    }

    private fun findBestSearchSubmitOrSuggestionNode(root: AccessibilityNodeInfo, query: String): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        var bestScore = 0
        val (_, screenH) = currentDisplaySize(this)
        val rect = Rect()
        val queryLower = query.lowercase()

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 16) return
            if (!node.isPassword && !node.isEditable) {
                val text = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                val viewId = node.viewIdResourceName.orEmpty().lowercase()
                val combined = "$text $desc $viewId".lowercase()
                val target = clickableAncestor(node, maxHops = 2)
                if (target != null) {
                    target.getBoundsInScreen(rect)
                    if (rect.width() >= 24 && rect.height() >= 24 && rect.top > screenH * 0.04f) {
                        val score = when {
                            desc.equals("search", ignoreCase = true) || desc.equals("go", ignoreCase = true) -> 105
                            viewId.contains("search_go_btn") || viewId.contains("search_submit") || viewId.contains("action_search") -> 102
                            viewId.contains("line_1") || viewId.contains("omnibox") || viewId.contains("suggestion") -> 90
                            queryLower.length >= 2 && text.lowercase().contains(queryLower) && text.length <= query.length + 24 -> 82
                            combined.contains("search") && rect.top < screenH * 0.65f -> 70
                            else -> 0
                        }
                        if (score > bestScore) {
                            @Suppress("DEPRECATION")
                            best?.recycle()
                            best = AccessibilityNodeInfo.obtain(target)
                            bestScore = score
                        }
                    }
                }
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                walk(child, depth + 1)
                @Suppress("DEPRECATION")
                child?.recycle()
            }
        }
        walk(root, 0)
        return best
    }

    /**
     * Cinematic visual app launch:
     * goes Home -> scans visible icons -> smoothly swipes pages / opens App Drawer ->
     * glides the live AI arrow cursor onto the exact icon -> locks corner brackets -> taps it open!
     * Returns null if the icon couldn't be found via Accessibility so caller can gracefully fall back.
     */
    suspend fun visualOpenApplication(rawQuery: String): ActionResult? {
        val start = System.currentTimeMillis()
        val terms = com.example.platform.applications.InstalledAppsHelper.resolveAppSearchTerms(rawQuery)
        if (terms.isEmpty()) return null
        val displayTarget = terms.first()
        val (w, h) = currentDisplaySize(this)

        AgentCursorOverlay.setSessionActive(this, true, "Finding $displayTarget…")

        // 1. Go to home screen if we are inside another app
        val initialPkg = rootInActiveWindow?.packageName?.toString()
        if (!isLikelyLauncherPackage(initialPkg)) {
            AgentCursorOverlay.showStatus(this, "Going Home…")
            performGlobalAction(GLOBAL_ACTION_HOME)
            delay(760L)
        }

        // Helper to scan current Accessibility tree and tap matching icon with deliberate cursor glide
        suspend fun tryClickMatchOnCurrentScreen(): ActionResult? {
            val root = rootInActiveWindow ?: return null
            try {
                val match = findBestAppIconNode(root, terms) ?: return null
                val (node, matchedLabel) = match
                val rect = Rect()
                node.getBoundsInScreen(rect)
                val glideMs = AgentCursorOverlay.moveToAndTap(
                    context = this,
                    x = rect.exactCenterX(),
                    y = rect.exactCenterY(),
                    label = "Tap · $matchedLabel",
                    longPress = false,
                    targetRect = android.graphics.RectF(rect),
                    durationOverrideMs = 640L,
                )
                delay((glideMs + 140L).coerceIn(580L, 920L))
                val clicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                val ok = if (clicked) true else dispatchTap(rect.exactCenterX(), rect.exactCenterY(), 65L)
                @Suppress("DEPRECATION")
                node.recycle()
                return if (ok) {
                    ActionResult(
                        success = true,
                        message = "Found & tapped $matchedLabel with cursor",
                        durationMs = System.currentTimeMillis() - start,
                    )
                } else null
            } finally {
                @Suppress("DEPRECATION")
                root.recycle()
            }
        }

        // 2. Check current home screen page
        tryClickMatchOnCurrentScreen()?.let { return it }

        // 3. Gently swipe right across up to 4 home screen pages
        for (page in 2..4) {
            AgentCursorOverlay.animateSwipe(
                context = this,
                x1 = w * 0.82f, y1 = h * 0.52f,
                x2 = w * 0.18f, y2 = h * 0.52f,
                durationMs = 460L,
                label = "Searching page $page…",
            )
            dispatchSwipe(w * 0.82f, h * 0.52f, w * 0.18f, h * 0.52f, 460L)
            delay(620L)
            tryClickMatchOnCurrentScreen()?.let { return it }
        }

        // 4. Open App Drawer with a smooth upward swipe and check up to 3 drawer views
        AgentCursorOverlay.animateSwipe(
            context = this,
            x1 = w * 0.50f, y1 = h * 0.80f,
            x2 = w * 0.50f, y2 = h * 0.25f,
            durationMs = 480L,
            label = "Opening App Drawer…",
        )
        dispatchSwipe(w * 0.50f, h * 0.80f, w * 0.50f, h * 0.25f, 480L)
        delay(680L)
        tryClickMatchOnCurrentScreen()?.let { return it }

        for (scroll in 1..2) {
            AgentCursorOverlay.animateSwipe(
                context = this,
                x1 = w * 0.50f, y1 = h * 0.72f,
                x2 = w * 0.50f, y2 = h * 0.28f,
                durationMs = 480L,
                label = "Scrolling for $displayTarget…",
            )
            dispatchSwipe(w * 0.50f, h * 0.72f, w * 0.50f, h * 0.28f, 480L)
            delay(620L)
            tryClickMatchOnCurrentScreen()?.let { return it }
        }

        return null
    }

    private fun isLikelyLauncherPackage(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        val l = pkg.lowercase()
        return l.contains("launcher") || l.contains("home") || l.contains("trebuchet") || l.contains("miui.home")
    }

    private fun findBestAppIconNode(
        root: AccessibilityNodeInfo,
        terms: List<String>,
    ): Pair<AccessibilityNodeInfo, String>? {
        var bestNode: AccessibilityNodeInfo? = null
        var bestLabel = ""
        var bestScore = 0
        val (_, screenH) = currentDisplaySize(this)
        val rect = Rect()

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 14) return
            if (!node.isPassword) {
                val text = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                val candidate = text.ifBlank { desc }
                if (candidate.isNotBlank() && candidate.length <= 40) {
                    node.getBoundsInScreen(rect)
                    // Skip tiny/off-screen nodes and top status bar icons
                    if (rect.width() >= 24 && rect.height() >= 24 && rect.top > screenH * 0.04f && rect.bottom <= screenH) {
                        val score = scoreAppLabelMatch(candidate, terms)
                        if (score > bestScore && (node.isClickable || node.parent?.isClickable == true)) {
                            val target = if (node.isClickable) node else node.parent
                            if (target != null) {
                                @Suppress("DEPRECATION")
                                bestNode?.recycle()
                                bestNode = AccessibilityNodeInfo.obtain(target)
                                bestLabel = candidate.take(22)
                                bestScore = score
                            }
                        }
                    }
                }
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                walk(child, depth + 1)
                @Suppress("DEPRECATION")
                child?.recycle()
            }
        }

        walk(root, 0)
        val found = bestNode ?: return null
        return found to bestLabel
    }

    private suspend fun dispatchTap(x: Float, y: Float, durationMs: Long): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        return dispatch(GestureDescription.Builder().addStroke(stroke).build())
    }

    private suspend fun dispatchSwipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long): Boolean {
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        return dispatch(GestureDescription.Builder().addStroke(stroke).build())
    }

    private suspend fun dispatch(gesture: GestureDescription): Boolean = suspendCancellableCoroutine { cont ->
        val dispatched = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(true)
                }
                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(false)
                }
            },
            null,
        )
        if (!dispatched && cont.isActive) cont.resume(false)
    }

    private fun mapNorm(norm: Int?, dimension: Int): Int? {
        if (norm == null || dimension <= 0) return null
        return ((norm.coerceIn(0, 1000) * dimension) / 1000).coerceIn(1, dimension - 1)
    }

    private fun result(ok: Boolean, msg: String, startMs: Long) = ActionResult(
        success = ok,
        message = msg,
        errorCode = if (ok) null else ErrorCodes.ACCESSIBILITY_STOPPED,
        durationMs = System.currentTimeMillis() - startMs,
    )

    private fun err(msg: String) = ActionResult(false, msg, errorCode = ErrorCodes.COMMAND_INVALID)

    private fun moveCursorToNode(node: AccessibilityNodeInfo, label: String, ripple: Boolean): Long {
        val rect = Rect()
        runCatching { node.getBoundsInScreen(rect) }
        if (rect.width() > 0 && rect.height() > 0) {
            val dur = AgentCursorOverlay.moveToAndTap(
                context = this,
                x = rect.exactCenterX(),
                y = rect.exactCenterY(),
                label = label,
                longPress = false,
                targetRect = android.graphics.RectF(rect),
            )
            if (!ripple) AgentCursorOverlay.showStatus(this, label)
            return dur
        }
        return 0L
    }

    private fun clearNodeCache() {
        synchronized(nodeLock) {
            cachedNodes.values.forEach {
                runCatching {
                    @Suppress("DEPRECATION")
                    it.recycle()
                }
            }
            cachedNodes.clear()
        }
    }

    private fun currentDisplaySize(context: Context): Pair<Int, Int> {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels to dm.heightPixels
        }
    }

    companion object {
        private const val MAX_NODES = 120
        @Volatile
        var instance: FreefallAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _activePackageName = MutableStateFlow<String?>(null)
        val activePackageName: StateFlow<String?> = _activePackageName.asStateFlow()

        /**
         * Scores how closely a launcher icon's text/contentDescription matches target app names
         * using exact, prefix, word, substring, and Damerau-Levenshtein typo tolerance.
         */
        fun scoreAppLabelMatch(label: String, terms: List<String>): Int {
            val l = label.trim()
            if (l.isEmpty()) return 0
            var best = 0
            for (rawTerm in terms) {
                val score = com.example.core.text.FuzzyMatcher.similarityScore(rawTerm, l)
                if (score > best) best = score
            }
            return best
        }

        enum class SubscribeMatch {
            SUBSCRIBE,
            ALREADY_SUBSCRIBED,
            NONE,
        }

        fun classifySubscribeNode(
            text: String,
            contentDescription: String,
            viewId: String = "",
        ): SubscribeMatch {
            val t = text.trim().lowercase()
            val d = contentDescription.trim().lowercase()
            val v = viewId.trim().lowercase()
            if (t == "subscribed" ||
                t.startsWith("subscribed ") ||
                d.startsWith("subscribed") ||
                t.contains("unsubscribe") ||
                d.contains("unsubscribe")
            ) {
                return SubscribeMatch.ALREADY_SUBSCRIBED
            }
            if (t == "subscribe" ||
                t == "subscribe to channel" ||
                d == "subscribe" ||
                d.startsWith("subscribe to ") ||
                v.endsWith("subscribe_button")
            ) {
                return SubscribeMatch.SUBSCRIBE
            }
            return SubscribeMatch.NONE
        }
    }
}
