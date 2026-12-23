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
 * Thin OkHttp SSE streaming adapter for Anthropic Messages API (`providers/anthropic.py`).
 */
class AnthropicProvider(
    override val descriptor: ProviderDescriptor,
    private val apiKeyProvider: () -> String?,
    private val baseClient: OkHttpClient,
) : AIProvider {

    override suspend fun generatePlan(request: AgentRequest): Flow<AgentChunk> = flow {
        val key = apiKeyProvider()?.trim().orEmpty()
        if (key.isEmpty()) {
            throw IllegalStateException("Anthropic API key is not configured.")
        }
        SecretRedactor.registerSecret(key)

        val contentArray = JSONArray().apply {
            if (request.includeScreenshot && !request.observation?.screenshotJpegBase64.isNullOrBlank()) {
                put(
                    JSONObject().put("type", "image").put(
                        "source",
                        JSONObject()
                            .put("type", "base64")
                            .put("media_type", "image/jpeg")
                            .put("data", request.observation?.screenshotJpegBase64),
                    )
                )
            }
            put(JSONObject().put("type", "text").put("text", FreefallPromptBuilder.buildUserPrompt(request)))
        }

        val payload = JSONObject().apply {
            put("model", request.modelId.ifBlank { descriptor.defaultModel })
            put("max_tokens", request.maxTokens)
            put("stream", request.streaming)
            put("system", FreefallPromptBuilder.buildSystemPrompt(request.plannerLanguage, request.responseLanguage))
            put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", contentArray)))
        }

        val client = baseClient.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(request.timeoutSec.toLong().coerceIn(10, 120), TimeUnit.SECONDS)
            .build()

        val httpRequest = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .header("x-api-key", key)
            .header("anthropic-version", "2023-06-01")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(httpRequest).execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string()?.take(300).orEmpty()
                throw IllegalStateException(
                    "HTTP ${response.code}: ${SecretRedactor.redact(errBody).ifBlank { response.message }}"
                )
            }
            val body = response.body ?: throw IllegalStateException("Empty Anthropic response.")
            if (!request.streaming) {
                val json = JSONObject(body.string())
                val text = json.optJSONArray("content")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    .orEmpty()
                emit(AgentChunk(text, isFinal = true))
                return@use
            }

            BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val trimmed = line!!.trim()
                    if (!trimmed.startsWith("data:")) continue
                    val data = trimmed.removePrefix("data:").trim()
                    if (data.isEmpty() || data == "[DONE]") continue
                    val obj = runCatching { JSONObject(data) }.getOrNull() ?: continue
                    if (obj.optString("type") == "content_block_delta") {
                        val delta = obj.optJSONObject("delta")?.optString("text").orEmpty()
                        if (delta.isNotEmpty()) emit(AgentChunk(delta, isFinal = false))
                    }
                }
                emit(AgentChunk("", isFinal = true))
            }
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun validateConnection(modelId: String, timeoutSec: Int): ProviderStatus {
        val key = apiKeyProvider()?.trim().orEmpty()
        if (key.isEmpty()) {
            return ProviderStatus.MissingConfig("Enter your Anthropic API key in Provider Settings.")
        }
        val start = System.currentTimeMillis()
        return runCatching {
            val client = baseClient.newBuilder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(timeoutSec.toLong().coerceIn(5, 30), TimeUnit.SECONDS)
                .build()
            val req = Request.Builder()
                .url("https://api.anthropic.com/v1/models")
                .header("x-api-key", key)
                .header("anthropic-version", "2023-06-01")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val latency = System.currentTimeMillis() - start
                if (resp.isSuccessful) {
                    ProviderStatus.Connected(latency, "Anthropic API reachable (${resp.code})")
                } else {
                    ProviderStatus.Unavailable("HTTP ${resp.code}: ${SecretRedactor.redact(resp.message)}", resp.code)
                }
            }
        }.getOrElse { e ->
            ProviderStatus.Unavailable(SecretRedactor.redact(e.message ?: "Connection failed"))
        }
    }
}
