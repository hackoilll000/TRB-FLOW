package com.example.domain.providers

import com.example.core.security.KeystoreSecretStore
import com.example.data.preferences.AppSettings
import okhttp3.OkHttpClient

open class ProviderRegistry(
    private val secretStore: KeystoreSecretStore,
    private val httpClient: OkHttpClient,
    private val localGgufRuntime: LocalGgufRuntime? = null,
    private val ensureLocalModelLoaded: (suspend () -> Result<String>)? = null,
) {
    val descriptors: List<ProviderDescriptor> = listOf(
        ProviderDescriptor(
            id = "local_offline",
            displayName = "On-Device AI (Offline)",
            description = "Runs downloaded GGUF models directly on your phone. No API key or internet needed.",
            defaultModel = "on-device-gguf",
            defaultEndpoint = "",
            suggestedModels = listOf("on-device-gguf"),
            secretKeyName = null,
            capabilities = ProviderCapabilities(
                supportsStreaming = true,
                supportsVision = false,
                supportsStructuredOutput = false,
                requiresApiKey = false,
                isLocalEndpoint = true,
                billingNotice = "100% private & free. Runs offline on your phone's CPU.",
            ),
        ),
        ProviderDescriptor(
            id = "openai",
            displayName = "OpenAI",
            description = "Hosted GPT models with streaming and vision support.",
            defaultModel = "gpt-4o-mini",
            defaultEndpoint = "https://api.openai.com/v1",
            suggestedModels = listOf("gpt-4o-mini", "gpt-4o", "o4-mini"),
            secretKeyName = KeystoreSecretStore.KEY_OPENAI,
            capabilities = ProviderCapabilities(
                supportsStreaming = true,
                supportsVision = true,
                supportsStructuredOutput = true,
                requiresApiKey = true,
                isLocalEndpoint = false,
                billingNotice = "Hosted API: requests may incur OpenAI usage charges.",
            ),
        ),
        ProviderDescriptor(
            id = "anthropic",
            displayName = "Anthropic",
            description = "Claude Messages API with SSE streaming and screenshot input.",
            defaultModel = "claude-3-5-haiku-latest",
            defaultEndpoint = "https://api.anthropic.com/v1",
            suggestedModels = listOf("claude-3-5-haiku-latest", "claude-3-7-sonnet-latest"),
            secretKeyName = KeystoreSecretStore.KEY_ANTHROPIC,
            capabilities = ProviderCapabilities(
                supportsStreaming = true,
                supportsVision = true,
                supportsStructuredOutput = false,
                requiresApiKey = true,
                isLocalEndpoint = false,
                billingNotice = "Hosted API: requests may incur Anthropic usage charges.",
            ),
        ),
        ProviderDescriptor(
            id = "openrouter",
            displayName = "OpenRouter",
            description = "Unified gateway to multiple open and commercial model vendors.",
            defaultModel = "openai/gpt-4o-mini",
            defaultEndpoint = "https://openrouter.ai/api/v1",
            suggestedModels = listOf("openai/gpt-4o-mini", "anthropic/claude-3.5-haiku", "meta-llama/llama-3.3-70b-instruct"),
            secretKeyName = KeystoreSecretStore.KEY_OPENROUTER,
            capabilities = ProviderCapabilities(
                supportsStreaming = true,
                supportsVision = true,
                supportsStructuredOutput = true,
                requiresApiKey = true,
                isLocalEndpoint = false,
                billingNotice = "Hosted gateway: usage billed via your OpenRouter account.",
            ),
        ),
        ProviderDescriptor(
            id = "gemini_firebase",
            displayName = "Google Gemini (Firebase)",
            description = "Requires Firebase AI Logic (declined during setup).",
            defaultModel = "gemini-4-hydrogen",
            defaultEndpoint = "",
            suggestedModels = listOf("gemini-4-hydrogen", "gemini-3.5-flash-lite"),
            secretKeyName = null,
            capabilities = ProviderCapabilities(
                supportsStreaming = true,
                supportsVision = true,
                supportsStructuredOutput = true,
                requiresApiKey = false,
                isLocalEndpoint = false,
                billingNotice = "Built-in Gemini requires enabling Firebase AI Logic.",
            ),
            availableInCurrentBuild = false,
        ),
        ProviderDescriptor(
            id = "ollama",
            displayName = "Ollama (LAN / Self-Hosted)",
            description = "Connect to an Ollama server on your local network (/v1).",
            defaultModel = "qwen2.5:3b",
            defaultEndpoint = "http://192.168.1.100:11434/v1",
            suggestedModels = listOf("qwen2.5:3b", "llama3.2:3b", "gemma3:4b"),
            secretKeyName = KeystoreSecretStore.KEY_OLLAMA,
            capabilities = ProviderCapabilities(
                supportsStreaming = true,
                supportsVision = false,
                supportsStructuredOutput = false,
                requiresApiKey = false,
                isLocalEndpoint = true,
                billingNotice = "Runs on your own machine. Free of cloud API fees.",
            ),
        ),
        ProviderDescriptor(
            id = "lmstudio",
            displayName = "LM Studio (LAN)",
            description = "OpenAI-compatible local server running via LM Studio.",
            defaultModel = "local-model",
            defaultEndpoint = "http://192.168.1.100:1234/v1",
            suggestedModels = listOf("local-model"),
            secretKeyName = null,
            capabilities = ProviderCapabilities(
                supportsStreaming = true,
                supportsVision = false,
                supportsStructuredOutput = false,
                requiresApiKey = false,
                isLocalEndpoint = true,
                billingNotice = "Runs on your own LAN computer.",
            ),
        ),
        ProviderDescriptor(
            id = "vllm",
            displayName = "vLLM (LAN / Self-Hosted)",
            description = "High-throughput self-hosted OpenAI-compatible inference server.",
            defaultModel = "Qwen/Qwen2.5-3B-Instruct",
            defaultEndpoint = "http://192.168.1.100:8000/v1",
            suggestedModels = listOf("Qwen/Qwen2.5-3B-Instruct"),
            secretKeyName = KeystoreSecretStore.KEY_CUSTOM,
            capabilities = ProviderCapabilities(
                supportsStreaming = true,
                supportsVision = false,
                supportsStructuredOutput = true,
                requiresApiKey = false,
                isLocalEndpoint = true,
                billingNotice = "Runs on your own infrastructure.",
            ),
        ),
        ProviderDescriptor(
            id = "custom",
            displayName = "Custom HTTP Endpoint",
            description = "Any OpenAI-compatible /v1/chat/completions endpoint.",
            defaultModel = "default",
            defaultEndpoint = "https://your-server.example/v1",
            suggestedModels = listOf("default"),
            secretKeyName = KeystoreSecretStore.KEY_CUSTOM,
            capabilities = ProviderCapabilities(
                supportsStreaming = true,
                supportsVision = true,
                supportsStructuredOutput = false,
                requiresApiKey = false,
                isLocalEndpoint = true,
                billingNotice = "Charges depend on your configured endpoint.",
            ),
        ),
    )

    fun descriptorFor(id: String): ProviderDescriptor =
        descriptors.firstOrNull { it.id == id } ?: descriptors.first()

    fun hasKeyFor(providerId: String): Boolean {
        val keyName = descriptorFor(providerId).secretKeyName ?: return true
        return secretStore.hasSecret(keyName)
    }

    open fun providerFor(settings: AppSettings): AIProvider {
        val desc = descriptorFor(settings.selectedProviderId)
        // Automatic offline fallback: if user selected a cloud provider that requires an API key
        // and hasn't added one, seamlessly run the real on-device model instead of failing!
        if (desc.capabilities.requiresApiKey && !hasKeyFor(desc.id) && localGgufRuntime != null) {
            return LocalOnDeviceProvider(descriptorFor("local_offline"), localGgufRuntime, ensureLocalModelLoaded)
        }
        return when (desc.id) {
            "local_offline" -> LocalOnDeviceProvider(
                desc,
                localGgufRuntime ?: LocalGgufRuntime(),
                ensureLocalModelLoaded,
            )
            "anthropic" -> AnthropicProvider(desc, { secretStore.getSecret(KeystoreSecretStore.KEY_ANTHROPIC) }, httpClient)
            "gemini_firebase" -> GeminiFirebaseNoticeProvider(desc)
            "ollama" -> OpenAICompatibleProvider(desc, { settings.ollamaEndpointUrl }, { secretStore.getSecret(KeystoreSecretStore.KEY_OLLAMA) }, httpClient)
            "lmstudio" -> OpenAICompatibleProvider(desc, { settings.lmStudioEndpointUrl }, { null }, httpClient)
            "vllm" -> OpenAICompatibleProvider(desc, { settings.vllmEndpointUrl }, { secretStore.getSecret(KeystoreSecretStore.KEY_CUSTOM) }, httpClient)
            "custom" -> OpenAICompatibleProvider(desc, { settings.customEndpointUrl }, { secretStore.getSecret(KeystoreSecretStore.KEY_CUSTOM) }, httpClient)
            "openrouter" -> OpenAICompatibleProvider(desc, { desc.defaultEndpoint }, { secretStore.getSecret(KeystoreSecretStore.KEY_OPENROUTER) }, httpClient)
            else -> OpenAICompatibleProvider(desc, { desc.defaultEndpoint }, { secretStore.getSecret(KeystoreSecretStore.KEY_OPENAI) }, httpClient)
        }
    }
}
