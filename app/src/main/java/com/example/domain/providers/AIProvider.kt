package com.example.domain.providers

import com.example.core.model.ScreenObservation
import kotlinx.coroutines.flow.Flow

data class ProviderCapabilities(
    val supportsStreaming: Boolean,
    val supportsVision: Boolean,
    val supportsStructuredOutput: Boolean,
    val requiresApiKey: Boolean,
    val isLocalEndpoint: Boolean,
    val billingNotice: String,
)

data class ProviderDescriptor(
    val id: String,
    val displayName: String,
    val description: String,
    val defaultModel: String,
    val defaultEndpoint: String,
    val suggestedModels: List<String>,
    val secretKeyName: String?,
    val capabilities: ProviderCapabilities,
    val availableInCurrentBuild: Boolean = true,
)

data class AgentRequest(
    val prompt: String,
    val modelId: String,
    val observation: ScreenObservation?,
    val plannerLanguage: String = "English",
    val responseLanguage: String = "English",
    val maxTokens: Int = 1024,
    val timeoutSec: Int = 30,
    val streaming: Boolean = true,
    val includeScreenshot: Boolean = false,
)

data class AgentChunk(
    val textDelta: String,
    val isFinal: Boolean = false,
)

sealed interface ProviderStatus {
    data class Connected(val latencyMs: Long, val detail: String) : ProviderStatus
    data class MissingConfig(val reason: String) : ProviderStatus
    data class Unavailable(val reason: String, val httpCode: Int? = null) : ProviderStatus
}

interface AIProvider {
    val descriptor: ProviderDescriptor
    suspend fun generatePlan(request: AgentRequest): Flow<AgentChunk>
    suspend fun validateConnection(modelId: String, timeoutSec: Int): ProviderStatus
}

object FreefallPromptBuilder {
    fun buildSystemPrompt(plannerLanguage: String, responseLanguage: String): String = """
        You are TRB Flow Android, a screen-aware mobile AI agent.
        Respond with ONE valid command per line. Do NOT wrap output in markdown code fences or prose.
        Coordinate space is a normalized 0..1000 grid (x: 0 left to 1000 right, y: 0 top to 1000 bottom).
        Allowed Android commands:
        - inspect
        - click X Y
        - long_press X Y
        - swipe X1 Y1 X2 Y2
        - scroll down|up|left|right [1-5]
        - type "text"
        - press enter|back|home|recents|search|delete|tab
        - back
        - home
        - open "App Name"
        - open_url "https://example.com"
        - find_in_app "search query"
        - create_file "filename.txt" "file content"
        - research "topic"
        - download_image "topic or https image url"
        - take_photo
        - record video|audio
        - draw "subject"
        - voice_note "optional dictated text"
        - el_press ID
        - el_type ID "text"
        - el_focus ID
        - wait MS
        - confirm "reason"
        - say "short explanation in $responseLanguage"
        - note "concise status summary"
        - done "final summary in $responseLanguage"
        Never output shell commands, scripts, passwords, or payment details.
        Plan in $plannerLanguage. Speak/summarize in $responseLanguage.
        If an action sends a message, publishes, deletes data, buys, or touches credentials/settings, emit: confirm "exact consequence" first.
    """.trimIndent()

    fun buildUserPrompt(request: AgentRequest): String = buildString {
        appendLine("Goal: ${request.prompt}")
        val obs = request.observation
        if (obs != null) {
            appendLine("Observed app: ${obs.appLabel ?: "Unknown"} (${obs.packageName ?: "unknown"}) via ${obs.source.name}")
            if (obs.displayWidthPx > 0 && obs.displayHeightPx > 0) {
                appendLine("Screen: ${obs.displayWidthPx}x${obs.displayHeightPx} rotation=${obs.rotation}")
            }
            if (obs.hasSensitiveContent) {
                appendLine("WARNING: Screen contains sensitive/password fields. Hidden values are omitted.")
            }
            if (obs.nodes.isNotEmpty()) {
                appendLine("Visible UI elements (ID | role | label | flags):")
                obs.nodes.take(60).forEach { node ->
                    val flags = buildList {
                        if (node.isClickable) add("click")
                        if (node.isEditable) add("edit")
                        if (node.isPassword) add("password-hidden")
                    }.joinToString(",")
                    appendLine("#${node.index} | ${node.role} | ${node.displayLabel().take(60)} | $flags")
                }
            }
        } else {
            appendLine("No screen observation attached yet. Use `say`, `open`, `scroll`, or `inspect`.")
        }
    }
}
