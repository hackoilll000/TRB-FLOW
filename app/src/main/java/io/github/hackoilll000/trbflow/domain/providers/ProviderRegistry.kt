package io.github.hackoilll000.trbflow.domain.providers

import io.github.hackoilll000.trbflow.core.security.KeystoreSecretStore
import io.github.hackoilll000.trbflow.data.preferences.AppSettings
import okhttp3.OkHttpClient

class ProviderRegistry(
    private val secretStore: KeystoreSecretStore,
    private val httpClient: OkHttpClient,
    private val localGgufRuntime: LocalGgufRuntime,
    private val ensureLocalModelLoaded: suspend () -> Result<String>,
) {
    @Volatile
    private var currentSettings: AppSettings = AppSettings()

    fun updateSettings(settings: AppSettings) {
        currentSettings = settings
    }

    val providers: List<AIProvider> = listOf(
        LocalOnDeviceProvider(localGgufRuntime, ensureLocalModelLoaded),
        OpenAICompatibleProvider(
            descriptor = ProviderDescriptor(
                id = "openai",
                displayName = "OpenAI",
                subtitle = "GPT-4o / GPT-4.1 via HTTPS",
                defaultEndpoint = "https://api.openai.com/v1",
                defaultModel = "gpt-4o-mini",
                capabilities = ProviderCapabilities(true, true, isOffline = false, requiresApiKey = true),
            ),
            httpClient = httpClient,
            endpointProvider = { currentSettings.openaiBaseUrl },
            apiKeyProvider = { secretStore.getSecret(KeystoreSecretStore.KEY_OPENAI) },
        ),
        AnthropicProvider(
            descriptor = ProviderDescriptor(
                id = "anthropic",
                displayName = "Anthropic Claude",
                subtitle = "Claude Sonnet via HTTPS",
                defaultEndpoint = "https://api.anthropic.com",
                defaultModel = "claude-3-5-sonnet-latest",
                capabilities = ProviderCapabilities(true, true, isOffline = false, requiresApiKey = true),
            ),
            httpClient = httpClient,
            endpointProvider = { currentSettings.anthropicBaseUrl },
            apiKeyProvider = { secretStore.getSecret(KeystoreSecretStore.KEY_ANTHROPIC) },
        ),
        OpenAICompatibleProvider(
            descriptor = ProviderDescriptor(
                id = "openrouter",
                displayName = "OpenRouter",
                subtitle = "Multi-model HTTPS router",
                defaultEndpoint = "https://openrouter.ai/api/v1",
                defaultModel = "openai/gpt-4o-mini",
                capabilities = ProviderCapabilities(true, true, isOffline = false, requiresApiKey = true),
            ),
            httpClient = httpClient,
            endpointProvider = { currentSettings.openrouterBaseUrl },
            apiKeyProvider = { secretStore.getSecret(KeystoreSecretStore.KEY_OPENROUTER) },
        ),
        OpenAICompatibleProvider(
            descriptor = ProviderDescriptor(
                id = "ollama",
                displayName = "Ollama (Local)",
                subtitle = "Localhost / ADB-tunneled Ollama",
                defaultEndpoint = "http://127.0.0.1:11434/v1",
                defaultModel = "qwen2.5:7b",
                capabilities = ProviderCapabilities(true, false, isOffline = true, requiresApiKey = false),
            ),
            httpClient = httpClient,
            endpointProvider = { currentSettings.ollamaEndpointUrl },
            apiKeyProvider = { null },
        ),
        OpenAICompatibleProvider(
            descriptor = ProviderDescriptor(
                id = "lmstudio",
                displayName = "LM Studio",
                subtitle = "Localhost OpenAI-compatible server",
                defaultEndpoint = "http://127.0.0.1:1234/v1",
                defaultModel = "local-model",
                capabilities = ProviderCapabilities(true, false, isOffline = true, requiresApiKey = false),
            ),
            httpClient = httpClient,
            endpointProvider = { currentSettings.lmStudioEndpointUrl },
            apiKeyProvider = { null },
        ),
        OpenAICompatibleProvider(
            descriptor = ProviderDescriptor(
                id = "vllm",
                displayName = "vLLM",
                subtitle = "Self-hosted OpenAI-compatible endpoint",
                defaultEndpoint = "http://127.0.0.1:8000/v1",
                defaultModel = "default",
                capabilities = ProviderCapabilities(true, false, isOffline = true, requiresApiKey = false),
            ),
            httpClient = httpClient,
            endpointProvider = { currentSettings.vllmEndpointUrl },
            apiKeyProvider = { null },
        ),
        OpenAICompatibleProvider(
            descriptor = ProviderDescriptor(
                id = "custom",
                displayName = "Custom OpenAI Endpoint",
                subtitle = "Bring your own HTTPS endpoint",
                defaultEndpoint = "",
                defaultModel = "default",
                capabilities = ProviderCapabilities(true, false, isOffline = false, requiresApiKey = false),
            ),
            httpClient = httpClient,
            endpointProvider = { currentSettings.customEndpointUrl },
            apiKeyProvider = { secretStore.getSecret(KeystoreSecretStore.KEY_CUSTOM) },
        ),
        GeminiFirebaseNoticeProvider(),
    )

    fun getById(id: String): AIProvider =
        providers.firstOrNull { it.descriptor.id == id } ?: providers.first()
}
