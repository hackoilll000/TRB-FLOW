package com.example.domain.decision

import com.example.core.model.AgentCommand
import com.example.core.model.CommandType
import com.example.core.model.RiskLevel
import com.example.core.model.ScreenObservation
import com.example.domain.safety.SafetyGate

enum class DecisionKind {
    IS_FOR_ASSISTANT,
    IS_TASK_COMPLETE,
    IS_ACTION_SAFE,
    NEEDS_FRESH_OBSERVATION,
    IS_PLAN_STALE,
}

data class DecisionRequest(
    val kind: DecisionKind,
    val userPrompt: String,
    val candidateCommand: AgentCommand? = null,
    val observation: ScreenObservation? = null,
    val lastObservationTimestampMs: Long = 0L,
    val recentOutput: String = "",
)

data class DecisionResult(
    val kind: DecisionKind,
    val answer: Boolean,
    val confidence: Float,
    val reason: String,
    val usedHeuristicFallback: Boolean,
)

/**
 * Dual-speed Decision Engine adapted from upstream Freefall `src/freefall/decide/`.
 * Provides explicit offline heuristic decisions labeled honestly as heuristics.
 */
class HeuristicDecisionEngine {

    private val assistantStopWords = setOf("nevermind", "ignore that", "talking to someone else", "cancel that")
    private val completionVerbs = listOf("done", "finished", "completed", "task complete")

    fun decide(request: DecisionRequest, nowMs: Long = System.currentTimeMillis()): DecisionResult {
        return when (request.kind) {
            DecisionKind.IS_FOR_ASSISTANT -> {
                val lower = request.userPrompt.trim().lowercase()
                val ignored = lower.isEmpty() || assistantStopWords.any { lower.contains(it) }
                DecisionResult(
                    kind = request.kind,
                    answer = !ignored,
                    confidence = if (ignored) 0.7f else 0.85f,
                    reason = if (ignored) "Heuristic: utterance looks empty or dismissed." else "Heuristic: explicit request directed at TRB Flow.",
                    usedHeuristicFallback = true,
                )
            }

            DecisionKind.IS_TASK_COMPLETE -> {
                val lower = request.recentOutput.lowercase()
                val done = completionVerbs.any { lower.contains("\n$it") || lower.startsWith("$it ") || lower == it }
                DecisionResult(
                    kind = request.kind,
                    answer = done,
                    confidence = if (done) 0.85f else 0.6f,
                    reason = if (done) "Heuristic: planner emitted a completion command." else "Heuristic: no completion signal yet.",
                    usedHeuristicFallback = true,
                )
            }

            DecisionKind.IS_ACTION_SAFE -> {
                val cmd = request.candidateCommand
                val risk = if (cmd != null) SafetyGate.classifyRisk(cmd, observation = request.observation) else RiskLevel.LOW
                val safe = risk == RiskLevel.LOW || risk == RiskLevel.MEDIUM
                DecisionResult(
                    kind = request.kind,
                    answer = safe,
                    confidence = 0.9f,
                    reason = "Heuristic safety check classified risk as ${risk.label}.",
                    usedHeuristicFallback = true,
                )
            }

            DecisionKind.NEEDS_FRESH_OBSERVATION -> {
                val ageMs = nowMs - request.lastObservationTimestampMs
                val needsRefresh = request.observation == null || ageMs > STALE_OBSERVATION_MS ||
                    request.candidateCommand?.type == CommandType.OBSERVE_SCREEN
                DecisionResult(
                    kind = request.kind,
                    answer = needsRefresh,
                    confidence = 0.85f,
                    reason = if (needsRefresh) "Heuristic: observation missing or older than ${STALE_OBSERVATION_MS / 1000}s." else "Heuristic: current observation is fresh.",
                    usedHeuristicFallback = true,
                )
            }

            DecisionKind.IS_PLAN_STALE -> {
                val ageMs = nowMs - (request.observation?.timestampMs ?: 0L)
                val stale = request.observation != null && ageMs > STALE_PLAN_MS
                DecisionResult(
                    kind = request.kind,
                    answer = stale,
                    confidence = 0.75f,
                    reason = if (stale) "Heuristic: screen context aged beyond ${STALE_PLAN_MS / 1000}s." else "Heuristic: plan still matches observation window.",
                    usedHeuristicFallback = true,
                )
            }
        }
    }

    companion object {
        const val STALE_OBSERVATION_MS = 12_000L
        const val STALE_PLAN_MS = 30_000L
    }
}
