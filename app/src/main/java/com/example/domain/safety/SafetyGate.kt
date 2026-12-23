package com.example.domain.safety

import com.example.core.model.AgentCommand
import com.example.core.model.CommandType
import com.example.core.model.ExecutionMode
import com.example.core.model.RiskLevel
import com.example.core.model.ScreenObservation
import com.example.core.model.UiNodeInfo

sealed interface SafetyVerdict {
    data class Allow(val riskLevel: RiskLevel, val reason: String) : SafetyVerdict
    data class DryRunOnly(val riskLevel: RiskLevel, val reason: String) : SafetyVerdict
    data class RequireConfirmation(
        val riskLevel: RiskLevel,
        val reason: String,
        val consequence: String,
        val alwaysAsk: Boolean = false,
    ) : SafetyVerdict
    data class Block(val reason: String) : SafetyVerdict
}

/**
 * Centralized Safety Gate inspired by upstream Freefall `src/freefall/safety/gate.py`
 * and `clients/brain/gate/src/deny.rs` (MIT License).
 *
 * Every parsed command MUST pass through this gate before touching Android APIs.
 */
object SafetyGate {
    // Hard-blocked destructive patterns ported from Freefall DENY_TEXT rules
    private val denyPatterns: List<Pair<Regex, String>> = listOf(
        Regex("""rm\s+-[a-z]*(?:rf|fr)\b""", RegexOption.IGNORE_CASE) to "Destructive recursive delete command is blocked.",
        Regex("""\b(?:sudo|su\s+-|mkfs|dd\s+if=|format\s+[a-z]:)\b""", RegexOption.IGNORE_CASE) to "Privileged or disk-destructive command is blocked.",
        Regex("""\b(?:curl|wget)\b.*\|\s*(?:ba|z|da|k|a)?sh\b""", RegexOption.IGNORE_CASE) to "Remote script pipe execution is blocked.",
        Regex("""\b(?:adb\s+shell|pm\s+uninstall|pm\s+clear|am\s+force-stop)\b""", RegexOption.IGNORE_CASE) to "System-level Android shell command is blocked.",
        Regex(""":\(\)\s*\{""") to "Fork bomb pattern is blocked.",
    )

    // Always-ask credential / payment / legal / signature indicators (EN + HI + BN + Hinglish)
    private val alwaysAskTerms: List<String> = listOf(
        "password", "passcode", "pin", "otp", "one-time", "2fa", "mfa", "secret", "seed phrase",
        "private key", "credit card", "debit card", "cvv", "iban", "upi", "pay", "buy", "checkout",
        "purchase", "transfer", "wire", "sign in", "log in", "login", "signature", "authorize",
        "पासवर्ड", "ओटीपी", "भुगतान", "खरीद", "পাসওয়ার্ড", "ওটিপি", "পেমেন্ট", "bhej", "paisa",
    )

    // High-risk action keywords requiring explicit confirmation
    private val highRiskTerms: List<String> = listOf(
        "send", "publish", "post", "tweet", "reply", "delete", "remove", "erase", "trash", "wipe",
        "uninstall", "factory reset", "reset", "submit", "order", "confirm", "unsubscribe",
        "revoke", "disable", "security", "permission", "lock", "share", "call",
        "भेजें", "हटाएं", "मिटाएं", "প্রকাশ", "মুছে", "পাঠান", "bhejo", "hatao", "delete karo",
    )

    private val sensitiveAppPackages = setOf(
        "com.google.android.apps.walletnfcrel",
        "com.android.vending",
        "com.android.settings",
        "com.miui.securitycenter",
    )

    fun evaluate(
        command: AgentCommand,
        mode: ExecutionMode,
        observation: ScreenObservation?,
        requireConfirmations: Boolean = true,
        excludedPackages: Set<String> = emptySet(),
    ): SafetyVerdict {
        val combinedText = buildString {
            append(command.rawLine)
            append(' ')
            command.args.values.forEach { append(it).append(' ') }
            command.targetLabel?.let { append(it).append(' ') }
        }.lowercase()

        // 1. Hard deny rules — NEVER overridden
        for ((pattern, reason) in denyPatterns) {
            if (pattern.containsMatchIn(combinedText)) {
                return SafetyVerdict.Block(reason)
            }
        }

        // 2. Excluded sensitive app check
        val activePkg = observation?.packageName.orEmpty()
        if (activePkg.isNotBlank() && activePkg in excludedPackages && command.type.requiresAccessibility) {
            return SafetyVerdict.Block("Active app ($activePkg) is in your excluded sensitive-apps list.")
        }

        // 2b. SSRF / unsafe URL scheme guard on web & image download commands
        if (command.type == CommandType.OPEN_URL) {
            val urlArg = command.args["url"] ?: command.args["text"].orEmpty()
            val urlRes = com.example.platform.media.MobileMediaAndWebHelper.normalizeAndValidatePublicHttpUrl(urlArg)
            if (urlRes.isFailure) {
                return SafetyVerdict.Block(urlRes.exceptionOrNull()?.message ?: "Unsafe or invalid URL blocked.")
            }
        }
        if (command.type == CommandType.DOWNLOAD_IMAGE) {
            val queryOrUrl = command.args["target"] ?: command.args["text"].orEmpty()
            if (queryOrUrl.startsWith("http://", ignoreCase = true) ||
                queryOrUrl.startsWith("https://", ignoreCase = true) ||
                queryOrUrl.startsWith("file:", ignoreCase = true) ||
                queryOrUrl.startsWith("content:", ignoreCase = true)
            ) {
                val urlRes = com.example.platform.media.MobileMediaAndWebHelper.normalizeAndValidatePublicHttpUrl(queryOrUrl)
                if (urlRes.isFailure) {
                    return SafetyVerdict.Block(urlRes.exceptionOrNull()?.message ?: "Unsafe download URL blocked.")
                }
            }
        }

        // 3. Target UI node inspection for password / credential fields
        val targetNode = resolveTargetNode(command, observation)
        if (targetNode?.isPassword == true) {
            return SafetyVerdict.Block("Interaction with password fields is strictly blocked to protect credentials.")
        }

        // 4. Risk classification
        val riskLevel = classifyRisk(command, targetNode, observation, combinedText)
        val isAlwaysAsk = alwaysAskTerms.any { term ->
            combinedText.contains(term) || targetNode?.displayLabel()?.lowercase()?.contains(term) == true
        } || (activePkg in sensitiveAppPackages && command.type in setOf(CommandType.TYPE_TEXT, CommandType.TAP, CommandType.ELEMENT_PRESS))

        // 5. Non-acting modes NEVER execute screen interaction, file/media writes, camera/mic, or launch apps
        val blocksInPassiveMode = command.type.requiresAccessibility ||
            command.type in setOf(
                CommandType.OPEN_APPLICATION,
                CommandType.OPEN_URL,
                CommandType.CREATE_FILE,
                CommandType.RESEARCH,
                CommandType.DOWNLOAD_IMAGE,
                CommandType.CAPTURE_PHOTO,
                CommandType.RECORD_MEDIA,
                CommandType.DRAW_SKETCH,
                CommandType.VOICE_NOTE,
            )
        if (mode == ExecutionMode.DRY_RUN && blocksInPassiveMode) {
            return SafetyVerdict.DryRunOnly(
                riskLevel = riskLevel,
                reason = "Dry-run mode: proposed ${command.type.verb} will be logged, not executed.",
            )
        }
        if (mode == ExecutionMode.GUIDE && blocksInPassiveMode) {
            return SafetyVerdict.DryRunOnly(
                riskLevel = riskLevel,
                reason = "Guide mode: explaining action only — automated input is disabled.",
            )
        }

        // 6. Explicit confirmation gate
        if (command.type == CommandType.REQUEST_CONFIRMATION) {
            return SafetyVerdict.RequireConfirmation(
                riskLevel = RiskLevel.HIGH,
                reason = command.args["text"] ?: "The planner requested your approval before continuing.",
                consequence = "Continuing allows the agent to proceed with the next planned step.",
                alwaysAsk = true,
            )
        }

        if (isAlwaysAsk && command.type.requiresAccessibility) {
            return SafetyVerdict.RequireConfirmation(
                riskLevel = RiskLevel.HIGH,
                reason = "Sensitive credential, payment, or system action detected.",
                consequence = "Executing '${command.rawLine}' inside ${observation?.appLabel ?: "the current app"} may affect accounts, money, or security settings.",
                alwaysAsk = true,
            )
        }

        if (requireConfirmations && riskLevel == RiskLevel.HIGH && command.type.requiresAccessibility) {
            return SafetyVerdict.RequireConfirmation(
                riskLevel = RiskLevel.HIGH,
                reason = "High-risk action (${command.type.verb}) requires explicit approval.",
                consequence = "This action may send messages, publish content, delete data, or submit a form.",
                alwaysAsk = false,
            )
        }

        return SafetyVerdict.Allow(
            riskLevel = riskLevel,
            reason = when (riskLevel) {
                RiskLevel.LOW -> "Safe read/navigation/status action."
                RiskLevel.MEDIUM -> "Standard interaction with no destructive signals detected."
                RiskLevel.HIGH -> "Allowed because confirmations are relaxed by user preference."
                RiskLevel.BLOCKED -> "Blocked."
            },
        )
    }

    fun classifyRisk(
        command: AgentCommand,
        targetNode: UiNodeInfo? = null,
        observation: ScreenObservation? = null,
        combinedText: String = (command.rawLine + " " + command.args.values.joinToString(" ")).lowercase(),
    ): RiskLevel {
        for ((pattern, _) in denyPatterns) {
            if (pattern.containsMatchIn(combinedText)) return RiskLevel.BLOCKED
        }
        if (targetNode?.isPassword == true) return RiskLevel.BLOCKED

        if (command.type in setOf(
                CommandType.WAIT, CommandType.OBSERVE_SCREEN, CommandType.SAY, CommandType.NOTE,
                CommandType.POINT, CommandType.DONE, CommandType.SCROLL, CommandType.BACK,
                CommandType.HOME, CommandType.PAUSE, CommandType.RESUME, CommandType.STOP,
            )
        ) {
            return RiskLevel.LOW
        }

        if (command.type == CommandType.REQUEST_CONFIRMATION) return RiskLevel.HIGH

        val nodeLabel = targetNode?.displayLabel()?.lowercase().orEmpty()
        val hasAlwaysAsk = alwaysAskTerms.any { combinedText.contains(it) || nodeLabel.contains(it) }
        val hasHighRisk = highRiskTerms.any { combinedText.contains(it) || nodeLabel.contains(it) }

        if (hasAlwaysAsk || hasHighRisk) return RiskLevel.HIGH
        if (observation?.hasSensitiveContent == true && command.type.requiresAccessibility) return RiskLevel.HIGH

        return when (command.type) {
            CommandType.OPEN_APPLICATION,
            CommandType.OPEN_URL,
            CommandType.CREATE_FILE,
            CommandType.RESEARCH,
            CommandType.VOICE_NOTE,
            CommandType.ELEMENT_FOCUS -> RiskLevel.LOW
            CommandType.TAP, CommandType.LONG_PRESS, CommandType.SWIPE,
            CommandType.TYPE_TEXT, CommandType.PRESS_KEY,
            CommandType.ELEMENT_PRESS, CommandType.ELEMENT_TYPE,
            CommandType.FIND_IN_APP, CommandType.DOWNLOAD_IMAGE,
            CommandType.CAPTURE_PHOTO, CommandType.RECORD_MEDIA,
            CommandType.DRAW_SKETCH -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }
    }

    private fun resolveTargetNode(command: AgentCommand, observation: ScreenObservation?): UiNodeInfo? {
        if (observation == null) return null
        val elementId = command.args["element_id"]?.toIntOrNull()
        if (elementId != null) {
            return observation.nodes.firstOrNull { it.index == elementId }
        }
        val nx = command.args["x"]?.toIntOrNull()
        val ny = command.args["y"]?.toIntOrNull()
        if (nx != null && ny != null && observation.displayWidthPx > 0 && observation.displayHeightPx > 0) {
            val px = (nx * observation.displayWidthPx) / 1000
            val py = (ny * observation.displayHeightPx) / 1000
            return observation.nodes.lastOrNull { node ->
                px in node.boundsLeft..node.boundsRight && py in node.boundsTop..node.boundsBottom
            }
        }
        return null
    }
}
