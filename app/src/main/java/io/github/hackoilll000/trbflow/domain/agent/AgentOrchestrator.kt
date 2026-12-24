package io.github.hackoilll000.trbflow.domain.agent

import io.github.hackoilll000.trbflow.core.logging.SanitizedLogger
import io.github.hackoilll000.trbflow.core.model.AgentCommand
import io.github.hackoilll000.trbflow.core.model.CommandType
import io.github.hackoilll000.trbflow.core.model.ExecutionConfirmationRequest
import io.github.hackoilll000.trbflow.core.model.ExecutionMode
import io.github.hackoilll000.trbflow.core.model.RiskLevel
import io.github.hackoilll000.trbflow.core.model.ScreenObservation
import io.github.hackoilll000.trbflow.core.model.SessionState
import io.github.hackoilll000.trbflow.core.model.TaskEvent
import io.github.hackoilll000.trbflow.data.history.TaskRepository
import io.github.hackoilll000.trbflow.data.preferences.AppSettings
import io.github.hackoilll000.trbflow.domain.decision.DecisionEngine
import io.github.hackoilll000.trbflow.domain.providers.AgentRequest
import io.github.hackoilll000.trbflow.domain.providers.ProviderRegistry
import io.github.hackoilll000.trbflow.domain.providers.ProviderStatus
import io.github.hackoilll000.trbflow.domain.safety.SafetyGate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AgentSessionUiState(
    val sessionState: SessionState = SessionState.IDLE,
    val activeGoal: String = "",
    val activeProviderName: String = "Local On-Device AI",
    val currentObservation: ScreenObservation? = null,
    val streamingModelText: String = "",
    val plannedCommands: List<AgentCommand> = emptyList(),
    val currentStepIndex: Int = 0,
    val pendingConfirmation: ExecutionConfirmationRequest? = null,
    val events: List<TaskEvent> = emptyList(),
    val statusBanner: String = "Ready for voice or text commands.",
    val isEmergencyStopped: Boolean = false,
)

class AgentOrchestrator(
    private val interactionEngine: AndroidInteractionEngine,
    private val providerRegistry: ProviderRegistry,
    private val taskRepository: TaskRepository,
    private val externalScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val _uiState = MutableStateFlow(AgentSessionUiState())
    val uiState: StateFlow<AgentSessionUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null
    private var confirmationDeferred: CompletableDeferred<Boolean>? = null

    @Volatile
    private var pauseRequested = false

    fun submitGoal(goal: String, settings: AppSettings) {
        val cleanGoal = goal.trim()
        if (cleanGoal.isEmpty()) return

        activeJob?.cancel()
        confirmationDeferred?.cancel()
        pauseRequested = false

        val createdMs = System.currentTimeMillis()
        val provider = providerRegistry.getById(settings.selectedProviderId)
        _uiState.update {
            AgentSessionUiState(
                sessionState = SessionState.OBSERVING,
                activeGoal = cleanGoal,
                activeProviderName = provider.descriptor.displayName,
                statusBanner = "Running: $cleanGoal",
                events = listOf(
                    TaskEvent(
                        actor = "User",
                        summary = cleanGoal,
                        riskLevel = RiskLevel.LOW,
                    )
                ),
            )
        }

        activeJob = externalScope.launch {
            interactionEngine.showLiveStatus("Running: ${cleanGoal.take(36)}")
            var stepCount = 0
            var finalStatus = "COMPLETED"
            var finalSummary = "Completed"

            try {
                // 1. Observe active screen
                val observation = interactionEngine.observeCurrentScreen()
                _uiState.update {
                    it.copy(
                        currentObservation = observation,
                        sessionState = SessionState.THINKING,
                        statusBanner = "Planning steps…",
                    )
                }

                // 2. Plan with selected AI provider if ready, otherwise instantaneous offline router
                val providerStatus = provider.status()
                val rawModelOutput = StringBuilder()
                val plan = if (providerStatus is ProviderStatus.Ready) {
                    var failedMsg: String? = null
                    runCatching {
                        provider.streamCompletion(
                            AgentRequest(
                                systemPrompt = DecisionEngine.buildAgentSystemPrompt(observation),
                                userPrompt = cleanGoal,
                                screenshotBase64 = observation.screenshotJpegBase64,
                                modelName = settings.selectedModelName,
                            )
                        ).collect { chunk ->
                            if (chunk.error != null) {
                                failedMsg = chunk.error
                            } else if (chunk.textDelta.isNotEmpty()) {
                                rawModelOutput.append(chunk.textDelta)
                                _uiState.update { st -> st.copy(streamingModelText = rawModelOutput.toString()) }
                            }
                        }
                    }.onFailure { err -> failedMsg = err.message }

                    if (failedMsg != null && rawModelOutput.isBlank()) {
                        appendEvent("Router", "AI note ($failedMsg) → using built-in offline engine", RiskLevel.LOW)
                        DecisionEngine.buildOfflineFallbackPlan(cleanGoal, observation)
                    } else {
                        DecisionEngine.parseOrFallback(rawModelOutput.toString(), cleanGoal, observation)
                    }
                } else {
                    appendEvent("Offline Engine", "Instant local action plan (no cloud key required)", RiskLevel.LOW)
                    DecisionEngine.buildOfflineFallbackPlan(cleanGoal, observation)
                }

                _uiState.update {
                    it.copy(
                        plannedCommands = plan.commands,
                        statusBanner = "${plan.note} (${settings.executionMode.displayName})",
                    )
                }

                // 3. Execute each planned command cleanly through SafetyGate
                val maxSteps = settings.maxStepsPerTask.coerceAtLeast(1)
                for ((idx, cmd) in plan.commands.take(maxSteps).withIndex()) {
                    while (pauseRequested) {
                        _uiState.update { it.copy(sessionState = SessionState.PAUSED, statusBanner = "Paused by user") }
                        delay(200L)
                    }

                    _uiState.update {
                        it.copy(
                            currentStepIndex = idx,
                            sessionState = SessionState.EXECUTING,
                            statusBanner = "Step ${idx + 1}/${plan.commands.size}: ${cmd.type.wireVerb}",
                        )
                    }
                    interactionEngine.showLiveStatus("Step ${idx + 1}: ${cmd.type.wireVerb}")

                    val nx = cmd.args["x"]?.toIntOrNull()
                    val ny = cmd.args["y"]?.toIntOrNull()
                    if (nx != null && ny != null) {
                        interactionEngine.highlightTarget(nx, ny, cmd.args["label"] ?: cmd.type.wireVerb)
                    }

                    val decision = SafetyGate.evaluate(
                        command = cmd,
                        mode = settings.executionMode,
                        observation = observation,
                        confirmBeforeSensitive = settings.actionConfirmBeforeSensitives,
                    )

                    if (!decision.allowed) {
                        appendEvent("SafetyGate", "Blocked: ${decision.reason}", RiskLevel.BLOCKED, cmd.rawLine)
                        continue
                    }

                    if (decision.requiresConfirmation) {
                        val deferred = CompletableDeferred<Boolean>()
                        confirmationDeferred = deferred
                        _uiState.update {
                            it.copy(
                                sessionState = SessionState.AWAITING_CONFIRMATION,
                                pendingConfirmation = ExecutionConfirmationRequest(cmd, decision),
                                statusBanner = "Confirm: ${decision.reason}",
                            )
                        }
                        val approved = deferred.await()
                        _uiState.update { it.copy(pendingConfirmation = null) }
                        if (!approved) {
                            appendEvent("User", "Denied: ${cmd.rawLine}", RiskLevel.MEDIUM, cmd.rawLine)
                            finalStatus = "CANCELLED"
                            finalSummary = "Cancelled at confirmation step"
                            break
                        }
                    }

                    val result = interactionEngine.executeCommand(cmd, settings.executionMode)
                    stepCount++
                    appendEvent(
                        actor = "Executor",
                        summary = result.message,
                        riskLevel = decision.riskLevel,
                        raw = cmd.rawLine,
                    )

                    if (cmd.type == CommandType.DONE) {
                        finalSummary = cmd.args["text"]?.takeIf { it.isNotBlank() } ?: result.message
                    }
                    if (!result.success && cmd.type != CommandType.WAIT) {
                        SanitizedLogger.w("AgentOrchestrator", "Step failed: ${result.message}")
                    }
                }

                _uiState.update {
                    it.copy(
                        sessionState = if (finalStatus == "CANCELLED") SessionState.CANCELLED else SessionState.COMPLETED,
                        statusBanner = finalSummary,
                    )
                }
                interactionEngine.showLiveStatus("Done: ${finalSummary.take(40)}")
                if (settings.spokenFeedbackEnabled) {
                    interactionEngine.speakFeedback(finalSummary)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                finalStatus = "FAILED"
                finalSummary = t.message ?: "Execution interrupted"
                appendEvent("System", finalSummary, RiskLevel.MEDIUM)
                _uiState.update {
                    it.copy(
                        sessionState = SessionState.FAILED,
                        statusBanner = finalSummary,
                    )
                }
                interactionEngine.showLiveStatus("Error: ${finalSummary.take(36)}")
            } finally {
                interactionEngine.clearHighlights()
                if (finalStatus != "CANCELLED" || stepCount > 0) {
                    taskRepository.recordTask(
                        goal = cleanGoal,
                        mode = settings.executionMode.displayName,
                        providerId = provider.descriptor.id,
                        status = finalStatus,
                        summary = finalSummary,
                        createdAtMs = createdMs,
                        finishedAtMs = System.currentTimeMillis(),
                        stepCount = stepCount,
                    )
                }
            }
        }
    }

    fun confirmPending(approved: Boolean) {
        confirmationDeferred?.complete(approved)
    }

    fun togglePause() {
        pauseRequested = !pauseRequested
    }

    fun emergencyStop() {
        pauseRequested = false
        confirmationDeferred?.complete(false)
        activeJob?.cancel()
        externalScope.launch {
            interactionEngine.clearHighlights()
            interactionEngine.showLiveStatus("Emergency Stop")
        }
        _uiState.update {
            it.copy(
                sessionState = SessionState.CANCELLED,
                pendingConfirmation = null,
                isEmergencyStopped = true,
                statusBanner = "Emergency stop triggered.",
            )
        }
    }

    private fun appendEvent(actor: String, summary: String, riskLevel: RiskLevel, raw: String = "") {
        _uiState.update { st ->
            st.copy(
                events = (st.events + TaskEvent(
                    actor = actor,
                    summary = summary,
                    riskLevel = riskLevel,
                    rawCommand = raw,
                )).takeLast(60),
            )
        }
    }
}
