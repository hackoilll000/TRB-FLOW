package com.example.core.model

import java.util.UUID

/** Execution modes adapted from upstream Freefall protocol v1 (`x-modes`). */
enum class ExecutionMode(val wireName: String, val label: String, val summary: String) {
    DRY_RUN("dry-run", "Dry-Run", "Plans and logs commands without interacting with your screen. Default safe mode."),
    GUIDE("guide", "Guide", "Explains and describes next steps on screen. Never executes actions automatically."),
    ASSISTED("background", "Assisted", "Executes approved low/medium actions via Accessibility with confirmation gates."),
    TAKEOVER("drive", "Takeover", "Pauses automatically when you touch the screen; resumes only when you ask."),
}

/** Explicit voice & session state machine. */
enum class SessionState(val label: String) {
    IDLE("Idle"),
    REQUESTING_PERMISSION("Requesting permission"),
    READY("Ready"),
    LISTENING("Listening"),
    TRANSCRIBING("Transcribing"),
    THINKING("Thinking"),
    PLANNING("Planning"),
    WAITING_FOR_APPROVAL("Waiting for approval"),
    EXECUTING("Executing"),
    SPEAKING("Speaking"),
    PAUSED("Paused"),
    STOPPING("Stopping"),
    STOPPED("Stopped"),
    ERROR("Error"),
}

enum class RiskLevel(val label: String) {
    LOW("Low Risk"),
    MEDIUM("Medium Risk"),
    HIGH("High Risk"),
    BLOCKED("Blocked"),
}

/** Typed Android-compatible command categories derived from Freefall v1 line grammar. */
enum class CommandType(val verb: String, val requiresAccessibility: Boolean) {
    TAP("click", true),
    LONG_PRESS("long_press", true),
    SWIPE("swipe", true),
    SCROLL("scroll", true),
    TYPE_TEXT("type", true),
    PRESS_KEY("press", true),
    BACK("back", true),
    HOME("home", true),
    OPEN_APPLICATION("open", false),
    OPEN_URL("open_url", false),
    CREATE_FILE("create_file", false),
    RESEARCH("research", false),
    DOWNLOAD_IMAGE("download_image", false),
    CAPTURE_PHOTO("take_photo", false),
    RECORD_MEDIA("record", false),
    DRAW_SKETCH("draw", false),
    VOICE_NOTE("voice_note", false),
    FIND_IN_APP("find_in_app", true),
    ELEMENT_PRESS("el_press", true),
    ELEMENT_TYPE("el_type", true),
    ELEMENT_FOCUS("el_focus", true),
    WAIT("wait", false),
    OBSERVE_SCREEN("inspect", false),
    SAY("say", false),
    NOTE("note", false),
    POINT("point", false),
    DONE("done", false),
    REQUEST_CONFIRMATION("confirm", false),
    PAUSE("pause", false),
    RESUME("resume", false),
    STOP("stop", false),
}

data class AgentCommand(
    val id: String = UUID.randomUUID().toString(),
    val type: CommandType,
    val rawLine: String,
    val args: Map<String, String> = emptyMap(),
    val index: Int = 0,
    val executionMode: ExecutionMode = ExecutionMode.DRY_RUN,
    val riskLevel: RiskLevel = RiskLevel.LOW,
    val timestampMs: Long = System.currentTimeMillis(),
    val timeoutMs: Long = 10_000L,
    val targetLabel: String? = null,
    val targetPackage: String? = null,
    val result: ActionResult? = null,
)

data class RejectedCommand(
    val rawLine: String,
    val reason: String,
    val index: Int,
)

sealed interface ParsedLine {
    data class Valid(val command: AgentCommand) : ParsedLine
    data class Rejected(val rejected: RejectedCommand) : ParsedLine
}

data class ActionResult(
    val success: Boolean,
    val message: String,
    val simulated: Boolean = false,
    val errorCode: String? = null,
    val durationMs: Long = 0L,
)

enum class ObservationSource {
    ACCESSIBILITY_TREE,
    MEDIA_PROJECTION_SCREENSHOT,
    MODEL_INFERRED,
    NONE,
}

data class UiNodeInfo(
    val index: Int,
    val role: String,
    val text: String,
    val contentDescription: String,
    val viewId: String,
    val boundsLeft: Int,
    val boundsTop: Int,
    val boundsRight: Int,
    val boundsBottom: Int,
    val isClickable: Boolean,
    val isEditable: Boolean,
    val isPassword: Boolean,
    val packageName: String,
) {
    fun displayLabel(): String = when {
        isPassword -> "[Hidden password field]"
        text.isNotBlank() -> text
        contentDescription.isNotBlank() -> contentDescription
        viewId.isNotBlank() -> viewId.substringAfterLast("/")
        else -> role
    }
}

data class ScreenObservation(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val source: ObservationSource = ObservationSource.NONE,
    val packageName: String? = null,
    val appLabel: String? = null,
    val displayWidthPx: Int = 0,
    val displayHeightPx: Int = 0,
    val rotation: Int = 0,
    val nodes: List<UiNodeInfo> = emptyList(),
    val screenshotJpegBase64: String? = null,
    val screenshotHash: String? = null,
    val hasSensitiveContent: Boolean = false,
    val summaryText: String = "",
)

data class ConfirmationRequest(
    val id: String = UUID.randomUUID().toString(),
    val command: AgentCommand,
    val appTarget: String,
    val explanation: String,
    val consequence: String,
    val alwaysAsk: Boolean = false,
)

enum class TaskStatus(val label: String) {
    QUEUED("Queued"),
    PLANNING("Planning"),
    RUNNING("Running"),
    WAITING_APPROVAL("Waiting Approval"),
    PAUSED("Paused"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled"),
    FAILED("Failed"),
}

data class TaskStepLog(
    val index: Int,
    val rawCommand: String,
    val verb: String,
    val riskLevel: RiskLevel,
    val status: String,
    val detail: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

/** Centralized typed error model with stable code & recovery hint. */
data class FreefallError(
    val code: String,
    val title: String,
    val message: String,
    val technicalDetail: String? = null,
    val recoverySuggestion: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

object ErrorCodes {
    const val PERMISSION_MISSING = "FF_PERM_001"
    const val PERMISSION_REVOKED = "FF_PERM_002"
    const val PROVIDER_UNAVAILABLE = "FF_PROV_001"
    const val PROVIDER_AUTH_FAILED = "FF_PROV_002"
    const val PROVIDER_RATE_LIMITED = "FF_PROV_003"
    const val PROVIDER_NOT_CONFIGURED = "FF_PROV_004"
    const val NETWORK_DISCONNECTED = "FF_NET_001"
    const val MODEL_UNAVAILABLE = "FF_MOD_001"
    const val MODEL_INCOMPATIBLE = "FF_MOD_002"
    const val MODEL_DOWNLOAD_FAILED = "FF_MOD_003"
    const val MODEL_INTEGRITY_FAILED = "FF_MOD_004"
    const val STORAGE_INSUFFICIENT = "FF_STOR_001"
    const val ACCESSIBILITY_STOPPED = "FF_AX_001"
    const val CAPTURE_FAILED = "FF_CAP_001"
    const val AUDIO_FAILED = "FF_AUD_001"
    const val COMMAND_INVALID = "FF_CMD_001"
    const val OBSERVATION_STALE = "FF_OBS_001"
    const val SAFETY_BLOCKED = "FF_SAFE_001"
    const val LOW_MEMORY = "FF_MEM_001"
    const val RUNTIME_UNBUNDLED = "FF_RT_001"
}
