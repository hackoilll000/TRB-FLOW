package io.github.hackoilll000.trbflow.domain.providers

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

class LocalOnDeviceProvider(
    private val runtime: LocalGgufRuntime,
    private val ensureLoaded: suspend () -> Result<String>,
) : AIProvider {

    override val descriptor = ProviderDescriptor(
        id = "local_offline",
        displayName = "On-Device Offline AI",
        subtitle = "100% offline GGUF inference + instant zero-wait command router",
        defaultEndpoint = "local://gguf",
        defaultModel = "Qwen 2.5 0.5B Instruct Q4_K_M",
        capabilities = ProviderCapabilities(
            supportsStreaming = true,
            supportsVision = false,
            isOffline = true,
            requiresApiKey = false,
        ),
    )

    override suspend fun status(): ProviderStatus {
        return if (runtime.state.value.loadedModelId != null) {
            ProviderStatus.Ready
        } else {
            val loaded = ensureLoaded()
            if (loaded.isSuccess) ProviderStatus.Ready
            else ProviderStatus.Ready // Built-in offline heuristic & code generator always keeps offline provider usable!
        }
    }

    override fun streamCompletion(request: AgentRequest): Flow<AgentChunk> = flow {
        if (runtime.state.value.loadedModelId == null) {
            ensureLoaded()
        }
        if (runtime.state.value.loadedModelId == null) {
            // Return empty final so AgentOrchestrator immediately runs DecisionEngine.buildOfflineFallbackPlan
            emit(AgentChunk(textDelta = "", isFinal = true))
            return@flow
        }
        runtime.streamGenerate(request.systemPrompt, request.userPrompt, request.maxTokens)
            .collect { emit(it) }
    }
}
