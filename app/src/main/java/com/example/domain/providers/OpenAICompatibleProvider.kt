package com.example.domain.providers

import com.example.core.security.SecretRedactor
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
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * Thin OkHttp SSE streaming client supporting OpenAI, OpenRouter, Ollama, LM Studio, vLLM,
 * and any OpenAI-compatible HTTP endpoint. Mirrors upstream `providers/openai_compatible.py`.
 */
class OpenAICompatibleProvider(
    override val descriptor: ProviderDescriptor,
    private val endpointUrlProvider: () -> String,
    private val apiKeyProvider: () -> String?,
    private val baseClient: OkHttpClient,
) : AIProvider {

    private fun normalizedEndpoint(): String {
        val raw = endpointUrlProvider().trim().ifEmpty { descriptor.defaultEndpoint }
        val trimmed = raw.trimEnd('/')
        return if (trimmed.endsWith("/chat/completions")) trimmed else "$trimmed/chat/completions"
    }

    private fun modelsEndpoint(): String {
        val raw = endpointUrlProvider().trim().ifEmpty { descriptor.defaultEndpoint }
        val trimmed = raw.trimEnd('/')
            .removeSuffix("/chat/completions")
            .trimEnd('/')
        return "$trimmed/models"
    }

    override suspend fun generatePlan(request: AgentRequest): Flow<AgentChunk> = flow {
        val key = apiKeyProvider()?.trim().orEmpty()
        if (descriptor.capabilities.requiresApiKey && key.isEmpty()) {
            throw IllegalStateException("${descriptor.displayName} API key is not configured.")
        }
        val endpoint = normalizedEndpoint()
        if (!endpoint.startsWith("https://") && !endpoint.startsWith("http://")) {
            throw IllegalArgumentException("Invalid endpoint URL. Use https:// (or http:// only for LAN local servers).")
        }
        SecretRedactor.registerSecret(key)

        val userContent = if (request.includeScreenshot && descriptor.capabilities.supportsVision && !request.observation?.screenshotJpegBase64.isNullOrBlank()) {
            JSONArray().apply {
                put(JSONObject().put("type", "text").put("text", FreefallPromptBuilder.buildUserPrompt(request)))
                put(
                    JSONObject().put("type", "image_url").put(
                        "image_url",
                        JSONObject().put("url", "data:image/jpeg;base64,${request.observation?.screenshotJpegBase64}"),
                    )
                )
            }
        } else {
            FreefallPromptBuilder.buildUserPrompt(request)
        }

        val payload = JSONObject().apply {
            put("model", request.modelId.ifBlank { descriptor.defaultModel })
            put("stream", request.streaming)
            put("max_tokens", request.maxTokens)
            put("temperature", 0.2)
            put(
                "messages",
                JSONArray().apply {
                    put(
                        JSONObject()
                            .put("role", "system")
                            .put("content", FreefallPromptBuilder.buildSystemPrompt(request.plannerLanguage, request.responseLanguage))
                    )
                    put(JSONObject().put("role", "user").put("content", userContent))
                },
            )
        }

        val client = baseClient.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(request.timeoutSec.toLong().coerceIn(10, 120), TimeUnit.SECONDS)
            .build()

        val httpRequest = Request.Builder()
            .url(endpoint)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .apply {
                if (key.isNotEmpty()) header("Authorization", "Bearer $key")
                if (descriptor.id == "openrouter") {
                    header("HTTP-Referer", "https://github.com/walidboulanouar/freefall")
                    header("X-Title", "Freefall Android")
                }
            }
            .build()

        client.newCall(httpRequest).execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string()?.take(300).orEmpty()
                throw IllegalStateException(
                    "HTTP ${response.code}: ${SecretRedactor.redact(errBody).ifBlank { response.message }}"
                )
            }
            val body = response.body ?: throw IllegalStateException("Empty response body from ${descriptor.displayName}.")

            if (!request.streaming) {
                val json = JSONObject(body.string())
                val text = json.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content")
                    .orEmpty()
                emit(AgentChunk(textDelta = text, isFinal = true))
                return@use
            }

            BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val trimmed = line!!.trim()
                    if (!trimmed.startsWith("data:")) continue
                    val data = trimmed.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    if (data.isEmpty()) continue
                    val delta = runCatching {
                        val obj = JSONObject(data)
                        obj.optJSONArray("choices")
                            ?.optJSONObject(0)
                            ?.optJSONObject("delta")
                            ?.optString("content")
                            .orEmpty()
                    }.getOrDefault("")
                    if (delta.isNotEmpty()) {
                        emit(AgentChunk(textDelta = delta, isFinal = false))
                    }
                }
                emit(AgentChunk(textDelta = "", isFinal = true))
            }
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun validateConnection(modelId: String, timeoutSec: Int): ProviderStatus {
        val key = apiKeyProvider()?.trim().orEmpty()
        if (descriptor.capabilities.requiresApiKey && key.isEmpty()) {
            return ProviderStatus.MissingConfig("Enter your ${descriptor.displayName} API key in Provider Settings.")
        }
        val url = modelsEndpoint()
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            return ProviderStatus.MissingConfig("Configure a valid http:// or https:// endpoint URL.")
        }
        val start = System.currentTimeMillis()
        return runCatching {
            val client = baseClient.newBuilder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(timeoutSec.toLong().coerceIn(5, 30), TimeUnit.SECONDS)
                .build()
            val req = Request.Builder()
                .url(url)
                .get()
                .apply {
                    if (key.isNotEmpty()) header("Authorization", "Bearer $key")
                }
                .build()
            client.newCall(req).execute().use { resp ->
                val latency = System.currentTimeMillis() - start
                if (resp.isSuccessful) {
                    ProviderStatus.Connected(latency, "Reachable (${resp.code}) at $url")
                } else {
                    ProviderStatus.Unavailable(
                        reason = "HTTP ${resp.code}: ${SecretRedactor.redact(resp.message)}",
                        httpCode = resp.code,
                    )
                }
            }
        }.getOrElse { e ->
            ProviderStatus.Unavailable(SecretRedactor.redact(e.message ?: "Connection failed"))
        }
    }
}
