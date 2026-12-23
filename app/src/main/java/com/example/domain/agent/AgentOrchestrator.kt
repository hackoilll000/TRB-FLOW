package com.example.domain.agent

import android.content.Context
import com.example.core.logging.SanitizedLogger
import com.example.core.model.ActionResult
import com.example.core.model.AgentCommand
import com.example.core.model.CommandType
import com.example.core.model.ConfirmationRequest
import com.example.core.model.ErrorCodes
import com.example.core.model.ExecutionMode
import com.example.core.model.FreefallError
import com.example.core.model.ParsedLine
import com.example.core.model.RiskLevel
import com.example.core.model.ScreenObservation
import com.example.core.model.SessionState
import com.example.core.model.TaskStatus
import com.example.core.model.TaskStepLog
import com.example.core.security.SecretRedactor
import com.example.data.history.TaskRepository
import com.example.data.preferences.AppSettings
import com.example.domain.commands.CommandParser
import com.example.domain.decision.DecisionKind
import com.example.domain.decision.DecisionRequest
import com.example.domain.decision.HeuristicDecisionEngine
import com.example.domain.providers.AgentRequest
import com.example.domain.providers.ProviderRegistry
import com.example.domain.safety.SafetyGate
import com.example.domain.safety.SafetyVerdict
import com.example.platform.audio.VoiceController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

data class LiveSessionSnapshot(
    val taskId: String? = null,
    val prompt: String = "",
    val state: SessionState = SessionState.IDLE,
    val executionMode: ExecutionMode = ExecutionMode.ASSISTED,
    val observation: ScreenObservation? = null,
    val reasoningSummary: String = "",
    val rawStreamPreview: String = "",
    val steps: List<TaskStepLog> = emptyList(),
    val pendingConfirmation: ConfirmationRequest? = null,
    val lastError: FreefallError? = null,
    val completionSummary: String? = null,
    val assistantReply: String = "",
    val activeProviderLabel: String = "",
    val isOfflineHeuristicNote: String? = null,
    val needsAccessibilityPrompt: Boolean = false,
)

/**
 * Core Freefall dual-speed agent orchestrator:
 * Request → Decision check → Screen observation → Chained direct router OR multi-step Observe→Think→Act loop
 * → LineParser → SafetyGate → Confirmation pause (when required) → InteractionEngine (with live cursor)
 * → Task history & Emergency Stop.
 */
class AgentOrchestrator(
    private val providerRegistry: ProviderRegistry,
    private val interactionEngine: AndroidInteractionEngine,
    private val taskRepository: TaskRepository,
    private val voiceController: VoiceController?,
    private val localGgufRuntime: com.example.domain.providers.LocalGgufRuntime? = null,
    private val decisionEngine: HeuristicDecisionEngine = HeuristicDecisionEngine(),
    private val appContext: Context? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var activeJob: Job? = null
    private var confirmationDeferred: CompletableDeferred<Boolean>? = null
    @Volatile
    private var isPaused = false

    private val _session = MutableStateFlow(LiveSessionSnapshot())
    val session: StateFlow<LiveSessionSnapshot> = _session.asStateFlow()

    fun startTask(prompt: String, settings: AppSettings) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty()) return

        activeJob?.cancel()
        isPaused = false
        val taskId = UUID.randomUUID().toString()
        val createdAt = System.currentTimeMillis()
        val steps = mutableListOf<TaskStepLog>()
        var confirmCount = 0

        _session.value = LiveSessionSnapshot(
            taskId = taskId,
            prompt = cleanPrompt,
            state = SessionState.THINKING,
            executionMode = settings.executionMode,
            reasoningSummary = "Checking request and preparing safe execution plan...",
        )

        activeJob = scope.launch {
            try {
                // 1. Bounded fast decision check (explicitly labeled heuristic)
                val forAssistant = decisionEngine.decide(
                    DecisionRequest(DecisionKind.IS_FOR_ASSISTANT, userPrompt = cleanPrompt)
                )
                if (!forAssistant.answer) {
                    finishTask(
                        taskId, cleanPrompt, createdAt, TaskStatus.CANCELLED, settings,
                        steps, confirmCount, null, forAssistant.reason,
                    )
                    return@launch
                }

                val provider = providerRegistry.providerFor(settings)
                val activeLabel = if (provider.descriptor.id == "local_offline") {
                    localGgufRuntime?.state?.value?.loadedModelName ?: "Offline AI"
                } else {
                    "${provider.descriptor.displayName} · ${settings.plannerModelId}"
                }

                // 2. Capture permitted screen observation
                var currentObservation = interactionEngine.observeScreen()
                val looksLikeAction = com.example.domain.providers.LocalOnDeviceProvider.isActionRequest(cleanPrompt)
                if (looksLikeAction && settings.executionMode == ExecutionMode.ASSISTED) {
                    appContext?.let { ctx ->
                        com.example.platform.overlay.AgentCursorOverlay.setSessionActive(ctx, true, "AI Control Active")
                    }
                }
                _session.value = _session.value.copy(
                    observation = currentObservation,
                    state = SessionState.PLANNING,
                    activeProviderLabel = activeLabel,
                    reasoningSummary = "Running via $activeLabel",
                    isOfflineHeuristicNote = if (provider.descriptor.id == "local_offline") {
                        "100% offline on-device AI"
                    } else null,
                )

                // 2b. Fast, deterministic multi-step router for unambiguous EN/HI/Hinglish screen actions.
                // If later clauses require deeper visual reasoning, hand off seamlessly to the multi-turn AI planner.
                val clauses = splitCommandClauses(cleanPrompt)
                val directReplies = mutableListOf<String>()
                var executedDirectAny = false
                var missingAccessibility = false
                var stopAfterDirect = false
                var remainingClausesText: String? = null
                var nextStepIndex = 0

                if (clauses.isNotEmpty() && parseDirectActions(clauses.first(), settings.executionMode, currentObservation).isNotEmpty()) {
                    for ((clauseIdx, clause) in clauses.withIndex()) {
                        while (isPaused) kotlinx.coroutines.delay(150L)
                        val cmds = parseDirectActions(clause, settings.executionMode, currentObservation)
                        if (cmds.isEmpty()) {
                            remainingClausesText = clauses.drop(clauseIdx).joinToString(" and ")
                            break
                        }
                        var stopChain = false
                        for (rawCmd in cmds) {
                            val cmd = rawCmd.copy(index = nextStepIndex++)
                            val verdict = SafetyGate.evaluate(
                                command = cmd,
                                mode = settings.executionMode,
                                observation = currentObservation,
                                requireConfirmations = settings.requireConfirmations,
                                excludedPackages = settings.excludedPackages,
                            )
                            when (verdict) {
                                is SafetyVerdict.Block -> {
                                    steps.add(TaskStepLog(cmd.index, cmd.rawLine, cmd.type.verb, RiskLevel.BLOCKED, "Blocked", verdict.reason))
                                    directReplies.add(verdict.reason)
                                    stopChain = true
                                    stopAfterDirect = true
                                }
                                is SafetyVerdict.DryRunOnly -> {
                                    steps.add(TaskStepLog(cmd.index, cmd.rawLine, cmd.type.verb, verdict.riskLevel, "Dry-run", verdict.reason))
                                    directReplies.add("Safe (dry-run) mode is on, so \"${cmd.rawLine}\" did not run. Tap \"Ask & Act\" to control your screen.")
                                    stopChain = true
                                    stopAfterDirect = true
                                }
                                is SafetyVerdict.RequireConfirmation -> {
                                    confirmCount++
                                    val approved = awaitUserConfirmation(cmd, currentObservation, verdict)
                                    if (approved) {
                                        val res = executeAndRecord(cmd, verdict.riskLevel, steps)
                                        if (res.errorCode == ErrorCodes.ACCESSIBILITY_STOPPED) missingAccessibility = true
                                        directReplies.add(res.message)
                                        executedDirectAny = true
                                        if (!res.success) {
                                            stopChain = true
                                            stopAfterDirect = true
                                        }
                                    } else {
                                        steps.add(TaskStepLog(cmd.index, cmd.rawLine, cmd.type.verb, verdict.riskLevel, "Cancelled", "User denied confirmation."))
                                        directReplies.add("Action cancelled.")
                                        stopChain = true
                                        stopAfterDirect = true
                                    }
                                }
                                is SafetyVerdict.Allow -> {
                                    val res = executeAndRecord(cmd, verdict.riskLevel, steps)
                                    if (res.errorCode == ErrorCodes.ACCESSIBILITY_STOPPED) missingAccessibility = true
                                    directReplies.add(res.message)
                                    executedDirectAny = true
                                    if (!res.success) {
                                        stopChain = true
                                        stopAfterDirect = true
                                    }
                                }
                            }
                            _session.value = _session.value.copy(
                                steps = steps.toList(),
                                needsAccessibilityPrompt = missingAccessibility,
                                assistantReply = directReplies.joinToString("\n"),
                            )
                            if (stopChain) break
                            // Allow newly launched apps adequate render time before next chained observation
                            val settleMs = if (cmd.type == CommandType.OPEN_APPLICATION) 1200L else 420L
                            val hasMoreAfterThis = (clauseIdx < clauses.lastIndex) || (rawCmd !== cmds.last())
                            if (hasMoreAfterThis) {
                                kotlinx.coroutines.delay(settleMs)
                                currentObservation = interactionEngine.observeScreen()
                                _session.value = _session.value.copy(observation = currentObservation)
                            }
                        }
                        if (stopChain) break
                    }

                    // Complete immediately ONLY if all clauses finished (or stopped by Safety/DryRun/Error)
                    if (remainingClausesText == null || stopAfterDirect || settings.executionMode != ExecutionMode.ASSISTED) {
                        if (executedDirectAny || directReplies.isNotEmpty()) {
                            val finalDirectReply = directReplies.joinToString("\n").ifBlank { "Done." }
                            if (settings.ttsEnabled && finalDirectReply.isNotBlank()) {
                                _session.value = _session.value.copy(state = SessionState.SPEAKING)
                                voiceController?.speak(finalDirectReply, settings.recognitionLanguageTag, settings.ttsSpeed, settings.ttsVolume)
                            }
                            _session.value = _session.value.copy(
                                steps = steps.toList(),
                                assistantReply = finalDirectReply,
                                activeProviderLabel = "Live Screen Control",
                                needsAccessibilityPrompt = missingAccessibility,
                            )
                            finishTask(taskId, cleanPrompt, createdAt, TaskStatus.COMPLETED, settings, steps, confirmCount, null, finalDirectReply)
                            return@launch
                        }
                    } else {
                        // Re-observe updated screen and let autonomous AI loop finish remaining complex steps
                        kotlinx.coroutines.delay(600L)
                        currentObservation = interactionEngine.observeScreen()
                        _session.value = _session.value.copy(
                            observation = currentObservation,
                            reasoningSummary = "Handing remaining goal to offline agent: $remainingClausesText",
                        )
                    }
                }

                if (settings.offlineOnlyMode && !provider.descriptor.capabilities.isLocalEndpoint) {
                    throw IllegalStateException(
                        "Offline-only mode is enabled. Select On-Device AI or a local LAN server."
                    )
                }

                // 3. Stream planner response through LineParser & SafetyGate (multi-step autonomous loop for device actions)
                val parser = CommandParser.LineParser(settings.executionMode)
                val rawBuffer = StringBuilder()
                val replyBuffer = StringBuilder()
                if (directReplies.isNotEmpty()) {
                    replyBuffer.append(directReplies.joinToString("\n"))
                }
                val maxAutonomousTurns = if ((looksLikeAction || remainingClausesText != null) && settings.executionMode == ExecutionMode.ASSISTED) 6 else 1
                val initialPlannerGoal = if (remainingClausesText != null) {
                    "Already completed: ${directReplies.joinToString("; ")}\nNow inspect the open screen and execute the remaining goal: $remainingClausesText"
                } else {
                    cleanPrompt
                }
                var turn = 0
                var sawDoneCommand = false
                var sawExecutableActionInTurn = false
                var lastLaunchedApp = false

                var finalSummary: String? = null
                var spokeViaSay = false

                fun appendReplyLine(text: String) {
                    val clean = text.trim()
                    if (clean.isEmpty()) return
                    if (replyBuffer.isNotEmpty()) replyBuffer.append('\n')
                    replyBuffer.append(clean)
                    _session.value = _session.value.copy(
                        assistantReply = SecretRedactor.redact(replyBuffer.toString()).trim(),
                    )
                }

                suspend fun handleParsed(parsed: ParsedLine) {
                    while (isPaused) {
                        kotlinx.coroutines.delay(150L)
                    }
                    when (parsed) {
                        is ParsedLine.Rejected -> {
                            val raw = parsed.rejected.rawLine.trim()
                            // For security-blocked verbs (e.g. shell/sudo/rm), always record as Blocked.
                            val looksDangerous = raw.startsWith("shell", ignoreCase = true) ||
                                raw.startsWith("bash", ignoreCase = true) ||
                                raw.startsWith("exec", ignoreCase = true) ||
                                raw.startsWith("sudo", ignoreCase = true) ||
                                raw.contains("rm -rf", ignoreCase = true) ||
                                raw.contains("curl ", ignoreCase = true) && raw.contains("| sh", ignoreCase = true)
                            if (looksDangerous) {
                                steps.add(
                                    TaskStepLog(
                                        index = parsed.rejected.index,
                                        rawCommand = raw,
                                        verb = "blocked",
                                        riskLevel = RiskLevel.BLOCKED,
                                        status = "Blocked",
                                        detail = parsed.rejected.reason,
                                    )
                                )
                                _session.value = _session.value.copy(steps = steps.toList())
                            } else if (raw.isNotBlank()) {
                                // Treat natural-language assistant answers cleanly instead of spamming Rejected steps.
                                appendReplyLine(raw)
                            }
                        }
                        is ParsedLine.Valid -> {
                            val cmd = parsed.command
                            if (cmd.type == CommandType.SAY) {
                                val text = cmd.args["text"].orEmpty()
                                appendReplyLine(text)
                                steps.add(
                                    TaskStepLog(
                                        cmd.index, cmd.rawLine, cmd.type.verb,
                                        RiskLevel.LOW, "Replied", text,
                                    )
                                )
                                if (settings.ttsEnabled && text.isNotBlank()) {
                                    spokeViaSay = true
                                    voiceController?.speak(text, settings.recognitionLanguageTag, settings.ttsSpeed, settings.ttsVolume)
                                }
                                _session.value = _session.value.copy(steps = steps.toList())
                                return
                            }
                            val verdict = SafetyGate.evaluate(
                                command = cmd,
                                mode = settings.executionMode,
                                observation = currentObservation,
                                requireConfirmations = settings.requireConfirmations,
                                excludedPackages = settings.excludedPackages,
                            )
                            when (verdict) {
                                is SafetyVerdict.Block -> {
                                    steps.add(
                                        TaskStepLog(
                                            cmd.index, cmd.rawLine, cmd.type.verb,
                                            RiskLevel.BLOCKED, "Blocked", verdict.reason,
                                        )
                                    )
                                }
                                is SafetyVerdict.DryRunOnly -> {
                                    steps.add(
                                        TaskStepLog(
                                            cmd.index, cmd.rawLine, cmd.type.verb,
                                            verdict.riskLevel, "Dry-run", verdict.reason,
                                        )
                                    )
                                }
                                is SafetyVerdict.RequireConfirmation -> {
                                    confirmCount++
                                    val approved = awaitUserConfirmation(cmd, currentObservation, verdict)
                                    if (!approved) {
                                        steps.add(
                                            TaskStepLog(
                                                cmd.index, cmd.rawLine, cmd.type.verb,
                                                verdict.riskLevel, "Cancelled", "User denied confirmation.",
                                            )
                                        )
                                        _session.value = _session.value.copy(steps = steps.toList(), state = SessionState.PLANNING)
                                        sawDoneCommand = true
                                        return
                                    }
                                    if (cmd.type == CommandType.REQUEST_CONFIRMATION) {
                                        steps.add(
                                            TaskStepLog(
                                                cmd.index, cmd.rawLine, cmd.type.verb,
                                                verdict.riskLevel, "Approved", "User confirmed checkpoint.",
                                            )
                                        )
                                    } else {
                                        val res = executeAndRecord(cmd, verdict.riskLevel, steps)
                                        if (res.errorCode == ErrorCodes.ACCESSIBILITY_STOPPED) missingAccessibility = true
                                        sawExecutableActionInTurn = true
                                        if (cmd.type == CommandType.OPEN_APPLICATION) lastLaunchedApp = true
                                    }
                                }
                                is SafetyVerdict.Allow -> {
                                    if (cmd.type == CommandType.DONE) {
                                        sawDoneCommand = true
                                        val doneText = cmd.args["text"].orEmpty().trim()
                                        if (doneText.isNotBlank()) {
                                            finalSummary = doneText
                                            if (replyBuffer.isEmpty()) {
                                                appendReplyLine(doneText)
                                            }
                                        }
                                        steps.add(
                                            TaskStepLog(
                                                cmd.index, cmd.rawLine, cmd.type.verb,
                                                RiskLevel.LOW, "Done", doneText.ifBlank { "Task completed." },
                                            )
                                        )
                                    } else {
                                        val res = executeAndRecord(cmd, verdict.riskLevel, steps)
                                        if (res.errorCode == ErrorCodes.ACCESSIBILITY_STOPPED) missingAccessibility = true
                                        if (cmd.type != CommandType.NOTE && cmd.type != CommandType.WAIT) {
                                            sawExecutableActionInTurn = true
                                        }
                                        if (cmd.type == CommandType.OPEN_APPLICATION) lastLaunchedApp = true
                                    }
                                }
                            }
                            _session.value = _session.value.copy(
                                steps = steps.toList(),
                                needsAccessibilityPrompt = missingAccessibility,
                            )
                        }
                    }
                }

                while (turn < maxAutonomousTurns && !sawDoneCommand && !missingAccessibility) {
                    sawExecutableActionInTurn = false
                    lastLaunchedApp = false
                    val turnPrompt = if (turn == 0) {
                        initialPlannerGoal
                    } else {
                        val history = steps.takeLast(3).joinToString("; ") { "${it.rawCommand} -> ${it.status}" }
                        "Goal: $cleanPrompt\nAlready done: $history\nInspect the updated screen and output ONLY the next command line, or done \"short summary\" if finished."
                    }
                    val request = AgentRequest(
                        prompt = turnPrompt,
                        modelId = settings.plannerModelId,
                        observation = currentObservation,
                        plannerLanguage = settings.plannerLanguage,
                        responseLanguage = settings.responseLanguage,
                        maxTokens = settings.maxTokens,
                        timeoutSec = settings.requestTimeoutSec,
                        streaming = settings.streamingEnabled,
                        includeScreenshot = settings.sendScreenshotsEnabled && !currentObservation.hasSensitiveContent,
                    )
                    provider.generatePlan(request).collect { chunk ->
                        if (chunk.textDelta.isNotEmpty()) {
                            rawBuffer.append(chunk.textDelta)
                            val preview = SecretRedactor.redact(rawBuffer.toString())
                            _session.value = _session.value.copy(
                                rawStreamPreview = preview.takeLast(1200),
                                assistantReply = if (replyBuffer.isBlank() && steps.isEmpty()) {
                                    preview.trim()
                                } else {
                                    _session.value.assistantReply
                                },
                            )
                            parser.feed(chunk.textDelta).forEach { handleParsed(it) }
                        }
                    }
                    parser.flush().forEach { handleParsed(it) }
                    turn++

                    if (sawExecutableActionInTurn && !sawDoneCommand && turn < maxAutonomousTurns) {
                        appContext?.let { ctx ->
                            com.example.platform.overlay.AgentCursorOverlay.showStatus(ctx, "Scanning screen…")
                        }
                        kotlinx.coroutines.delay(if (lastLaunchedApp) 750L else 380L)
                        currentObservation = interactionEngine.observeScreen()
                        _session.value = _session.value.copy(
                            observation = currentObservation,
                            state = SessionState.PLANNING,
                            reasoningSummary = "Step ${turn + 1}/$maxAutonomousTurns: checking updated screen...",
                        )
                    } else {
                        break
                    }
                }

                if (provider.descriptor.id == "local_offline" && rawBuffer.isBlank() && steps.isEmpty() && directReplies.isEmpty()) {
                    throw IllegalStateException(
                        "The offline model returned an empty reply. Tap Retry Load in Models or choose a smaller GGUF model."
                    )
                }

                val actionDetailFallback = steps.lastOrNull {
                    it.verb !in setOf("say", "done", "blocked")
                }?.let { step ->
                    when (step.status) {
                        "Dry-run" -> "Safe (dry-run) mode blocked \"${step.rawCommand}\". Tap \"Ask & Act\" to run it on screen."
                        "Blocked" -> step.detail
                        else -> step.detail.ifBlank { "${step.verb}: ${step.status}" }
                    }
                }

                val displayReply = when {
                    replyBuffer.isNotBlank() -> SecretRedactor.redact(replyBuffer.toString()).trim()
                    !finalSummary.isNullOrBlank() -> SecretRedactor.redact(finalSummary).trim()
                    rawBuffer.isNotBlank() && steps.isEmpty() -> SecretRedactor.redact(rawBuffer.toString()).trim()
                    !actionDetailFallback.isNullOrBlank() -> actionDetailFallback
                    steps.isEmpty() -> "No response generated."
                    settings.executionMode == ExecutionMode.DRY_RUN -> "Dry-run complete: ${steps.size} step(s) checked safely."
                    else -> "Done (${steps.size} step(s))."
                }

                if (settings.ttsEnabled && !spokeViaSay && displayReply.isNotBlank()) {
                    _session.value = _session.value.copy(state = SessionState.SPEAKING)
                    voiceController?.speak(displayReply, settings.recognitionLanguageTag, settings.ttsSpeed, settings.ttsVolume)
                }

                _session.value = _session.value.copy(assistantReply = displayReply)

                finishTask(taskId, cleanPrompt, createdAt, TaskStatus.COMPLETED, settings, steps, confirmCount, null, displayReply)
            } catch (_: CancellationException) {
                SanitizedLogger.i("Orchestrator", "Task $taskId cancelled.")
                finishTask(taskId, cleanPrompt, createdAt, TaskStatus.CANCELLED, settings, steps, confirmCount, "Stopped by user.", "Session stopped.")
            } catch (e: Exception) {
                val safeMsg = SecretRedactor.redact(e.message ?: "Unknown planner failure.")
                SanitizedLogger.e("Orchestrator", "Task $taskId failed", e)
                val err = FreefallError(
                    code = if (safeMsg.contains("key", true) || safeMsg.contains("401")) ErrorCodes.PROVIDER_AUTH_FAILED else ErrorCodes.PROVIDER_UNAVAILABLE,
                    title = "Planning Failed",
                    message = safeMsg,
                    recoverySuggestion = "Check your selected provider, API key, endpoint URL, or internet connection in Model Manager.",
                )
                _session.value = _session.value.copy(
                    state = SessionState.ERROR,
                    lastError = err,
                    reasoningSummary = safeMsg,
                    pendingConfirmation = null,
                )
                if (settings.saveTaskHistory) {
                    taskRepository.saveTask(
                        id = taskId,
                        prompt = cleanPrompt,
                        createdAtMs = createdAt,
                        status = TaskStatus.FAILED,
                        executionMode = settings.executionMode.wireName,
                        providerId = settings.selectedProviderId,
                        modelId = settings.plannerModelId,
                        currentStep = "Error",
                        steps = steps,
                        confirmationRequiredCount = confirmCount,
                        errorSummary = safeMsg,
                        completionSummary = null,
                    )
                }
            } finally {
                appContext?.let { ctx ->
                    com.example.platform.overlay.AgentCursorOverlay.setSessionActive(ctx, false)
                }
            }
        }
    }

    private suspend fun executeAndRecord(
        cmd: AgentCommand,
        risk: RiskLevel,
        steps: MutableList<TaskStepLog>,
    ): ActionResult {
        _session.value = _session.value.copy(
            state = SessionState.EXECUTING,
            reasoningSummary = "Executing ${cmd.type.verb}: ${cmd.rawLine}",
        )
        if (cmd.type == CommandType.VOICE_NOTE && cmd.args["text"].isNullOrBlank() && voiceController != null && appContext != null) {
            val captureReady = com.example.platform.audio.BackgroundVoiceControlService.hasMicPermission(appContext)
            if (captureReady) {
                var resolvedMsg: String? = null
                voiceController.startListening(
                    languageTag = "en-US",
                    onFinalResult = { spoken ->
                        val cleanSpoken = spoken.trim()
                        if (cleanSpoken.isNotEmpty()) {
                            scope.launch {
                                interactionEngine.execute(
                                    cmd.copy(args = mapOf("text" to cleanSpoken))
                                )
                            }
                        }
                    },
                    onError = { /* Reported by voiceController state */ },
                )
                resolvedMsg = "Microphone active for live voice note — speak now to write into Notes & Documents/TRB Flow."
                val res = ActionResult(true, resolvedMsg)
                steps.add(
                    TaskStepLog(
                        index = cmd.index,
                        rawCommand = cmd.rawLine,
                        verb = cmd.type.verb,
                        riskLevel = risk,
                        status = "Executed",
                        detail = res.message,
                    )
                )
                return res
            }
        }
        val res = interactionEngine.execute(cmd)
        steps.add(
            TaskStepLog(
                index = cmd.index,
                rawCommand = cmd.rawLine,
                verb = cmd.type.verb,
                riskLevel = risk,
                status = if (res.success) "Executed" else "Failed",
                detail = res.message,
            )
        )
        return res
    }

    private suspend fun awaitUserConfirmation(
        cmd: AgentCommand,
        observation: ScreenObservation,
        verdict: SafetyVerdict.RequireConfirmation,
    ): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        confirmationDeferred = deferred
        _session.value = _session.value.copy(
            state = SessionState.WAITING_FOR_APPROVAL,
            pendingConfirmation = ConfirmationRequest(
                command = cmd,
                appTarget = observation.appLabel ?: observation.packageName ?: "Current screen",
                explanation = verdict.reason,
                consequence = verdict.consequence,
                alwaysAsk = verdict.alwaysAsk,
            ),
            reasoningSummary = "Paused waiting for explicit approval.",
        )
        return try {
            deferred.await()
        } finally {
            confirmationDeferred = null
            _session.value = _session.value.copy(pendingConfirmation = null)
        }
    }

    fun respondToConfirmation(approved: Boolean) {
        confirmationDeferred?.complete(approved)
    }

    fun togglePauseResume() {
        val next = !isPaused
        isPaused = next
        scope.launch {
            if (next) interactionEngine.pause() else interactionEngine.resume()
        }
        _session.value = _session.value.copy(
            state = if (next) SessionState.PAUSED else SessionState.EXECUTING,
            reasoningSummary = if (next) "Paused by user." else "Resumed by user.",
        )
    }

    fun emergencyStop() {
        _session.value = _session.value.copy(
            state = SessionState.STOPPING,
            reasoningSummary = "Stopping all active operations...",
        )
        isPaused = false
        confirmationDeferred?.complete(false)
        confirmationDeferred = null
        activeJob?.cancel()
        activeJob = null
        localGgufRuntime?.stopActiveGeneration()
        com.example.platform.overlay.AgentCursorOverlay.hide()
        voiceController?.cancelListening()
        voiceController?.stopSpeaking()
        scope.launch {
            interactionEngine.stop()
        }
        _session.value = _session.value.copy(
            state = SessionState.STOPPED,
            pendingConfirmation = null,
            reasoningSummary = "Emergency stop completed. Capture, audio, and actions halted.",
        )
        SanitizedLogger.w("Orchestrator", "Emergency stop triggered.")
    }

    /** Utility to run an explicit local dry-run preview without needing network or permissions. */
    fun runOfflineSafetyDryRun(samplePrompt: String, settings: AppSettings) {
        val taskId = UUID.randomUUID().toString()
        val createdAt = System.currentTimeMillis()
        val simulatedLines = listOf(
            "inspect",
            "say \"Dry-run preview for: ${samplePrompt.take(60)}\"",
            "scroll down 1",
            "click 500 500",
            "done \"Dry-run preview complete. Zero actions executed.\"",
        )
        val parser = CommandParser.LineParser(ExecutionMode.DRY_RUN)
        val steps = mutableListOf<TaskStepLog>()
        simulatedLines.forEach { line ->
            parser.feed("$line\n").forEach { parsed ->
                if (parsed is ParsedLine.Valid) {
                    val v = SafetyGate.evaluate(parsed.command, ExecutionMode.DRY_RUN, null, settings.requireConfirmations)
                    val (status, risk, detail) = when (v) {
                        is SafetyVerdict.DryRunOnly -> Triple("Dry-run", v.riskLevel, v.reason)
                        is SafetyVerdict.Allow -> Triple("Dry-run", v.riskLevel, v.reason)
                        is SafetyVerdict.RequireConfirmation -> Triple("Would ask", v.riskLevel, v.reason)
                        is SafetyVerdict.Block -> Triple("Blocked", RiskLevel.BLOCKED, v.reason)
                    }
                    steps.add(TaskStepLog(parsed.command.index, parsed.command.rawLine, parsed.command.type.verb, risk, status, detail))
                }
            }
        }
        val summary = "Offline safety dry-run completed (${steps.size} steps checked, zero actions executed)."
        _session.value = LiveSessionSnapshot(
            taskId = taskId,
            prompt = samplePrompt,
            state = SessionState.READY,
            executionMode = ExecutionMode.DRY_RUN,
            reasoningSummary = "Simulated parser + safety gate check (no model call, no permissions needed).",
            rawStreamPreview = simulatedLines.joinToString("\n"),
            steps = steps,
            completionSummary = summary,
            isOfflineHeuristicNote = "Offline Safety Dry-Run: no network or AI model was called.",
        )
        scope.launch {
            if (settings.saveTaskHistory) {
                taskRepository.saveTask(
                    id = taskId,
                    prompt = "[Dry-Run Check] $samplePrompt",
                    createdAtMs = createdAt,
                    status = TaskStatus.COMPLETED,
                    executionMode = ExecutionMode.DRY_RUN.wireName,
                    providerId = "safety-dry-run",
                    modelId = "local-parser",
                    currentStep = "Completed",
                    steps = steps,
                    confirmationRequiredCount = 0,
                    errorSummary = null,
                    completionSummary = summary,
                )
            }
        }
    }

    private suspend fun finishTask(
        taskId: String,
        prompt: String,
        createdAt: Long,
        status: TaskStatus,
        settings: AppSettings,
        steps: List<TaskStepLog>,
        confirmCount: Int,
        errorSummary: String?,
        summary: String?,
    ) {
        _session.value = _session.value.copy(
            state = when (status) {
                TaskStatus.COMPLETED -> SessionState.READY
                TaskStatus.CANCELLED -> SessionState.STOPPED
                else -> SessionState.ERROR
            },
            completionSummary = summary,
            reasoningSummary = summary ?: _session.value.reasoningSummary,
            pendingConfirmation = null,
        )
        if (settings.saveTaskHistory) {
            taskRepository.saveTask(
                id = taskId,
                prompt = prompt,
                createdAtMs = createdAt,
                status = status,
                executionMode = settings.executionMode.wireName,
                providerId = settings.selectedProviderId,
                modelId = settings.plannerModelId,
                currentStep = status.label,
                steps = steps,
                confirmationRequiredCount = confirmCount,
                errorSummary = errorSummary,
                completionSummary = summary,
            )
        }
    }

    companion object {
        private val clauseSplitRegex = Regex("""\s+(?:and\s+then|then|and|aur|phir|karke|करके|और|फिर|उसके\s+बाद)\s+""", RegexOption.IGNORE_CASE)
        private val secondaryActionBoundaryRegex = Regex(
            """\s+(?=(?:search|find|scroll|tap|click|type|press|lookup|look\s+up)\s+)""",
            RegexOption.IGNORE_CASE,
        )
        private val enOpenRegex = Regex("""^(?:please\s+)?(?:open|launch|start|visit|browse|go\s+to)\s+(.+)$""", RegexOption.IGNORE_CASE)
        private val hiOpenSuffixRegex = Regex("""^(.+?)\s+(?:खोलो|खोल\s+दो|खोल\s+दें|ओपन\s+करो|चालू\s+करो|kholo|khol\s+do|open\s+karo|chalu\s+karo)$""", RegexOption.IGNORE_CASE)
        private val hiOpenPrefixRegex = Regex("""^(?:कृपया\s+)?(?:खोलो|ओपन\s+करो)\s+(.+)$""", RegexOption.IGNORE_CASE)
        private val enTapRegex = Regex("""^(?:please\s+)?(?:tap|click|press|select|hit)\s+(?:on\s+|the\s+)?(.+)$""", RegexOption.IGNORE_CASE)
        private val hiTapSuffixRegex = Regex("""^(.+?)\s+(?:पर\s+क्लिक\s+करो|दबाओ|टैप\s+करो|क्लिक\s+करो|par\s+click\s+karo|dabao|tap\s+karo|click\s+karo)$""", RegexOption.IGNORE_CASE)
        private val enTypeRegex = Regex("""^(?:please\s+)?(?:type|write|enter)\s+(.+)$""", RegexOption.IGNORE_CASE)
        private val findInAppRegex = Regex("""^(?:please\s+)?(?:search|find|lookup|look\s+up)\s+(?:for\s+)?(.+?)\s+(?:in|inside|on)\s+([a-zA-Z0-9.\s]+)$""", RegexOption.IGNORE_CASE)
        private val inAppFindRegex = Regex("""^(?:in|inside|on)\s+([a-zA-Z0-9.\s]+?)\s+(?:search|find|lookup|look\s+up)\s+(?:for\s+)?(.+)$""", RegexOption.IGNORE_CASE)
        private val hiAppFindRegex = Regex("""^([a-zA-Z0-9.\s]+?)\s+(?:me|mein|par|pe|में|पर|पे)\s+(.+?)\s+(?:search|find|dhundo|dikhao|chalao|खोजो|सर्च)(?:\s+karo|\s+करो)?$""", RegexOption.IGNORE_CASE)
        private val enSearchRegex = Regex("""^(?:please\s+)?(?:search|find|lookup|look\s+up|show\s+me)\s+(?:for\s+)?(.+)$""", RegexOption.IGNORE_CASE)
        private val hiSearchRegex = Regex("""^(?:सर्च\s+करो|खोजो|search\s+karo|dhundo)\s+(.+)$""", RegexOption.IGNORE_CASE)
        private val hiSearchSuffixRegex = Regex("""^(.+?)\s+(?:सर्च\s+करो|खोजो|search\s+karo|dhundo)$""", RegexOption.IGNORE_CASE)
        private val hiTypeRegex = Regex("""^(?:लिखो|टाइप\s+करो|likho|type\s+karo)\s+(.+)$""", RegexOption.IGNORE_CASE)
        private val enCreateFileRegex = Regex(
            """^(?:please\s+)?(?:create|make|new|write|save)\s+(?:a\s+|an\s+|new\s+)?(?:(?:note|text|doc|document|txt|markdown)\s+)?(?:file|document|doc|note)(?:\s+(?:in\s+(?:mobile|phone|device|storage)))?(?:\s+(?:named|called|titled|about|for|with|containing))?\s*(.*)$""",
            RegexOption.IGNORE_CASE,
        )
        private val hiCreateFilePrefixRegex = Regex(
            """^(?:फाइल\s+बनाओ|नोट\s+बनाओ|नोट\s+लिखो|file\s+banao|note\s+banao|note\s+likho)\s*(.*)$""",
            RegexOption.IGNORE_CASE,
        )
        private val enResearchRegex = Regex(
            """^(?:please\s+)?(?:do\s+(?:a\s+)?research|research|investigate|study)(?:\s+(?:on|about|for))?\s+(.+)$""",
            RegexOption.IGNORE_CASE,
        )
        private val hiResearchRegex = Regex(
            """^(?:रिसर्च\s+करो|research\s+karo)\s+(.+)$|^(.+?)\s+(?:पर|के\s+बारे\s+में)?\s*(?:रिसर्च\s+करो|research\s+karo)$""",
            RegexOption.IGNORE_CASE,
        )
        private val enDownloadImageRegex = Regex(
            """^(?:please\s+)?(?:download|save|fetch)\s+(?:an?\s+|the\s+)?(?:(?:image|photo|pic|picture|wallpaper)\s+(?:of|about|for)\s+)?(.+?)(?:\s+(?:image|photo|pic|picture|wallpaper))?$""",
            RegexOption.IGNORE_CASE,
        )
        private val capturePhotoRegex = Regex(
            """^(?:please\s+)?(?:(?:click|take|capture|snap|shoot)\s+(?:a\s+|an\s+|the\s+)?(?:photo|image|picture|pic|selfie)(?:\s+(?:using|with|from|via)\s+(?:the\s+)?camera)?|फोटो\s+खींचो|फोटो\s+क्लिक\s+करो|कैमरा\s+से\s+फोटो\s+खींचो|photo\s+(?:khicho|click\s+karo))$""",
            RegexOption.IGNORE_CASE,
        )
        private val recordMediaRegex = Regex(
            """^(?:please\s+)?(?:(?:start\s+)?record(?:ing)?(?:\s+(?:a\s+)?(video|audio|sound|voice))?|वीडियो\s+रिकॉर्ड\s+करो|ऑडियो\s+रिकॉर्ड\s+करो|record\s+(?:karo|video|audio))$""",
            RegexOption.IGNORE_CASE,
        )
        private val drawSketchRegex = Regex(
            """^(?:please\s+)?(?:draw|sketch|paint)\s+(?:a\s+|an\s+|the\s+)?(.+?)(?:\s+(?:on|in)\s+(?:the\s+)?(?:note|notes|canvas|screen|app|paper))?$""",
            RegexOption.IGNORE_CASE,
        )
        private val voiceNoteRegex = Regex(
            """^(?:please\s+)?(?:write\s+(?:my\s+|live\s+)?voice(?:\s+(?:in|into|to)\s+(?:a\s+|the\s+)?notes?)?|take\s+(?:a\s+)?voice\s+note|live\s+voice\s+note|dictate(?:\s+note)?|बोलकर\s+नोट\s+लिखो|वॉइस\s+नोट)(?:\s*[:\-]?\s*(.*))?$""",
            RegexOption.IGNORE_CASE,
        )
        private val questionWords = listOf("how ", "what ", "why ", "when ", "where ", "who ", "can you explain", "kaise", "kya ", "कैसे", "क्या")

        private val verbTypoMap: Map<String, String> = mapOf(
            "opn" to "open",
            "opne" to "open",
            "oprn" to "open",
            "oepn" to "open",
            "lauch" to "launch",
            "launc" to "launch",
            "lanch" to "launch",
            "serch" to "search",
            "seach" to "search",
            "srch" to "search",
            "saerch" to "search",
            "fnd" to "find",
            "fidn" to "find",
            "scrol" to "scroll",
            "sroll" to "scroll",
            "clik" to "click",
            "clck" to "click",
            "tpa" to "tap",
            "tyep" to "type",
            "wirte" to "write",
            "wrtie" to "write",
            "creat" to "create",
            "craete" to "create",
            "reserch" to "research",
            "resarch" to "research",
            "downlaod" to "download",
            "donwload" to "download",
            "recrod" to "record",
            "darw" to "draw",
            "bck" to "back",
            "hmoe" to "home",
            "kolo" to "kholo",
            "kholoo" to "kholo",
            "dhundho" to "dhundo",
        )
        private val canonicalLeadVerbs = listOf(
            "open", "launch", "start", "visit", "browse", "search", "find",
            "research", "download", "record", "draw", "sketch", "scroll",
            "swipe", "tap", "click", "press", "type", "write", "create", "make",
        )

        /**
         * Normalizes minor typos in command keywords while leaving app names / search queries untouched
         * (app name typos like "chorme" are resolved fuzzily against installed apps & aliases).
         */
        fun normalizeCommandKeywords(input: String): String {
            val tokens = input.trim().split(Regex("""\s+""")).toMutableList()
            if (tokens.isEmpty()) return input.trim()

            // Fix first token (or second token after "please")
            val leadIndices = buildList {
                add(0)
                if (tokens.size >= 2 && tokens[0].equals("please", ignoreCase = true)) add(1)
                if (tokens.size >= 2) add(tokens.lastIndex)
            }.distinct()

            for (idx in leadIndices) {
                val lower = tokens[idx].lowercase()
                verbTypoMap[lower]?.let {
                    tokens[idx] = it
                    continue
                }
                if (idx != tokens.lastIndex && lower.length >= 4 && lower !in canonicalLeadVerbs) {
                    com.example.core.text.FuzzyMatcher.bestFuzzyWordMatch(lower, canonicalLeadVerbs, minScore = 76)
                        ?.let { matchedVerb -> tokens[idx] = matchedVerb }
                }
            }
            return tokens.joinToString(" ")
        }

        fun splitCommandClauses(prompt: String): List<String> {
            val trimmed = prompt.trim().trimEnd('.', '!', '।')
            if (trimmed.isEmpty() || trimmed.contains('?')) return emptyList()
            val lower = trimmed.lowercase()
            if (questionWords.any { lower.startsWith(it) }) return emptyList()

            val primaryParts = clauseSplitRegex.split(trimmed).map { it.trim() }.filter { it.isNotEmpty() }
            val result = mutableListOf<String>()
            for (part in primaryParts) {
                val normalized = normalizeCommandKeywords(part)
                // Also split chained commands written without "and", e.g. "open chorme search virat kohli"
                val hasOpenLead = enOpenRegex.matches(normalized) || hiOpenSuffixRegex.matches(normalized) || hiOpenPrefixRegex.matches(normalized)
                if (hasOpenLead && secondaryActionBoundaryRegex.containsMatchIn(normalized)) {
                    val splitSub = secondaryActionBoundaryRegex.split(normalized)
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    result.addAll(splitSub)
                } else {
                    result.add(normalized)
                }
            }
            return result.take(4)
        }

        /**
         * Strips conversational wrappers from visual/media search requests so
         * "a image that is about a dog" becomes "dog" for Gallery/Photos/app search bars.
         */
        fun extractSearchSubject(rawQuery: String): String {
            var q = rawQuery.trim().trim('"', '\'', '“', '”')
            val mediaLeadRegex = Regex(
                """^(?:(?:an?|the|some|any)\s+)?(?:images?|photos?|pics?|pictures?|videos?|clips?|screenshots?|files?|songs?|tracks?)\s*(?:that\s+(?:is|are)\s+)?(?:about|of|for|showing|with|featuring|titled|named|called)?\s*""",
                RegexOption.IGNORE_CASE,
            )
            q = mediaLeadRegex.replaceFirst(q, "").trim()
            q = q.replace(Regex("""^(?:about|of|for|showing)\s+""", RegexOption.IGNORE_CASE), "").trim()
            q = q.replace(Regex("""\s+(?:के\s+बारे\s+में\s+(?:फोटो|तस्वीर)|की\s+तस्वीर|की\s+फोटो|फोटो|तस्वीर)$""", RegexOption.IGNORE_CASE), "").trim()
            q = q.replace(Regex("""\s+(?:image|photo|pic|picture|video|file)s?$""", RegexOption.IGNORE_CASE), "").trim()
            q = q.replace(Regex("""^(?:an?|the)\s+""", RegexOption.IGNORE_CASE), "").trim()
            return q.ifBlank { rawQuery.trim() }
        }

        private fun parseFileCreationRequest(trimmed: String, mode: ExecutionMode): AgentCommand? {
            val match = enCreateFileRegex.matchEntire(trimmed)
                ?: hiCreateFilePrefixRegex.matchEntire(trimmed)
                ?: return null
            var rest = match.groupValues.getOrNull(1).orEmpty().trim()
            rest = rest.replace(Regex("""^(?:in\s+(?:my\s+)?(?:mobile|phone|device|storage))\s*""", RegexOption.IGNORE_CASE), "").trim()

            var fileName = ""
            var content = ""
            val contentSplit = Regex("""\s+(?:with\s+content|with\s+text|containing|saying|content|text|with)\s+""", RegexOption.IGNORE_CASE)
                .split(rest, limit = 2)
            if (contentSplit.size == 2) {
                fileName = contentSplit[0].trim().trim('"', '\'')
                content = contentSplit[1].trim().trim('"', '\'')
            } else {
                val clean = rest.trim().trim('"', '\'')
                if (clean.contains('.')) {
                    fileName = clean
                } else if (clean.split(Regex("""\s+""")).size <= 4) {
                    fileName = clean
                    content = clean
                } else {
                    fileName = clean.split(Regex("""\s+""")).take(3).joinToString("_")
                    content = clean
                }
            }
            val safeRaw = "create_file \"${fileName.ifBlank { "note" }}\" \"$content\""
            return AgentCommand(
                type = CommandType.CREATE_FILE,
                rawLine = safeRaw,
                args = mapOf("name" to fileName, "content" to content),
                index = 0,
                executionMode = mode,
                targetLabel = fileName.ifBlank { "New file" },
            )
        }

        private fun buildOpenThenSearch(appRaw: String, targetRaw: String, mode: ExecutionMode): List<AgentCommand> {
            val appName = appRaw.trim().trim('"', '\'', '“', '”').removePrefix("the ").removeSuffix(" app").trim()
            val subject = extractSearchSubject(targetRaw)
            return listOf(
                AgentCommand(
                    type = CommandType.OPEN_APPLICATION,
                    rawLine = "open \"$appName\"",
                    args = mapOf("app" to appName),
                    index = 0,
                    executionMode = mode,
                    targetLabel = appName,
                ),
                AgentCommand(
                    type = CommandType.FIND_IN_APP,
                    rawLine = "find_in_app \"$subject\"",
                    args = mapOf("query" to subject, "app" to appName),
                    index = 1,
                    executionMode = mode,
                    targetLabel = subject,
                ),
            )
        }

        /**
         * Parses unambiguous, safe device-control requests (EN/HI/Hinglish + minor spelling typos)
         * into one or more structured AgentCommands. Every command STILL passes SafetyGate before execution.
         */
        fun parseDirectAction(
            prompt: String,
            mode: ExecutionMode,
            observation: ScreenObservation? = null,
        ): AgentCommand? = parseDirectActions(prompt, mode, observation).firstOrNull()

        fun parseDirectActions(
            prompt: String,
            mode: ExecutionMode,
            observation: ScreenObservation? = null,
        ): List<AgentCommand> {
            val rawTrimmed = prompt.trim().trimEnd('.', '!', '।')
            if (rawTrimmed.isEmpty() || rawTrimmed.contains('?')) return emptyList()
            val rawLower = rawTrimmed.lowercase()
            if (questionWords.any { rawLower.startsWith(it) }) return emptyList()

            val trimmed = normalizeCommandKeywords(rawTrimmed)
            val lower = trimmed.lowercase()

            // 1. Single-word / short navigation, system shade & scroll commands
            when (lower) {
                "back", "go back", "navigate back", "पीछे", "पीछे जाओ", "वापस", "वापस जाओ", "back jao", "piche jao" ->
                    return listOf(AgentCommand(type = CommandType.BACK, rawLine = "back", index = 0, executionMode = mode))
                "home", "go home", "होम", "होम जाओ", "होम स्क्रीन", "home jao" ->
                    return listOf(AgentCommand(type = CommandType.HOME, rawLine = "home", index = 0, executionMode = mode))
                "recents", "recent apps", "open recents", "रीसेंट", "रीसेंट ऐप्स", "recent kholo" ->
                    return listOf(AgentCommand(type = CommandType.PRESS_KEY, rawLine = "press recents", args = mapOf("key" to "recents"), index = 0, executionMode = mode))
                "notifications", "show notifications", "open notifications", "नोटिफिकेशन", "नोटिफिकेशन दिखाओ", "notifications dikhao", "notification kholo" ->
                    return listOf(AgentCommand(type = CommandType.PRESS_KEY, rawLine = "press notifications", args = mapOf("key" to "notifications"), index = 0, executionMode = mode))
                "quick settings", "control center", "open quick settings", "कंट्रोल सेंटर", "क्विक सेटिंग्स" ->
                    return listOf(AgentCommand(type = CommandType.PRESS_KEY, rawLine = "press quick_settings", args = mapOf("key" to "quick_settings"), index = 0, executionMode = mode))
                "scroll down", "swipe down", "नीचे स्क्रॉल", "नीचे स्क्रॉल करो", "neeche scroll", "niche scroll", "scroll down karo" ->
                    return listOf(AgentCommand(type = CommandType.SCROLL, rawLine = "scroll down 1", args = mapOf("direction" to "down", "amount" to "1"), index = 0, executionMode = mode))
                "scroll up", "swipe up", "ऊपर स्क्रॉल", "ऊपर स्क्रॉल करो", "upar scroll", "scroll up karo" ->
                    return listOf(AgentCommand(type = CommandType.SCROLL, rawLine = "scroll up 1", args = mapOf("direction" to "up", "amount" to "1"), index = 0, executionMode = mode))
                "scroll left", "swipe left", "बाएं स्क्रॉल" ->
                    return listOf(AgentCommand(type = CommandType.SCROLL, rawLine = "scroll left 1", args = mapOf("direction" to "left", "amount" to "1"), index = 0, executionMode = mode))
                "scroll right", "swipe right", "दाएं स्क्रॉल" ->
                    return listOf(AgentCommand(type = CommandType.SCROLL, rawLine = "scroll right 1", args = mapOf("direction" to "right", "amount" to "1"), index = 0, executionMode = mode))
                "inspect", "inspect screen", "check screen", "स्क्रीन देखो" ->
                    return listOf(AgentCommand(type = CommandType.OBSERVE_SCREEN, rawLine = "inspect", index = 0, executionMode = mode))
            }

            // 1b. Live voice note capture (EN + HI)
            voiceNoteRegex.matchEntire(trimmed)?.let { m ->
                val textArg = m.groupValues.getOrNull(1).orEmpty().trim().trim('"', '\'')
                return listOf(
                    AgentCommand(
                        type = CommandType.VOICE_NOTE,
                        rawLine = if (textArg.isNotEmpty()) "voice_note \"$textArg\"" else "voice_note",
                        args = if (textArg.isNotEmpty()) mapOf("text" to textArg) else emptyMap(),
                        index = 0,
                        executionMode = mode,
                        targetLabel = "Live Voice Note",
                    )
                )
            }

            // 1c. Camera photo click & video/audio recording
            if (capturePhotoRegex.matches(trimmed)) {
                return listOf(
                    AgentCommand(
                        type = CommandType.CAPTURE_PHOTO,
                        rawLine = "take_photo",
                        args = mapOf("mode" to "photo"),
                        index = 0,
                        executionMode = mode,
                        targetLabel = "Camera photo",
                    )
                )
            }
            recordMediaRegex.matchEntire(trimmed)?.let { m ->
                val explicitKind = m.groupValues.getOrNull(1).orEmpty().lowercase()
                val kind = when {
                    explicitKind in setOf("audio", "sound", "voice") ||
                        lower.contains("audio") || lower.contains("ऑडियो") || lower.contains("sound") || lower.contains("voice") -> "audio"
                    else -> "video"
                }
                return listOf(
                    AgentCommand(
                        type = CommandType.RECORD_MEDIA,
                        rawLine = "record $kind",
                        args = mapOf("kind" to kind),
                        index = 0,
                        executionMode = mode,
                        targetLabel = "Record $kind",
                    )
                )
            }

            // 1d. Draw / sketch artwork on open canvas app or rendered PNG
            drawSketchRegex.matchEntire(trimmed)?.let { m ->
                val subject = m.groupValues[1].trim().trim('"', '\'')
                if (subject.isNotEmpty()) {
                    return listOf(
                        AgentCommand(
                            type = CommandType.DRAW_SKETCH,
                            rawLine = "draw \"$subject\"",
                            args = mapOf("text" to subject),
                            index = 0,
                            executionMode = mode,
                            targetLabel = subject.take(30),
                        )
                    )
                }
            }

            // 1e. Research & image download commands
            (enResearchRegex.matchEntire(trimmed) ?: hiResearchRegex.matchEntire(trimmed))?.let { m ->
                val topic = (m.groupValues.getOrNull(1).orEmpty().ifBlank { m.groupValues.getOrNull(2).orEmpty() })
                    .trim().trim('"', '\'')
                if (topic.isNotEmpty()) {
                    return listOf(
                        AgentCommand(
                            type = CommandType.RESEARCH,
                            rawLine = "research \"$topic\"",
                            args = mapOf("text" to topic),
                            index = 0,
                            executionMode = mode,
                            targetLabel = topic.take(32),
                        )
                    )
                }
            }
            if (lower.startsWith("download ") || lower.startsWith("fetch image") || lower.contains("फोटो डाउनलोड") ||
                ((lower.startsWith("save ") && (lower.contains("image") || lower.contains("photo") || lower.contains("picture"))))
            ) {
                val target = enDownloadImageRegex.matchEntire(trimmed)?.groupValues?.getOrNull(1)
                    ?.trim()?.trim('"', '\'')
                    ?: trimmed.substringAfter(' ').trim()
                if (target.isNotEmpty()) {
                    return listOf(
                        AgentCommand(
                            type = CommandType.DOWNLOAD_IMAGE,
                            rawLine = "download_image \"$target\"",
                            args = mapOf("target" to target),
                            index = 0,
                            executionMode = mode,
                            targetLabel = target.take(32),
                        )
                    )
                }
            }

            // 1f. File / document / note creation on mobile storage (Scoped Storage compliant)
            parseFileCreationRequest(trimmed, mode)?.let { createCmd ->
                return listOf(createCmd)
            }

            // 2a. Combined app + search in English & Hinglish:
            // "search X in app", "in app search X", "app me X search karo"
            findInAppRegex.matchEntire(trimmed)?.let { m ->
                val rawTarget = m.groupValues[1].trim()
                val appName = m.groupValues[2].trim()
                if (rawTarget.isNotEmpty() && appName.isNotEmpty() && appName.split(Regex("""\s+""")).size <= 3) {
                    return buildOpenThenSearch(appName, rawTarget, mode)
                }
            }
            inAppFindRegex.matchEntire(trimmed)?.let { m ->
                val appName = m.groupValues[1].trim()
                val rawTarget = m.groupValues[2].trim()
                if (rawTarget.isNotEmpty() && appName.isNotEmpty() && appName.split(Regex("""\s+""")).size <= 3) {
                    return buildOpenThenSearch(appName, rawTarget, mode)
                }
            }
            hiAppFindRegex.matchEntire(trimmed)?.let { m ->
                val appName = m.groupValues[1].trim()
                val rawTarget = m.groupValues[2].trim()
                if (rawTarget.isNotEmpty() && appName.isNotEmpty() && appName.split(Regex("""\s+""")).size <= 3) {
                    return buildOpenThenSearch(appName, rawTarget, mode)
                }
            }

            // 2b. Search / Find commands -> fill active search bar OR visually tap Search icon then search
            val rawSearchQuery = (enSearchRegex.matchEntire(trimmed)
                ?: hiSearchRegex.matchEntire(trimmed)
                ?: hiSearchSuffixRegex.matchEntire(trimmed))
                ?.groupValues?.getOrNull(1)?.trim()?.trim('"', '\'')
            if (!rawSearchQuery.isNullOrBlank()) {
                val searchQuery = extractSearchSubject(rawSearchQuery)
                val editNode = observation?.nodes?.firstOrNull { !it.isPassword && it.isEditable }
                if (editNode != null) {
                    val typeCmd = AgentCommand(
                        type = CommandType.ELEMENT_TYPE,
                        rawLine = "el_type ${editNode.index} \"$searchQuery\"",
                        args = mapOf("element_id" to editNode.index.toString(), "text" to searchQuery),
                        index = 0,
                        executionMode = mode,
                    )
                    val enterCmd = AgentCommand(
                        type = CommandType.PRESS_KEY,
                        rawLine = "press search",
                        args = mapOf("key" to "search"),
                        index = 1,
                        executionMode = mode,
                    )
                    return listOf(typeCmd, enterCmd)
                }
                return listOf(
                    AgentCommand(
                        type = CommandType.FIND_IN_APP,
                        rawLine = "find_in_app \"$searchQuery\"",
                        args = mapOf("query" to searchQuery),
                        index = 0,
                        executionMode = mode,
                        targetLabel = searchQuery,
                    )
                )
            }

            // 3. Direct type commands (including "type hello on website" / "type X in browser")
            val rawTypeText = (enTypeRegex.matchEntire(trimmed) ?: hiTypeRegex.matchEntire(trimmed))
                ?.groupValues?.getOrNull(1)?.trim()?.trim('"', '\'')
            val typeText = rawTypeText
                ?.replace(Regex("""\s+(?:on|in)\s+(?:the\s+)?(?:website|webpage|page|site|browser|form|box|field)$""", RegexOption.IGNORE_CASE), "")
                ?.replace(Regex("""^(?:on|in)\s+(?:the\s+)?(?:website|webpage|page|site|browser)\s+""", RegexOption.IGNORE_CASE), "")
                ?.trim()
            if (!typeText.isNullOrBlank()) {
                val editNode = observation?.nodes?.firstOrNull { !it.isPassword && it.isEditable }
                return if (editNode != null) {
                    listOf(
                        AgentCommand(
                            type = CommandType.ELEMENT_TYPE,
                            rawLine = "el_type ${editNode.index} \"$typeText\"",
                            args = mapOf("element_id" to editNode.index.toString(), "text" to typeText),
                            index = 0,
                            executionMode = mode,
                        )
                    )
                } else {
                    listOf(
                        AgentCommand(
                            type = CommandType.TYPE_TEXT,
                            rawLine = "type \"$typeText\"",
                            args = mapOf("text" to typeText),
                            index = 0,
                            executionMode = mode,
                        )
                    )
                }
            }

            // 4. Tap / click visible UI element by label with fuzzy typo matching (always skipping password nodes!)
            val tapLabel = (enTapRegex.matchEntire(trimmed) ?: hiTapSuffixRegex.matchEntire(trimmed))
                ?.groupValues?.getOrNull(1)?.trim()?.trim('"', '\'')
            if (!tapLabel.isNullOrBlank() && observation != null && observation.nodes.isNotEmpty()) {
                val nonPasswordNodes = observation.nodes.filter { !it.isPassword }
                val matchNode = nonPasswordNodes.maxByOrNull { node ->
                    val label = node.displayLabel()
                    val textScore = if (node.text.isNotBlank()) com.example.core.text.FuzzyMatcher.similarityScore(tapLabel, node.text) else 0
                    val descScore = if (node.contentDescription.isNotBlank()) com.example.core.text.FuzzyMatcher.similarityScore(tapLabel, node.contentDescription) else 0
                    val overall = com.example.core.text.FuzzyMatcher.similarityScore(tapLabel, label)
                    maxOf(overall, textScore, descScore)
                }?.takeIf { node ->
                    val best = maxOf(
                        com.example.core.text.FuzzyMatcher.similarityScore(tapLabel, node.displayLabel()),
                        if (node.text.isNotBlank()) com.example.core.text.FuzzyMatcher.similarityScore(tapLabel, node.text) else 0,
                        if (node.contentDescription.isNotBlank()) com.example.core.text.FuzzyMatcher.similarityScore(tapLabel, node.contentDescription) else 0,
                    )
                    best >= 64
                }
                if (matchNode != null) {
                    return listOf(
                        AgentCommand(
                            type = CommandType.ELEMENT_PRESS,
                            rawLine = "el_press ${matchNode.index}",
                            args = mapOf("element_id" to matchNode.index.toString()),
                            index = 0,
                            executionMode = mode,
                            targetLabel = matchNode.displayLabel(),
                        )
                    )
                }
            }

            // 5. Website URL OR App & Settings panel launch commands
            val candidateRaw = (enOpenRegex.matchEntire(trimmed)
                ?: hiOpenSuffixRegex.matchEntire(trimmed)
                ?: hiOpenPrefixRegex.matchEntire(trimmed))
                ?.groupValues?.getOrNull(1)
                ?.trim()
                ?.trim('"', '\'', '“', '”')
                ?.removePrefix("the ")
                ?.removePrefix("website ")
                ?.removeSuffix(" app")
                ?.removeSuffix(" ऐप")
                ?.trim()
                ?: return emptyList()

            if (com.example.platform.media.MobileMediaAndWebHelper.looksLikeUrl(candidateRaw)) {
                return listOf(
                    AgentCommand(
                        type = CommandType.OPEN_URL,
                        rawLine = "open_url \"$candidateRaw\"",
                        args = mapOf("url" to candidateRaw),
                        index = 0,
                        executionMode = mode,
                        targetLabel = candidateRaw,
                    )
                )
            }

            val candidateApp = candidateRaw
            if (candidateApp.isEmpty() || candidateApp.length > 40) return emptyList()
            val words = candidateApp.split(Regex("""\s+"""))
            if (words.size > 3) return emptyList()
            val firstWord = words.first().lowercase()
            if (firstWord in setOf("source", "mind", "door", "question", "file", "link", "up", "a", "an", "my", "your", "our", "this", "that", "it")) return emptyList()

            return listOf(
                AgentCommand(
                    type = CommandType.OPEN_APPLICATION,
                    rawLine = "open \"$candidateApp\"",
                    args = mapOf("app" to candidateApp),
                    index = 0,
                    executionMode = mode,
                    targetLabel = candidateApp,
                )
            )
        }
    }
}
