package com.example.platform.accessibility

import android.content.Context
import com.example.core.model.ActionResult
import com.example.core.model.AgentCommand
import com.example.core.model.CommandType
import com.example.core.model.ErrorCodes
import com.example.core.model.ObservationSource
import com.example.core.model.ScreenObservation
import com.example.domain.agent.AndroidInteractionEngine
import com.example.platform.applications.InstalledAppsHelper
import com.example.platform.media.MobileMediaAndWebHelper
import com.example.platform.screen_capture.ScreenCaptureService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Concrete Android interaction engine coordinating AccessibilityService, MediaProjection frames,
 * Scoped-Storage files/media, HTTPS research, Camera/Audio intents, and PackageManager app launching.
 */
class NativeAndroidInteractionEngine(
    private val context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
) : AndroidInteractionEngine {

    @Volatile
    private var paused = false

    @Volatile
    private var lastLaunchedPackage: String? = null

    @Volatile
    private var lastTargetAppQuery: String? = null

    override suspend fun execute(command: AgentCommand): ActionResult {
        if (paused) {
            return ActionResult(false, "Execution paused by user.", errorCode = ErrorCodes.PERMISSION_MISSING)
        }
        return when (command.type) {
            CommandType.OPEN_APPLICATION -> {
                val appName = command.args["app"].orEmpty()
                if (MobileMediaAndWebHelper.looksLikeUrl(appName)) {
                    com.example.platform.overlay.AgentCursorOverlay.showStatus(context, "Opening $appName…")
                    return MobileMediaAndWebHelper.openWebsite(context, appName).fold(
                        onSuccess = { msg ->
                            com.example.platform.overlay.AgentCursorOverlay.showStatus(context, msg)
                            ActionResult(true, msg)
                        },
                        onFailure = { err ->
                            ActionResult(false, err.message ?: "Website open failed.", errorCode = ErrorCodes.COMMAND_INVALID)
                        },
                    )
                }
                lastTargetAppQuery = appName
                val apps = runCatching { InstalledAppsHelper.listLaunchableApps(context) }.getOrDefault(emptyList())
                lastLaunchedPackage = InstalledAppsHelper.findBestMatchingApp(apps, appName)?.packageName

                val service = FreefallAccessibilityService.instance
                if (service != null && !InstalledAppsHelper.isSettingsSubPanel(appName)) {
                    val visualResult = service.visualOpenApplication(appName)
                    if (visualResult != null && visualResult.success) {
                        return visualResult
                    }
                }
                com.example.platform.overlay.AgentCursorOverlay.showStatus(context, "Opening $appName…")
                val res = InstalledAppsHelper.launchAppByNameOrPackage(context, appName)
                res.fold(
                    onSuccess = {
                        com.example.platform.overlay.AgentCursorOverlay.showStatus(context, it)
                        ActionResult(true, it)
                    },
                    onFailure = { ActionResult(false, it.message ?: "App launch failed.", errorCode = ErrorCodes.COMMAND_INVALID) },
                )
            }
            CommandType.OPEN_URL -> {
                val url = command.args["url"] ?: command.args["text"].orEmpty()
                com.example.platform.overlay.AgentCursorOverlay.showStatus(context, "Opening website…")
                MobileMediaAndWebHelper.openWebsite(context, url).fold(
                    onSuccess = { msg ->
                        com.example.platform.overlay.AgentCursorOverlay.showStatus(context, msg)
                        ActionResult(true, msg)
                    },
                    onFailure = { err ->
                        ActionResult(false, err.message ?: "Could not open website.", errorCode = ErrorCodes.COMMAND_INVALID)
                    },
                )
            }
            CommandType.RESEARCH -> {
                val topic = command.args["text"].orEmpty().trim()
                com.example.platform.overlay.AgentCursorOverlay.showStatus(context, "Researching ${topic.take(18)}…")
                val res = withContext(Dispatchers.IO) {
                    MobileMediaAndWebHelper.researchTopic(httpClient, topic)
                }
                res.fold(
                    onSuccess = { r ->
                        val noteSlug = "Research_${r.title.replace(Regex("""[^a-zA-Z0-9_-]"""), "_").take(28)}.md"
                        val noteBody = buildString {
                            appendLine("# ${r.title}")
                            appendLine()
                            appendLine(r.summary)
                            if (!r.sourceUrl.isNullOrBlank()) {
                                appendLine()
                                appendLine("Source: ${r.sourceUrl}")
                            }
                        }
                        val saved = com.example.platform.files.MobileFileCreator.createTextDocument(
                            context = context,
                            rawFileName = noteSlug,
                            rawContent = noteBody,
                        ).getOrNull()
                        val savedMsg = if (saved != null) "\n\nSaved research note: ${saved.displayPath}" else ""
                        com.example.platform.overlay.AgentCursorOverlay.showStatus(context, "Research ready")
                        ActionResult(true, "${r.title}\n\n${r.summary}$savedMsg")
                    },
                    onFailure = { err ->
                        ActionResult(false, err.message ?: "Online research failed.", errorCode = ErrorCodes.NETWORK_DISCONNECTED)
                    },
                )
            }
            CommandType.DOWNLOAD_IMAGE -> {
                val target = command.args["target"] ?: command.args["text"].orEmpty()
                com.example.platform.overlay.AgentCursorOverlay.showStatus(context, "Downloading image…")
                val res = withContext(Dispatchers.IO) {
                    MobileMediaAndWebHelper.downloadImage(context, httpClient, target)
                }
                res.fold(
                    onSuccess = { media ->
                        com.example.platform.overlay.AgentCursorOverlay.showStatus(context, "Saved ${media.fileName}")
                        ActionResult(true, "Downloaded image ${media.fileName} to ${media.displayPath} (${media.bytesWritten / 1024} KB).")
                    },
                    onFailure = { err ->
                        ActionResult(false, err.message ?: "Image download failed.", errorCode = ErrorCodes.NETWORK_DISCONNECTED)
                    },
                )
            }
            CommandType.CAPTURE_PHOTO -> {
                val service = FreefallAccessibilityService.instance
                if (service != null) {
                    val shutterRes = service.tapCameraShutterIfOpen(videoMode = false)
                    if (shutterRes != null && shutterRes.success) return shutterRes
                }
                com.example.platform.overlay.AgentCursorOverlay.showStatus(context, "Opening Camera…")
                MobileMediaAndWebHelper.launchCameraCapture(context, videoMode = false).fold(
                    onSuccess = { msg -> ActionResult(true, msg) },
                    onFailure = { err -> ActionResult(false, err.message ?: "Could not open Camera.", errorCode = ErrorCodes.COMMAND_INVALID) },
                )
            }
            CommandType.RECORD_MEDIA -> {
                val kind = command.args["kind"] ?: "video"
                if (kind == "audio") {
                    com.example.platform.overlay.AgentCursorOverlay.showStatus(context, "Starting Audio Recorder…")
                    return MobileMediaAndWebHelper.launchAudioRecorder(context).fold(
                        onSuccess = { msg -> ActionResult(true, msg) },
                        onFailure = { err -> ActionResult(false, err.message ?: "No audio recorder app found.", errorCode = ErrorCodes.AUDIO_FAILED) },
                    )
                }
                val service = FreefallAccessibilityService.instance
                if (service != null) {
                    val shutterRes = service.tapCameraShutterIfOpen(videoMode = true)
                    if (shutterRes != null && shutterRes.success) return shutterRes
                }
                com.example.platform.overlay.AgentCursorOverlay.showStatus(context, "Opening Video Recorder…")
                MobileMediaAndWebHelper.launchCameraCapture(context, videoMode = true).fold(
                    onSuccess = { msg -> ActionResult(true, msg) },
                    onFailure = { err -> ActionResult(false, err.message ?: "Could not start video recording.", errorCode = ErrorCodes.COMMAND_INVALID) },
                )
            }
            CommandType.DRAW_SKETCH -> {
                val subject = command.args["text"].orEmpty().trim().ifBlank { "TRB Flow Sketch" }
                val service = FreefallAccessibilityService.instance
                if (service != null) {
                    val canvasRes = service.performDrawSketchOnCanvas(subject)
                    if (canvasRes != null && canvasRes.success) return canvasRes
                }
                com.example.platform.overlay.AgentCursorOverlay.showStatus(context, "Drawing $subject…")
                MobileMediaAndWebHelper.drawSketchImage(context, subject).fold(
                    onSuccess = { media ->
                        com.example.platform.overlay.AgentCursorOverlay.showStatus(context, "Saved drawing")
                        ActionResult(true, "Drew \"$subject\" and saved artwork to ${media.displayPath} (${media.bytesWritten / 1024} KB).")
                    },
                    onFailure = { err ->
                        ActionResult(false, err.message ?: "Could not draw sketch.", errorCode = ErrorCodes.STORAGE_INSUFFICIENT)
                    },
                )
            }
            CommandType.VOICE_NOTE -> {
                val noteText = command.args["text"].orEmpty().trim()
                val content = noteText.ifBlank { "Live voice note started in TRB Flow." }
                val saved = com.example.platform.files.MobileFileCreator.createTextDocument(
                    context = context,
                    rawFileName = null,
                    rawContent = content,
                )
                val typedIntoScreen = if (noteText.isNotBlank()) {
                    FreefallAccessibilityService.instance?.performCommand(
                        command.copy(type = CommandType.TYPE_TEXT, args = mapOf("text" to noteText))
                    )?.success == true
                } else false

                saved.fold(
                    onSuccess = { res ->
                        val suffix = if (typedIntoScreen) " and typed into open note." else "."
                        ActionResult(true, "Saved voice note to ${res.displayPath}$suffix")
                    },
                    onFailure = { err ->
                        if (typedIntoScreen) ActionResult(true, "Typed voice note into active screen.")
                        else ActionResult(false, err.message ?: "Could not save voice note.", errorCode = ErrorCodes.STORAGE_INSUFFICIENT)
                    },
                )
            }
            CommandType.WAIT -> {
                val ms = (command.args["ms"]?.toLongOrNull() ?: 500L).coerceIn(50L, 10_000L)
                delay(ms)
                ActionResult(true, "Waited ${ms} ms.")
            }
            CommandType.OBSERVE_SCREEN -> {
                com.example.platform.overlay.AgentCursorOverlay.showStatus(context, "Scanning screen…")
                val obs = observeScreen()
                ActionResult(true, obs.summaryText.ifBlank { "Screen observation captured." })
            }
            CommandType.POINT -> {
                val nx = command.args["x"]?.toIntOrNull()
                val ny = command.args["y"]?.toIntOrNull()
                val dm = context.resources.displayMetrics
                if (nx != null && ny != null) {
                    val x = (nx.coerceIn(0, 1000) * dm.widthPixels) / 1000f
                    val y = (ny.coerceIn(0, 1000) * dm.heightPixels) / 1000f
                    com.example.platform.overlay.AgentCursorOverlay.moveToAndTap(
                        context, x, y, label = command.args["text"].orEmpty().ifBlank { "Point" }
                    )
                }
                ActionResult(true, command.args["text"] ?: "Pointed at target.")
            }
            CommandType.CREATE_FILE -> {
                val fileName = command.args["name"]
                val content = command.args["content"]
                com.example.platform.overlay.AgentCursorOverlay.showStatus(context, "Creating file…")
                val created = com.example.platform.files.MobileFileCreator.createTextDocument(
                    context = context,
                    rawFileName = fileName,
                    rawContent = content,
                )
                created.fold(
                    onSuccess = { res ->
                        com.example.platform.overlay.AgentCursorOverlay.showStatus(context, "Saved ${res.fileName}")
                        ActionResult(true, "Created file ${res.fileName} in ${res.displayPath} (${res.bytesWritten} bytes).")
                    },
                    onFailure = { err ->
                        ActionResult(false, "Could not create file: ${err.message}", errorCode = ErrorCodes.STORAGE_INSUFFICIENT)
                    },
                )
            }
            CommandType.FIND_IN_APP -> {
                val query = command.args["query"].orEmpty().trim()
                if (query.isEmpty()) {
                    return ActionResult(false, "Missing search query.", errorCode = ErrorCodes.COMMAND_INVALID)
                }
                val expectedApp = command.args["app"]?.takeIf { it.isNotBlank() } ?: lastTargetAppQuery.orEmpty()
                val enriched = if (expectedApp.isNotBlank()) {
                    command.copy(args = command.args + ("app" to expectedApp))
                } else command

                val service = FreefallAccessibilityService.instance
                if (service != null) {
                    val axRes = service.performCommand(enriched)
                    if (axRes.success) return axRes
                    val fallbackPkg = FreefallAccessibilityService.activePackageName.value ?: lastLaunchedPackage
                    val intentRes = InstalledAppsHelper.launchInAppSearchFallback(context, fallbackPkg, query)
                    if (intentRes.isSuccess) {
                        val msg = intentRes.getOrDefault("Searched \"$query\"")
                        com.example.platform.overlay.AgentCursorOverlay.showStatus(context, msg)
                        return ActionResult(true, msg)
                    }
                    return axRes
                }

                // Even if Accessibility is off, Chrome/YouTube/Play Store/Maps search intents can still complete the task
                val fallbackPkg = lastLaunchedPackage ?: expectedApp.takeIf { it.isNotBlank() }?.let { appQ ->
                    val apps = runCatching { InstalledAppsHelper.listLaunchableApps(context) }.getOrDefault(emptyList())
                    InstalledAppsHelper.findBestMatchingApp(apps, appQ)?.packageName
                }
                if (fallbackPkg != null) {
                    val intentRes = InstalledAppsHelper.launchInAppSearchFallback(context, fallbackPkg, query)
                    if (intentRes.isSuccess) {
                        val msg = intentRes.getOrDefault("Searched \"$query\"")
                        com.example.platform.overlay.AgentCursorOverlay.showStatus(context, msg)
                        return ActionResult(true, msg)
                    }
                }
                ActionResult(
                    false,
                    "Accessibility Service is not enabled or disconnected. Enable 'TRB Flow Interaction Engine' in Android Settings > Accessibility.",
                    errorCode = ErrorCodes.ACCESSIBILITY_STOPPED,
                )
            }
            CommandType.SAY, CommandType.NOTE, CommandType.DONE -> {
                ActionResult(true, command.args["text"] ?: "Completed.")
            }
            CommandType.PAUSE -> {
                paused = true
                ActionResult(true, "Session paused.")
            }
            CommandType.RESUME -> {
                paused = false
                ActionResult(true, "Session resumed.")
            }
            CommandType.STOP -> {
                ActionResult(true, "Stop requested.")
            }
            else -> {
                val service = FreefallAccessibilityService.instance
                    ?: return ActionResult(
                        false,
                        "Accessibility Service is not enabled or disconnected. Enable 'TRB Flow Interaction Engine' in Android Settings > Accessibility.",
                        errorCode = ErrorCodes.ACCESSIBILITY_STOPPED,
                    )
                service.performCommand(command)
            }
        }
    }

    override suspend fun observeScreen(): ScreenObservation {
        val axObs = FreefallAccessibilityService.instance?.captureUiTree()
        val frame = ScreenCaptureService.latestFrame.value
        return when {
            axObs != null && frame != null -> axObs.copy(
                screenshotJpegBase64 = frame.jpegBase64,
                screenshotHash = frame.hash,
                summaryText = "${axObs.summaryText} Screenshot frame attached (${frame.widthPx}x${frame.heightPx}).",
            )
            axObs != null -> axObs
            frame != null -> ScreenObservation(
                source = ObservationSource.MEDIA_PROJECTION_SCREENSHOT,
                displayWidthPx = frame.widthPx,
                displayHeightPx = frame.heightPx,
                rotation = frame.rotation,
                screenshotJpegBase64 = frame.jpegBase64,
                screenshotHash = frame.hash,
                summaryText = "Screenshot frame captured (${frame.widthPx}x${frame.heightPx}). Accessibility tree unavailable.",
            )
            else -> ScreenObservation(
                source = ObservationSource.NONE,
                summaryText = "No screen observation active. Enable Accessibility or start Screen Capture for context.",
            )
        }
    }

    override suspend fun pause() {
        paused = true
    }

    override suspend fun resume() {
        paused = false
    }

    override suspend fun stop() {
        paused = false
        ScreenCaptureService.stop(context)
    }
}
