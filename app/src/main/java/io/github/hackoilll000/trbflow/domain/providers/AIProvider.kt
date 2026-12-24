package io.github.hackoilll000.trbflow.domain.providers

import kotlinx.coroutines.flow.Flow

data class ProviderCapabilities(
    val supportsStreaming: Boolean,
    val supportsVision: Boolean,
    val isOffline: Boolean,
    val requiresApiKey: Boolean,
    val requiresFirebase: Boolean = false,
)

data class ProviderDescriptor(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val defaultEndpoint: String,
    val defaultModel: String,
    val capabilities: ProviderCapabilities,
)

sealed class ProviderStatus {
    data object Ready : ProviderStatus()
    data class MissingConfig(val message: String) : ProviderStatus()
    data class Unavailable(val message: String) : ProviderStatus()
}

data class AgentRequest(
    val systemPrompt: String,
    val userPrompt: String,
    val screenshotBase64: String? = null,
    val modelName: String = "",
    val maxTokens: Int = 512,
    val temperature: Float = 0.2f,
)

data class AgentChunk(
    val textDelta: String = "",
    val isFinal: Boolean = false,
    val error: String? = null,
)

interface AIProvider {
    val descriptor: ProviderDescriptor
    suspend fun status(): ProviderStatus
    fun streamCompletion(request: AgentRequest): Flow<AgentChunk>
}
