package io.github.hackoilll000.trbflow.platform.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.speech.tts.TextToSpeech
import io.github.hackoilll000.trbflow.core.logging.SanitizedLogger
import io.github.hackoilll000.trbflow.core.model.ActionResult
import io.github.hackoilll000.trbflow.core.model.AgentCommand
import io.github.hackoilll000.trbflow.core.model.CommandType
import io.github.hackoilll000.trbflow.core.model.ExecutionMode
import io.github.hackoilll000.trbflow.core.model.ObservationSource
import io.github.hackoilll000.trbflow.core.model.ScreenObservation
import io.github.hackoilll000.trbflow.domain.agent.AndroidInteractionEngine
import io.github.hackoilll000.trbflow.domain.commands.OfflineCodeGenerator
import io.github.hackoilll000.trbflow.platform.applications.InstalledAppsHelper
import io.github.hackoilll000.trbflow.platform.files.MobileFileCreator
import io.github.hackoilll000.trbflow.platform.media.MobileMediaAndWebHelper
import io.github.hackoilll000.trbflow.platform.overlay.AgentCursorOverlay
import io.github.hackoilll000.trbflow.platform.screen_capture.ScreenCaptureService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

class NativeAndroidInteractionEngine(
    private val context: Context,
    private val cursorOverlay: AgentCursorOverlay,
    private val fileCreator: MobileFileCreator,
    private val mediaHelper: MobileMediaAndWebHelper,
    private val appsHelper: InstalledAppsHelper,
) : AndroidInteractionEngine {

    private var tts: TextToSpeech? = null
    @Volatile
    private var ttsReady = false

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
                ttsReady = true
            }
        }
    }

    override suspend fun observeCurrentScreen(): ScreenObservation = withContext(Dispatchers.Main) {
        val ax = FreefallAccessibilityService.currentInstance
        val cap = ScreenCaptureService.instance
        val dm = context.resources.displayMetrics
        val nodes = ax?.captureWindowNodes().orEmpty()
        val shot = cap?.captureJpegBase64(65)
        val source = when {
            ax != null && shot != null -> ObservationSource.HYBRID
            ax != null -> ObservationSource.ACCESSIBILITY_TREE
            shot != null -> ObservationSource.MEDIA_PROJECTION_SCREENSHOT
            else -> ObservationSource.NONE
        }
        val pkg = ax?.activePackageName().orEmpty().ifBlank { context.packageName }
        ScreenObservation(
            source = source,
            activePackage = pkg,
            displayWidthPx = dm.widthPixels,
            displayHeightPx = dm.heightPixels,
            nodes = nodes,
            screenshotJpegBase64 = shot,
            summaryText = "Package=$pkg, nodes=${nodes.size}, screenshot=${shot != null}",
        )
    }

    override suspend fun executeCommand(command: AgentCommand, mode: ExecutionMode): ActionResult {
        if (mode == ExecutionMode.DRY_RUN) {
            return ActionResult(true, "Dry-run preview: ${command.rawLine}")
        }

        val ax = FreefallAccessibilityService.currentInstance
        return when (command.type) {
            CommandType.OBSERVE_SCREEN -> {
                val obs = observeCurrentScreen()
                ActionResult(true, "Observed ${obs.activePackage} (${obs.nodes.size} UI nodes)")
            }

            CommandType.WAIT -> {
                val ms = command.args["ms"]?.toLongOrNull()?.coerceIn(100L, 5000L) ?: 800L
                delay(ms)
                ActionResult(true, "Waited ${ms}ms")
            }

            CommandType.DONE, CommandType.PAUSE, CommandType.RESUME, CommandType.STOP -> {
                ActionResult(true, command.args["text"].orEmpty().ifBlank { command.type.wireVerb })
            }

            CommandType.SAY, CommandType.NOTE -> {
                ActionResult(true, command.args["text"].orEmpty().ifBlank { command.rawLine })
            }

            CommandType.POINT -> {
                val x = command.args["x"]?.toIntOrNull() ?: 500
                val y = command.args["y"]?.toIntOrNull() ?: 500
                val label = command.args["label"] ?: "Target"
                cursorOverlay.showLiveHud(label, x, y)
                ActionResult(true, "Pointed at ($x,$y)")
            }

            CommandType.TAP -> {
                val x = command.args["x"]?.toIntOrNull() ?: return ActionResult(false, "Missing x coordinate")
                val y = command.args["y"]?.toIntOrNull() ?: return ActionResult(false, "Missing y coordinate")
                cursorOverlay.pulseClick(x, y, command.args["label"] ?: "Tap")
                if (ax == null) return ActionResult(false, "Enable TRB Flow Accessibility to tap across apps")
                val ok = withContext(Dispatchers.Main) { ax.performTapNormalized(x, y) }
                ActionResult(ok, if (ok) "Tapped ($x,$y)" else "Tap gesture failed")
            }

            CommandType.LONG_PRESS -> {
                val x = command.args["x"]?.toIntOrNull() ?: 500
                val y = command.args["y"]?.toIntOrNull() ?: 500
                cursorOverlay.pulseClick(x, y, "Long press")
                if (ax == null) return ActionResult(false, "Accessibility required for long press")
                val ok = withContext(Dispatchers.Main) { ax.performLongPressNormalized(x, y) }
                ActionResult(ok, if (ok) "Long pressed ($x,$y)" else "Long press failed")
            }

            CommandType.SWIPE -> {
                val x1 = command.args["x1"]?.toIntOrNull() ?: 500
                val y1 = command.args["y1"]?.toIntOrNull() ?: 700
                val x2 = command.args["x2"]?.toIntOrNull() ?: 500
                val y2 = command.args["y2"]?.toIntOrNull() ?: 300
                cursorOverlay.showLiveHud("Swiping…", x2, y2)
                if (ax == null) return ActionResult(false, "Accessibility required for swipe")
                val ok = withContext(Dispatchers.Main) { ax.performSwipeNormalized(x1, y1, x2, y2) }
                ActionResult(ok, if (ok) "Swiped ($x1,$y1)->($x2,$y2)" else "Swipe failed")
            }

            CommandType.SCROLL -> {
                val dir = command.args["direction"]?.lowercase() ?: "down"
                val (y1, y2) = if (dir == "up") 320 to 760 else 760 to 320
                val (x1, x2) = when (dir) {
                    "left" -> 800 to 200
                    "right" -> 200 to 800
                    else -> 500 to 500
                }
                cursorOverlay.showLiveHud("Scroll $dir", x2, y2)
                if (ax == null) return ActionResult(false, "Accessibility required for scroll")
                val ok = withContext(Dispatchers.Main) { ax.performSwipeNormalized(x1, y1, x2, y2) }
                ActionResult(ok, if (ok) "Scrolled $dir" else "Scroll failed")
            }

            CommandType.TYPE_TEXT -> {
                val text = command.args["text"].orEmpty()
                val nodeId = command.args["node_id"]?.toIntOrNull()
                if (ax == null) return ActionResult(false, "Enable Accessibility to type into active apps")
                cursorOverlay.showLiveHud("Typing…", 500, 320)
                val ok = withContext(Dispatchers.Main) { ax.performTypeText(text, nodeId) }
                ActionResult(ok, if (ok) "Typed \"${text.take(30)}\"" else "No editable field focused")
            }

            CommandType.OPEN_APPLICATION -> {
                val appQuery = command.args["app"].orEmpty()
                cursorOverlay.showLiveHud("Opening $appQuery…", 500, 500)
                appsHelper.launchBestMatch(appQuery).fold(
                    onSuccess = { ActionResult(true, "Opened ${it.label}") },
                    onFailure = { ActionResult(false, it.message ?: "App not found") },
                )
            }

            CommandType.OPEN_URL -> {
                val url = (command.args["url"] ?: command.args["text"]).orEmpty()
                cursorOverlay.showLiveHud("Opening web…", 500, 280)
                mediaHelper.openHttpsUrl(url).fold(
                    onSuccess = { ActionResult(true, it) },
                    onFailure = { ActionResult(false, it.message ?: "Unable to open URL") },
                )
            }

            CommandType.WRITE_CODE -> executeWriteCode(command, ax)

            CommandType.CREATE_FILE -> {
                val fileName = command.args["name"].orEmpty()
                val content = command.args["content"].orEmpty()
                fileCreator.createDocument(fileName, content).fold(
                    onSuccess = { saved ->
                        fileCreator.tryOpenFileForEditing(saved.mediaStoreUri)
                        ActionResult(true, "Created ${saved.displayPath}")
                    },
                    onFailure = { ActionResult(false, it.message ?: "File creation failed") },
                )
            }

            CommandType.VOICE_NOTE -> {
                val text = command.args["text"].orEmpty()
                val fileName = "voice_note_${System.currentTimeMillis() / 1000}.txt"
                fileCreator.createDocument(fileName, text).fold(
                    onSuccess = { ActionResult(true, "Saved note: ${it.displayPath}") },
                    onFailure = { ActionResult(false, it.message ?: "Unable to save note") },
                )
            }

            CommandType.FIND_IN_APP -> {
                val query = command.args["query"].orEmpty()
                if (ax == null) {
                    val encoded = java.net.URLEncoder.encode(query, "UTF-8")
                    mediaHelper.openHttpsUrl("https://www.google.com/search?q=$encoded")
                    return ActionResult(true, "Opened web search for \"$query\" (enable Accessibility for in-app tapping)")
                }
                val msg = ax.performInAppFind(query, cursorOverlay)
                ActionResult(true, msg)
            }

            CommandType.RESEARCH -> {
                val topic = command.args["text"].orEmpty()
                cursorOverlay.showLiveHud("Researching…", 500, 320)
                mediaHelper.runResearch(topic).fold(
                    onSuccess = { ActionResult(true, it) },
                    onFailure = { ActionResult(false, it.message ?: "Research failed") },
                )
            }

            CommandType.DOWNLOAD_IMAGE -> {
                val target = command.args["target"].orEmpty()
                cursorOverlay.showLiveHud("Saving image…", 500, 420)
                mediaHelper.downloadImage(target).fold(
                    onSuccess = { ActionResult(true, it) },
                    onFailure = { ActionResult(false, it.message ?: "Image download failed") },
                )
            }

            CommandType.CAPTURE_PHOTO -> mediaHelper.triggerCameraCapture().fold(
                onSuccess = { ActionResult(true, it) },
                onFailure = { ActionResult(false, it.message ?: "Camera launch failed") },
            )

            CommandType.RECORD_MEDIA -> {
                val kind = command.args["kind"] ?: "video"
                mediaHelper.triggerMediaRecorder(kind).fold(
                    onSuccess = { ActionResult(true, it) },
                    onFailure = { ActionResult(false, it.message ?: "Recorder launch failed") },
                )
            }

            CommandType.DRAW_SKETCH -> {
                val subj = command.args["text"].orEmpty().ifBlank { "TRB Flow Art" }
                mediaHelper.drawOfflineSketch(subj).fold(
                    onSuccess = { ActionResult(true, it) },
                    onFailure = { ActionResult(false, it.message ?: "Sketch failed") },
                )
            }

            CommandType.BACK -> performGlobalAction(ax, AccessibilityService.GLOBAL_ACTION_BACK, "Back")
            CommandType.HOME -> performGlobalAction(ax, AccessibilityService.GLOBAL_ACTION_HOME, "Home")
            CommandType.RECENTS -> performGlobalAction(ax, AccessibilityService.GLOBAL_ACTION_RECENTS, "Recents")
            CommandType.NOTIFICATIONS -> performGlobalAction(ax, AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "Notifications")
            CommandType.QUICK_SETTINGS -> performGlobalAction(ax, AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS, "Quick Settings")
        }
    }

    private suspend fun executeWriteCode(command: AgentCommand, ax: FreefallAccessibilityService?): ActionResult {
        val goal = command.args["goal"].orEmpty()
        val spec = OfflineCodeGenerator.generateForGoal(goal.ifBlank { command.args["name"].orEmpty() })
        val fileName = command.args["name"]?.takeIf { it.isNotBlank() } ?: spec.fileName
        val code = command.args["code"]?.takeIf { it.isNotBlank() } ?: spec.code
        val explorerHint = command.args["app"]?.takeIf { it.isNotBlank() } ?: "ZArchiver"

        // Always persist real file in Documents/TRB Flow/ first
        val saved = fileCreator.createDocument(fileName, code).getOrElse {
            return ActionResult(false, "Failed to save $fileName: ${it.message}")
        }

        // If Accessibility is enabled, automate ZArchiver / File Explorer -> New File -> live typing!
        if (ax != null) {
            val automationMsg = ax.automateZArchiverCreateAndType(
                fileName = saved.fileName,
                code = code,
                explorerHint = explorerHint,
                cursorOverlay = cursorOverlay,
                appsHelper = appsHelper,
            )
            return ActionResult(true, automationMsg)
        }

        // Without Accessibility: copy code to Clipboard + open ZArchiver or safe text editor
        withContext(Dispatchers.Main) {
            runCatching {
                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cb?.setPrimaryClip(ClipData.newPlainText(saved.fileName, code))
            }
        }
        val explorerLaunched = appsHelper.launchBestMatch(explorerHint).isSuccess
        if (!explorerLaunched) {
            fileCreator.tryOpenFileForEditing(saved.mediaStoreUri)
        }
        return ActionResult(
            true,
            "Saved ${saved.displayPath} & copied code to clipboard (opened $explorerHint; paste directly or enable Accessibility for auto-typing).",
        )
    }

    private suspend fun performGlobalAction(
        ax: FreefallAccessibilityService?,
        action: Int,
        label: String,
    ): ActionResult {
        if (ax == null) return ActionResult(false, "Enable Accessibility for $label")
        val ok = withContext(Dispatchers.Main) { ax.performGlobalAction(action) }
        return ActionResult(ok, if (ok) "Performed $label" else "$label failed")
    }

    override suspend fun highlightTarget(normX: Int, normY: Int, label: String) {
        cursorOverlay.showLiveHud(label, normX, normY)
    }

    override suspend fun showLiveStatus(message: String) {
        cursorOverlay.showLiveHud(message)
    }

    override suspend fun clearHighlights() {
        delay(550L)
        cursorOverlay.hide()
    }

    override fun speakFeedback(message: String) {
        if (!ttsReady) return
        runCatching {
            tts?.speak(message.take(220), TextToSpeech.QUEUE_FLUSH, null, "trb_${System.currentTimeMillis()}")
        }.onFailure { SanitizedLogger.w("TTS", "Speak skipped: ${it.message}") }
    }
}
