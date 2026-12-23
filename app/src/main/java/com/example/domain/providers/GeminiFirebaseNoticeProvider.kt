package com.example.domain.providers

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Firebase AI Logic was declined during setup, so built-in Google Gemini is intentionally disabled
 * without embedding API keys or bypassing Firebase via direct REST calls.
 */
class GeminiFirebaseNoticeProvider(
    override val descriptor: ProviderDescriptor,
) : AIProvider {

    override suspend fun generatePlan(request: AgentRequest): Flow<AgentChunk> = flow {
        throw IllegalStateException(NOTICE_MESSAGE)
    }

    override suspend fun validateConnection(modelId: String, timeoutSec: Int): ProviderStatus =
        ProviderStatus.Unavailable(NOTICE_MESSAGE)

    companion object {
        const val NOTICE_MESSAGE =
            "Built-in Google Gemini requires Firebase AI Logic, which was declined during setup. " +
                "Choose OpenAI, Anthropic, OpenRouter, Ollama, LM Studio, vLLM, or a custom endpoint " +
                "in Model Manager — or enable Firebase to connect Gemini."
    }
}
