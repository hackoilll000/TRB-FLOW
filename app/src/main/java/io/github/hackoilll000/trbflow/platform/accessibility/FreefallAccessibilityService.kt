package io.github.hackoilll000.trbflow.platform.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import io.github.hackoilll000.trbflow.core.logging.SanitizedLogger
import io.github.hackoilll000.trbflow.core.model.UiNodeInfo
import io.github.hackoilll000.trbflow.platform.applications.InstalledAppsHelper
import io.github.hackoilll000.trbflow.platform.overlay.AgentCursorOverlay
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

class FreefallAccessibilityService : AccessibilityService() {

    private var lastObservedPackage: String = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        currentInstance = this
        _isConnected.value = true
        SanitizedLogger.i("FreefallAx", "Accessibility service connected.")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString().orEmpty()
        if (pkg.isNotBlank()) lastObservedPackage = pkg
    }

    override fun onInterrupt() {
        SanitizedLogger.w("FreefallAx", "Accessibility service interrupted.")
    }

    override fun onDestroy() {
        currentInstance = null
        _isConnected.value = false
        super.onDestroy()
    }

    fun activePackageName(): String =
        rootInActiveWindow?.packageName?.toString().orEmpty().ifBlank { lastObservedPackage }

    fun captureWindowNodes(): List<UiNodeInfo> {
        val root = rootInActiveWindow ?: return emptyList()
        val dm = resources.displayMetrics
        val w = dm.widthPixels.coerceAtLeast(1)
        val h = dm.heightPixels.coerceAtLeast(1)
        val collected = mutableListOf<UiNodeInfo>()
        var nextId = 1

        fun visit(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 18 || collected.size >= 80) return
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val rawText = node.text?.toString().orEmpty().trim()
            val rawDesc = node.contentDescription?.toString().orEmpty().trim()
            val isPass = node.isPassword
            val safeLabel = if (isPass) "••••" else rawText.ifBlank { rawDesc }
            if (!rect.isEmpty && (node.isClickable || node.isEditable || safeLabel.isNotBlank())) {
                val cx = (((rect.centerX().toFloat() / w) * 1000f).roundToInt()).coerceIn(0, 1000)
                val cy = (((rect.centerY().toFloat() / h) * 1000f).roundToInt()).coerceIn(0, 1000)
                collected.add(
                    UiNodeInfo(
                        id = nextId++,
                        label = safeLabel.take(80),
                        className = node.className?.toString().orEmpty(),
                        isClickable = node.isClickable,
                        isEditable = node.isEditable,
                        isPassword = isPass,
                        packageName = node.packageName?.toString().orEmpty(),
                        normCenterX = cx,
                        normCenterY = cy,
                        boundsLeft = rect.left,
                        boundsTop = rect.top,
                        boundsRight = rect.right,
                        boundsBottom = rect.bottom,
                        viewIdName = node.viewIdResourceName.orEmpty(),
                        contentDesc = if (isPass) "" else rawDesc.take(80),
                    )
                )
            }
            for (i in 0 until node.childCount) {
                visit(node.getChild(i), depth + 1)
            }
        }

        visit(root, 0)
        return collected
    }

    fun performTapNormalized(normX: Int, normY: Int): Boolean {
        val dm = resources.displayMetrics
        val px = ((normX.coerceIn(0, 1000) / 1000f) * dm.widthPixels)
        val py = ((normY.coerceIn(0, 1000) / 1000f) * dm.heightPixels)
        return dispatchPointGesture(px, py, 75L)
    }

    fun performLongPressNormalized(normX: Int, normY: Int): Boolean {
        val dm = resources.displayMetrics
        val px = ((normX.coerceIn(0, 1000) / 1000f) * dm.widthPixels)
        val py = ((normY.coerceIn(0, 1000) / 1000f) * dm.heightPixels)
        return dispatchPointGesture(px, py, 650L)
    }

    fun performSwipeNormalized(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long = 320L): Boolean {
        val dm = resources.displayMetrics
        val p1x = (x1.coerceIn(0, 1000) / 1000f) * dm.widthPixels
        val p1y = (y1.coerceIn(0, 1000) / 1000f) * dm.heightPixels
        val p2x = (x2.coerceIn(0, 1000) / 1000f) * dm.widthPixels
        val p2y = (y2.coerceIn(0, 1000) / 1000f) * dm.heightPixels
        val path = Path().apply {
            moveTo(p1x, p1y)
            lineTo(p2x, p2y)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(80L, 1200L))
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun performTypeText(text: String, targetNodeId: Int? = null): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = findEditableNode(root, targetNodeId) ?: return false
        if (target.isPassword) return false

        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        target.performAction(AccessibilityNodeInfo.ACTION_CLICK)

        val existing = target.text?.toString().orEmpty()
        val hintText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) target.hintText?.toString() else null
        val combined = if (existing.isBlank() || existing == hintText) text else "$existing\n$text"
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, combined)
        }
        if (target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            return true
        }
        // Fallback: Clipboard + Paste
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("TRB Flow", text))
        return target.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    fun setExactTextInFocusedField(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = findEditableNode(root, null) ?: return false
        if (target.isPassword) return false
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    suspend fun performInAppFind(query: String, cursorOverlay: AgentCursorOverlay): String {
        val searchTokens = listOf("search", "find", "khoj", "magnify")
        val nodes = captureWindowNodes()
        val searchBtn = nodes.firstOrNull { n ->
            searchTokens.any { tok ->
                n.label.contains(tok, true) || n.contentDesc.contains(tok, true) || n.viewIdName.contains(tok, true)
            }
        }
        if (searchBtn != null) {
            cursorOverlay.pulseClick(searchBtn.normCenterX, searchBtn.normCenterY, "Tapping Search")
            performTapNormalized(searchBtn.normCenterX, searchBtn.normCenterY)
            delay(650L)
        }
        val typed = setExactTextInFocusedField(query)
        if (typed) {
            cursorOverlay.showLiveHud("Typed \"$query\"", 500, 160)
            delay(450L)
            val updatedNodes = captureWindowNodes()
            val submitBtn = updatedNodes.firstOrNull { n ->
                n.isClickable && (n.label.contains("search", true) || n.contentDesc.contains("search", true) || n.normCenterY > 700)
            }
            if (submitBtn != null) {
                cursorOverlay.pulseClick(submitBtn.normCenterX, submitBtn.normCenterY, "Searching…")
                performTapNormalized(submitBtn.normCenterX, submitBtn.normCenterY)
            }
            return "Searched \"$query\" inside ${activePackageName()}"
        }
        return "Focused ${activePackageName()} (no editable search box visible)"
    }

    /**
     * Opens ZArchiver or File Explorer, taps + -> New File, enters [fileName], opens editor, and types [code] live.
     */
    suspend fun automateZArchiverCreateAndType(
        fileName: String,
        code: String,
        explorerHint: String,
        cursorOverlay: AgentCursorOverlay,
        appsHelper: InstalledAppsHelper,
    ): String {
        // Copy full code to clipboard as reliable backup for any Android text/code editor
        runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText(fileName, code))
        }

        val launched = appsHelper.launchBestMatch(explorerHint)
        if (launched.isFailure) {
            return "Saved $fileName in Documents/TRB Flow/ ($explorerHint not installed; code copied to clipboard)."
        }
        cursorOverlay.showLiveHud("Opening ${launched.getOrNull()?.label ?: explorerHint}…", 500, 480)
        delay(1300L)

        // Step 1: Tap '+' / Create / FAB button (ZArchiver bottom-right FAB or top-menu Add)
        var nodes = captureWindowNodes()
        val addBtn = nodes.firstOrNull { n ->
            n.isClickable && (
                n.viewIdName.contains("fab", true) ||
                    n.viewIdName.contains("add", true) ||
                    n.contentDesc.contains("create", true) ||
                    n.contentDesc.contains("new", true) ||
                    n.contentDesc.contains("add", true) ||
                    n.label == "+"
                )
        }
        if (addBtn != null) {
            cursorOverlay.pulseClick(addBtn.normCenterX, addBtn.normCenterY, "Tap + Create")
            performTapNormalized(addBtn.normCenterX, addBtn.normCenterY)
        } else {
            // Standard ZArchiver FAB location at bottom-right
            cursorOverlay.pulseClick(890, 880, "Tap + FAB")
            performTapNormalized(890, 880)
        }
        delay(750L)

        // Step 2: Look for "New file" / "Create file" / "File" menu item
        nodes = captureWindowNodes()
        val newFileItem = nodes.firstOrNull { n ->
            n.label.contains("new file", true) ||
                n.label.contains("create file", true) ||
                n.label.contains("create new file", true) ||
                n.label.equals("file", true) ||
                n.contentDesc.contains("new file", true)
        }
        if (newFileItem != null) {
            cursorOverlay.pulseClick(newFileItem.normCenterX, newFileItem.normCenterY, "Tap New File")
            performTapNormalized(newFileItem.normCenterX, newFileItem.normCenterY)
            delay(700L)
        }

        // Step 3: Enter fileName into dialog input if visible, then tap OK / Create
        if (setExactTextInFocusedField(fileName)) {
            cursorOverlay.showLiveHud("Naming $fileName", 500, 420)
            delay(350L)
            nodes = captureWindowNodes()
            val okBtn = nodes.firstOrNull { n ->
                n.isClickable && (n.label.equals("ok", true) || n.label.equals("create", true) || n.label.equals("save", true))
            }
            if (okBtn != null) {
                cursorOverlay.pulseClick(okBtn.normCenterX, okBtn.normCenterY, "Create $fileName")
                performTapNormalized(okBtn.normCenterX, okBtn.normCenterY)
                delay(900L)
            }
        }

        // Step 3b: ZArchiver often returns to the folder list after creating an empty file.
        // If no editable editor field is visible yet, find and open the newly created file!
        if (rootInActiveWindow?.let { findEditableNode(it, null) } == null) {
            nodes = captureWindowNodes()
            val createdEntry = nodes.firstOrNull { n ->
                n.label.equals(fileName, true) || n.label.contains(fileName, true)
            }
            if (createdEntry != null) {
                cursorOverlay.pulseClick(createdEntry.normCenterX, createdEntry.normCenterY, "Open $fileName")
                performTapNormalized(createdEntry.normCenterX, createdEntry.normCenterY)
                delay(750L)

                nodes = captureWindowNodes()
                val editOption = nodes.firstOrNull { n ->
                    n.label.equals("edit", true) ||
                        n.label.equals("open", true) ||
                        n.label.contains("text editor", true) ||
                        n.label.equals("text", true)
                }
                if (editOption != null) {
                    cursorOverlay.pulseClick(editOption.normCenterX, editOption.normCenterY, "Open Editor")
                    performTapNormalized(editOption.normCenterX, editOption.normCenterY)
                    delay(850L)
                }
            }
        }

        // Step 4: If an editor input field is now open, type the code line-by-line!
        val lines = code.lines()
        val buffer = StringBuilder()
        var typedIntoEditor = false
        for ((i, line) in lines.withIndex()) {
            buffer.append(line)
            if (i < lines.lastIndex) buffer.append('\n')
            if (setExactTextInFocusedField(buffer.toString())) {
                typedIntoEditor = true
                cursorOverlay.showLiveHud("Typing line ${i + 1}/${lines.size}", 480, 360)
                delay(90L)
            } else {
                break
            }
        }

        return if (typedIntoEditor) {
            "Automated $explorerHint: created $fileName & typed ${lines.size} lines!"
        } else {
            "Saved $fileName to Documents/TRB Flow/, opened $explorerHint & copied code to clipboard."
        }
    }

    private fun dispatchPointGesture(px: Float, py: Float, durationMs: Long): Boolean {
        val path = Path().apply { moveTo(px, py) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    private fun findEditableNode(root: AccessibilityNodeInfo, targetId: Int?): AccessibilityNodeInfo? {
        val all = mutableListOf<AccessibilityNodeInfo>()
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null) return
            if (n.isEditable && !n.isPassword) all.add(n)
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(root)
        if (all.isEmpty()) return null
        if (targetId != null && targetId in 1..all.size) return all[targetId - 1]
        return all.firstOrNull { it.isFocused } ?: all.first()
    }

    companion object {
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        @Volatile
        var currentInstance: FreefallAccessibilityService? = null
            private set
    }
}
