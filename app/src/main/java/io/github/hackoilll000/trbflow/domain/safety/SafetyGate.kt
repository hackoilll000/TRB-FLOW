package io.github.hackoilll000.trbflow.domain.safety

import io.github.hackoilll000.trbflow.core.model.AgentCommand
import io.github.hackoilll000.trbflow.core.model.CommandType
import io.github.hackoilll000.trbflow.core.model.ExecutionMode
import io.github.hackoilll000.trbflow.core.model.RiskLevel
import io.github.hackoilll000.trbflow.core.model.SafetyDecision
import io.github.hackoilll000.trbflow.core.model.ScreenObservation

object SafetyGate {

    private val destructiveShellRegex = Regex(
        """(\brm\s+-rf\b|\bmkfs\b|\bdd\s+if=|format\s+userdata|\breboot\s+recovery|\bsu\s+-c\b|pm\s+uninstall\s+--user)""",
        RegexOption.IGNORE_CASE,
    )

    private val sensitiveKeywords = listOf(
        "pay", "payment", "purchase", "checkout", "buy now", "transfer", "upi", "pin", "otp",
        "password", "delete", "remove account", "uninstall", "factory reset", "submit", "send",
        "confirm order", "bhugtan", "paise", "bhejo", "hatao", "mitao",
    )

    fun evaluate(
        command: AgentCommand,
        mode: ExecutionMode,
        observation: ScreenObservation,
        confirmBeforeSensitive: Boolean,
    ): SafetyDecision {
        if (command.type in setOf(CommandType.PAUSE, CommandType.RESUME, CommandType.STOP, CommandType.DONE)) {
            return SafetyDecision(true, false, RiskLevel.LOW, "Session control command")
        }

        val combinedText = buildString {
            append(command.rawLine).append(' ')
            append(command.args.values.joinToString(" "))
        }

        if (destructiveShellRegex.containsMatchIn(combinedText)) {
            return SafetyDecision(false, false, RiskLevel.BLOCKED, "Blocked potentially destructive shell pattern.")
        }

        if (command.type == CommandType.OPEN_URL) {
            val url = (command.args["url"] ?: command.args["text"]).orEmpty().trim().lowercase()
            if (url.startsWith("http://") && !url.startsWith("http://127.0.0.1") && !url.startsWith("http://localhost")) {
                return SafetyDecision(false, false, RiskLevel.BLOCKED, "Insecure cleartext HTTP external URL blocked; use HTTPS.")
            }
        }

        if (command.type == CommandType.TYPE_TEXT) {
            val targetNodeId = command.args["node_id"]?.toIntOrNull()
            val targetNode = targetNodeId?.let { id -> observation.nodes.firstOrNull { it.id == id } }
            if (targetNode?.isPassword == true) {
                return SafetyDecision(false, false, RiskLevel.BLOCKED, "Typing into password fields is disabled for safety.")
            }
        }

        val activeLabel = observation.nodes.firstOrNull { it.id == command.args["node_id"]?.toIntOrNull() }?.label.orEmpty()
        val isSensitive = sensitiveKeywords.any {
            combinedText.contains(it, ignoreCase = true) || activeLabel.contains(it, ignoreCase = true)
        }
        val risk = when {
            isSensitive -> RiskLevel.HIGH
            command.type in setOf(
                CommandType.TAP, CommandType.LONG_PRESS, CommandType.TYPE_TEXT,
                CommandType.OPEN_APPLICATION, CommandType.OPEN_URL, CommandType.CAPTURE_PHOTO,
                CommandType.RECORD_MEDIA, CommandType.CREATE_FILE, CommandType.WRITE_CODE,
            ) -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }

        if (mode == ExecutionMode.DRY_RUN) {
            return SafetyDecision(true, false, risk, "Dry-run preview only")
        }

        if (mode == ExecutionMode.GUIDE && risk != RiskLevel.LOW) {
            return SafetyDecision(true, true, risk, "Guide mode requires step confirmation")
        }

        if (confirmBeforeSensitive && risk == RiskLevel.HIGH) {
            return SafetyDecision(true, true, RiskLevel.HIGH, "Sensitive action paused for explicit confirmation")
        }

        return SafetyDecision(true, false, risk, "Authorized under ${mode.displayName} mode")
    }
}
