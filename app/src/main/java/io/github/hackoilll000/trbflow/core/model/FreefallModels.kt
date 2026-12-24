package io.github.hackoilll000.trbflow.core.model

import androidx.compose.runtime.Immutable

enum class ExecutionMode(val wireName: String, val displayName: String, val description: String) {
    DRY_RUN("dry-run", "Dry-Run", "Previews every AI action without touching the screen"),
    GUIDE("guide", "Guide", "Highlights targets and waits for step confirmation"),
    ASSISTED("background", "Assisted", "Executes low-risk actions; pauses for risky ones"),
    TAKEOVER("drive", "Takeover", "Continuous control while visible Stop overlay is active");

    companion object {
        fun fromWire(value: String): ExecutionMode =
            entries.firstOrNull { it.wireName == value } ?: DRY_RUN
    }
}

enum class ObservationSource {
    NONE,
    ACCESSIBILITY_TREE,
    MEDIA_PROJECTION_SCREENSHOT,
    HYBRID,
}

enum class CommandType(val wireVerb: String) {
    OBSERVE_SCREEN("observe_screen"),
    TAP("tap"),
    LONG_PRESS("long_press"),
    SWIPE("swipe"),
    SCROLL("scroll"),
    TYPE_TEXT("type_text"),
    OPEN_APPLICATION("open_app"),
    OPEN_URL("open_url"),
    RESEARCH("research"),
    DOWNLOAD_IMAGE("download_image"),
    CAPTURE_PHOTO("capture_photo"),
    RECORD_MEDIA("record_media"),
    DRAW_SKETCH("draw_sketch"),
    VOICE_NOTE("voice_note"),
    WRITE_CODE("write_code"),
    BACK("back"),
    HOME("home"),
    RECENTS("recents"),
    NOTIFICATIONS("notifications"),
    QUICK_SETTINGS("quick_settings"),
    WAIT("wait"),
    SAY("say"),
    NOTE("note"),
    POINT("point"),
    CREATE_FILE("create_file"),
    FIND_IN_APP("find_in_app"),
    DONE("done"),
    PAUSE("pause"),
    RESUME("resume"),
    STOP("stop"),
}

@Immutable
data class AgentCommand(
    val index: Int,
    val type: CommandType,
    val rawLine: String,
    val args: Map<String, String> = emptyMap(),
)

enum class RiskLevel { LOW, MEDIUM, HIGH, BLOCKED }

@Immutable
data class SafetyDecision(
    val allowed: Boolean,
    val requiresConfirmation: Boolean,
    val riskLevel: RiskLevel,
    val reason: String,
)

@Immutable
data class ActionResult(
    val success: Boolean,
    val message: String,
    val errorCode: String? = null,
)

@Immutable
data class UiNodeInfo(
    val id: Int,
    val label: String,
    val className: String,
    val isClickable: Boolean,
    val isEditable: Boolean,
    val isPassword: Boolean,
    val packageName: String,
    val normCenterX: Int,
    val normCenterY: Int,
    val boundsLeft: Int = 0,
    val boundsTop: Int = 0,
    val boundsRight: Int = 0,
    val boundsBottom: Int = 0,
    val viewIdName: String = "",
    val contentDesc: String = "",
)

@Immutable
data class ScreenObservation(
    val source: ObservationSource,
    val activePackage: String = "",
    val displayWidthPx: Int = 1080,
    val displayHeightPx: Int = 2400,
    val rotation: Int = 0,
    val nodes: List<UiNodeInfo> = emptyList(),
    val screenshotJpegBase64: String? = null,
    val screenshotHash: String? = null,
    val summaryText: String = "",
)

enum class SessionState {
    IDLE,
    OBSERVING,
    THINKING,
    AWAITING_CONFIRMATION,
    EXECUTING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED,
}

enum class VerificationStatus {
    VERIFIED,
    UNVERIFIED_OFFLINE,
    VERIFIED_WITH_NOTE,
    FAILED,
}

@Immutable
data class TaskEvent(
    val id: Long = nextEventId(),
    val timestampMs: Long = System.currentTimeMillis(),
    val actor: String,
    val summary: String,
    val riskLevel: RiskLevel = RiskLevel.LOW,
    val rawCommand: String = "",
) {
    companion object {
        private val seq = java.util.concurrent.atomic.AtomicLong(1L)
        fun nextEventId(): Long = seq.getAndIncrement()
    }
}

@Immutable
data class ExecutionConfirmationRequest(
    val command: AgentCommand,
    val decision: SafetyDecision,
)

object ErrorCodes {
    const val PERMISSION_MISSING = "PERMISSION_MISSING"
    const val ACCESSIBILITY_STOPPED = "ACCESSIBILITY_STOPPED"
    const val SCREEN_CAPTURE_REVOKED = "SCREEN_CAPTURE_REVOKED"
    const val PROVIDER_UNCONFIGURED = "PROVIDER_UNCONFIGURED"
    const val NETWORK_DISCONNECTED = "NETWORK_DISCONNECTED"
    const val RATE_LIMITED = "RATE_LIMITED"
    const val SAFETY_BLOCKED = "SAFETY_BLOCKED"
    const val COMMAND_INVALID = "COMMAND_INVALID"
    const val AUDIO_FAILED = "AUDIO_FAILED"
    const val STORAGE_INSUFFICIENT = "STORAGE_INSUFFICIENT"
}
