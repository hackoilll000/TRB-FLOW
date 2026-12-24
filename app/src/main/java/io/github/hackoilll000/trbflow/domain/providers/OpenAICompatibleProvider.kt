package io.github.hackoilll000.trbflow.domain.providers

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class OpenAICompatibleProvider(
    override val descriptor: ProviderDescriptor,
    private val httpClient: OkHttpClient,
    private val endpointProvider: () -> String,
    private val apiKeyProvider: () -> String?,
) : AIProvider {

    override suspend fun status(): ProviderStatus {
        val url = endpointProvider().trim()
        if (!url.startsWith("https://") && !url.startsWith("http://127.0.0.1") && !url.startsWith("http://localhost")) {
            return ProviderStatus.MissingConfig("Configure a valid https:// (or localhost http://) endpoint URL.")
        }
        if (descriptor.capabilities.requiresApiKey && apiKeyProvider().isNullOrBlank()) {
            return ProviderStatus.MissingConfig("API key not set for ${descriptor.displayName}.")
        }
        return ProviderStatus.Ready
    }

    override fun streamCompletion(request: AgentRequest): Flow<AgentChunk> = flow {
        val baseUrl = endpointProvider().trim().trimEnd('/')
        if (baseUrl.isEmpty()) {
            emit(AgentChunk(error = "Endpoint URL is empty."))
            return@flow
        }
        val model = request.modelName.ifBlank { descriptor.defaultModel }
        val messages = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", request.systemPrompt))
            put(JSONObject().put("role", "user").put("content", request.userPrompt))
        }
        val payload = JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("max_tokens", request.maxTokens)
            .put("temperature", request.temperature.toDouble())
            .put("stream", false)

        val reqBuilder = Request.Builder()
            .url("$baseUrl/chat/completions")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .header("Content-Type", "application/json")
        apiKeyProvider()?.takeIf { it.isNotBlank() }?.let { key ->
            reqBuilder.header("Authorization", "Bearer $key")
        }

        val resp = runCatching { httpClient.newCall(reqBuilder.build()).execute() }
            .getOrElse { err ->
                emit(AgentChunk(error = err.message ?: "Network error"))
                return@flow
            }
        resp.use { r ->
            val bodyStr = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                emit(AgentChunk(error = "HTTP ${r.code}: ${bodyStr.take(180)}"))
                return@flow
            }
            val text = runCatching {
                JSONObject(bodyStr).getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message").getString("content")
            }.getOrDefault("")
            emit(AgentChunk(textDelta = text, isFinal = true))
        }
    }.flowOn(Dispatchers.IO)
}

class AnthropicProvider(
    override val descriptor: ProviderDescriptor,
    private val httpClient: OkHttpClient,
    private val endpointProvider: () -> String,
    private val apiKeyProvider: () -> String?,
) : AIProvider {

    override suspend fun status(): ProviderStatus {
        return if (apiKeyProvider().isNullOrBlank()) {
            ProviderStatus.MissingConfig("Anthropic API key not set.")
        } else ProviderStatus.Ready
    }

    override fun streamCompletion(request: AgentRequest): Flow<AgentChunk> = flow {
        val key = apiKeyProvider()?.takeIf { it.isNotBlank() }
        if (key == null) {
            emit(AgentChunk(error = "Anthropic API key missing."))
            return@flow
        }
        val baseUrl = endpointProvider().trim().trimEnd('/').ifEmpty { descriptor.defaultEndpoint }
        val payload = JSONObject()
            .put("model", request.modelName.ifBlank { descriptor.defaultModel })
            .put("max_tokens", request.maxTokens)
            .put("system", request.systemPrompt)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", request.userPrompt)))

        val req = Request.Builder()
            .url("$baseUrl/v1/messages")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .header("x-api-key", key)
            .header("anthropic-version", "2023-06-01")
            .build()

        val resp = runCatching { httpClient.newCall(req).execute() }.getOrElse { err ->
            emit(AgentChunk(error = err.message ?: "Network error"))
            return@flow
        }
        resp.use { r ->
            val bodyStr = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                emit(AgentChunk(error = "HTTP ${r.code}: ${bodyStr.take(180)}"))
                return@flow
            }
            val text = runCatching {
                JSONObject(bodyStr).getJSONArray("content").getJSONObject(0).getString("text")
            }.getOrDefault("")
            emit(AgentChunk(textDelta = text, isFinal = true))
        }
    }.flowOn(Dispatchers.IO)
}

class GeminiFirebaseNoticeProvider : AIProvider {
    override val descriptor = ProviderDescriptor(
        id = "gemini_notice",
        displayName = "Google Gemini (Unavailable)",
        subtitle = "Requires Firebase AI Logic (declined at setup)",
        defaultEndpoint = "",
        defaultModel = "gemini-2.5-flash",
        capabilities = ProviderCapabilities(
            supportsStreaming = false,
            supportsVision = false,
            isOffline = false,
            requiresApiKey = false,
            requiresFirebase = true,
        ),
    )

    override suspend fun status(): ProviderStatus =
        ProviderStatus.Unavailable("Built-in Gemini requires Firebase AI Logic, which was declined during setup.")

    override fun streamCompletion(request: AgentRequest): Flow<AgentChunk> = flow {
        emit(AgentChunk(error = "Built-in Gemini unavailable in this build. Use On-Device Offline AI or OpenAI/Anthropic/OpenRouter."))
    }
}
