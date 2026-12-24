package io.github.hackoilll000.trbflow.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.hackoilll000.trbflow.core.model.ExecutionMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "freefall_settings")

data class AppSettings(
    val onboardingCompleted: Boolean = false,
    val betaDisclaimerAccepted: Boolean = false,
    val subscribedPromptSeen: Boolean = false,
    val remotePolicyUrl: String = "",
    val executionMode: ExecutionMode = ExecutionMode.ASSISTED,
    val selectedProviderId: String = "local_offline",
    val selectedModelName: String = "Qwen 2.5 0.5B Instruct Q4_K_M",
    val openaiBaseUrl: String = "https://api.openai.com/v1",
    val openrouterBaseUrl: String = "https://openrouter.ai/api/v1",
    val anthropicBaseUrl: String = "https://api.anthropic.com",
    val ollamaEndpointUrl: String = "http://127.0.0.1:11434/v1",
    val lmStudioEndpointUrl: String = "http://127.0.0.1:1234/v1",
    val vllmEndpointUrl: String = "http://127.0.0.1:8000/v1",
    val customEndpointUrl: String = "",
    val voiceLanguageTag: String = "en-US",
    val spokenFeedbackEnabled: Boolean = true,
    val captureQualityPercent: Int = 65,
    val captureMaxWidthPx: Int = 720,
    val captureMinIntervalMs: Long = 1000L,
    val localContextLength: Int = 2048,
    val maxStepsPerTask: Int = 18,
    val actionConfirmBeforeSensitives: Boolean = true,
    val floatingOverlayEnabled: Boolean = false,
    val cursorOverlayEnabled: Boolean = true,
    val cursorStyleId: String = "aurora_3d",
    val backgroundVoiceEnabled: Boolean = false,
    val wakeWordEnabled: Boolean = false,
    val customWakeWordsCsv: String = "fire,ops,trb,teddy",
    val activeVoicePackId: String = "",
    val lastLoadedModelId: String = "",
)

class SettingsRepository(private val context: Context) {
    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            onboardingCompleted = p[KEY_ONBOARDING] ?: false,
            betaDisclaimerAccepted = p[KEY_BETA_DISCLAIMER] ?: false,
            subscribedPromptSeen = p[KEY_SUBSCRIBED_PROMPT] ?: false,
            remotePolicyUrl = p[KEY_REMOTE_POLICY_URL] ?: "",
            executionMode = ExecutionMode.fromWire(p[KEY_MODE] ?: ExecutionMode.ASSISTED.wireName),
            selectedProviderId = p[KEY_PROVIDER] ?: "local_offline",
            selectedModelName = p[KEY_MODEL] ?: "Qwen 2.5 0.5B Instruct Q4_K_M",
            openaiBaseUrl = p[KEY_OPENAI_URL] ?: "https://api.openai.com/v1",
            openrouterBaseUrl = p[KEY_OPENROUTER_URL] ?: "https://openrouter.ai/api/v1",
            anthropicBaseUrl = p[KEY_ANTHROPIC_URL] ?: "https://api.anthropic.com",
            ollamaEndpointUrl = p[KEY_OLLAMA_URL] ?: "http://127.0.0.1:11434/v1",
            lmStudioEndpointUrl = p[KEY_LMSTUDIO_URL] ?: "http://127.0.0.1:1234/v1",
            vllmEndpointUrl = p[KEY_VLLM_URL] ?: "http://127.0.0.1:8000/v1",
            customEndpointUrl = p[KEY_CUSTOM_URL] ?: "",
            voiceLanguageTag = p[KEY_VOICE_LANG] ?: "en-US",
            spokenFeedbackEnabled = p[KEY_TTS] ?: true,
            captureQualityPercent = p[KEY_QUALITY] ?: 65,
            captureMaxWidthPx = p[KEY_MAX_WIDTH] ?: 720,
            captureMinIntervalMs = p[KEY_INTERVAL] ?: 1000L,
            localContextLength = p[KEY_CTX] ?: 2048,
            maxStepsPerTask = p[KEY_MAX_STEPS] ?: 18,
            actionConfirmBeforeSensitives = p[KEY_CONFIRM_SENSITIVE] ?: true,
            floatingOverlayEnabled = p[KEY_OVERLAY_ENABLED] ?: false,
            cursorOverlayEnabled = p[KEY_CURSOR_ENABLED] ?: true,
            cursorStyleId = p[KEY_CURSOR_STYLE] ?: "aurora_3d",
            backgroundVoiceEnabled = p[KEY_BG_VOICE] ?: false,
            wakeWordEnabled = p[KEY_WAKE_WORD] ?: false,
            customWakeWordsCsv = p[KEY_CUSTOM_WAKE_WORDS] ?: "fire,ops,trb,teddy",
            activeVoicePackId = p[KEY_VOICE_PACK] ?: "",
            lastLoadedModelId = p[KEY_LAST_MODEL_ID] ?: "",
        )
    }

    suspend fun setOnboardingCompleted(done: Boolean) {
        context.dataStore.edit { it[KEY_ONBOARDING] = done }
    }

    suspend fun setBetaDisclaimerAccepted(accepted: Boolean) {
        context.dataStore.edit { it[KEY_BETA_DISCLAIMER] = accepted }
    }

    suspend fun setSubscribedPromptSeen(seen: Boolean) {
        context.dataStore.edit { it[KEY_SUBSCRIBED_PROMPT] = seen }
    }

    suspend fun setRemotePolicyUrl(url: String) {
        context.dataStore.edit { it[KEY_REMOTE_POLICY_URL] = url.trim() }
    }

    suspend fun setExecutionMode(mode: ExecutionMode) {
        context.dataStore.edit { it[KEY_MODE] = mode.wireName }
    }

    suspend fun setProvider(providerId: String, modelName: String) {
        context.dataStore.edit {
            it[KEY_PROVIDER] = providerId
            it[KEY_MODEL] = modelName
        }
    }

    suspend fun setProviderEndpoint(providerId: String, endpointUrl: String) {
        context.dataStore.edit { prefs ->
            when (providerId) {
                "openai" -> prefs[KEY_OPENAI_URL] = endpointUrl
                "openrouter" -> prefs[KEY_OPENROUTER_URL] = endpointUrl
                "anthropic" -> prefs[KEY_ANTHROPIC_URL] = endpointUrl
                "ollama" -> prefs[KEY_OLLAMA_URL] = endpointUrl
                "lmstudio" -> prefs[KEY_LMSTUDIO_URL] = endpointUrl
                "vllm" -> prefs[KEY_VLLM_URL] = endpointUrl
                "custom" -> prefs[KEY_CUSTOM_URL] = endpointUrl
            }
        }
    }

    suspend fun setVoiceSettings(languageTag: String, ttsEnabled: Boolean) {
        context.dataStore.edit {
            it[KEY_VOICE_LANG] = languageTag
            it[KEY_TTS] = ttsEnabled
        }
    }

    suspend fun setCapturePreferences(quality: Int, maxWidth: Int, intervalMs: Long) {
        context.dataStore.edit {
            it[KEY_QUALITY] = quality.coerceIn(30, 95)
            it[KEY_MAX_WIDTH] = maxWidth.coerceIn(480, 1280)
            it[KEY_INTERVAL] = intervalMs.coerceIn(300L, 5000L)
        }
    }

    suspend fun setSafetyPreferences(contextLength: Int, maxSteps: Int, confirmSensitive: Boolean) {
        context.dataStore.edit {
            it[KEY_CTX] = contextLength.coerceIn(512, 8192)
            it[KEY_MAX_STEPS] = maxSteps.coerceIn(4, 30)
            it[KEY_CONFIRM_SENSITIVE] = confirmSensitive
        }
    }

    suspend fun setFloatingOverlayEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_OVERLAY_ENABLED] = enabled }
    }

    suspend fun setCursorOverlayEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_CURSOR_ENABLED] = enabled }
    }

    suspend fun setCursorStyleId(styleId: String) {
        context.dataStore.edit { it[KEY_CURSOR_STYLE] = styleId }
    }

    suspend fun setBackgroundVoiceEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_BG_VOICE] = enabled }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_WAKE_WORD] = enabled }
    }

    suspend fun setCustomWakeWords(words: List<String>) {
        val clean = words.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
        val csv = if (clean.isEmpty()) "fire,ops,trb,teddy" else clean.joinToString(",")
        context.dataStore.edit { it[KEY_CUSTOM_WAKE_WORDS] = csv }
    }

    suspend fun setActiveVoicePackId(packId: String) {
        context.dataStore.edit { it[KEY_VOICE_PACK] = packId }
    }

    suspend fun setLastLoadedModelId(modelId: String) {
        context.dataStore.edit { it[KEY_LAST_MODEL_ID] = modelId }
    }

    companion object {
        private val KEY_ONBOARDING = booleanPreferencesKey("onboarding_completed")
        private val KEY_BETA_DISCLAIMER = booleanPreferencesKey("beta_disclaimer_accepted")
        private val KEY_SUBSCRIBED_PROMPT = booleanPreferencesKey("subscribed_prompt_seen")
        private val KEY_REMOTE_POLICY_URL = stringPreferencesKey("remote_policy_url")
        private val KEY_MODE = stringPreferencesKey("execution_mode")
        private val KEY_PROVIDER = stringPreferencesKey("selected_provider")
        private val KEY_MODEL = stringPreferencesKey("selected_model")
        private val KEY_OPENAI_URL = stringPreferencesKey("openai_url")
        private val KEY_OPENROUTER_URL = stringPreferencesKey("openrouter_url")
        private val KEY_ANTHROPIC_URL = stringPreferencesKey("anthropic_url")
        private val KEY_OLLAMA_URL = stringPreferencesKey("ollama_url")
        private val KEY_LMSTUDIO_URL = stringPreferencesKey("lmstudio_url")
        private val KEY_VLLM_URL = stringPreferencesKey("vllm_url")
        private val KEY_CUSTOM_URL = stringPreferencesKey("custom_url")
        private val KEY_VOICE_LANG = stringPreferencesKey("voice_lang")
        private val KEY_TTS = booleanPreferencesKey("tts_enabled")
        private val KEY_QUALITY = intPreferencesKey("capture_quality")
        private val KEY_MAX_WIDTH = intPreferencesKey("capture_max_width")
        private val KEY_INTERVAL = longPreferencesKey("capture_interval_ms")
        private val KEY_CTX = intPreferencesKey("local_ctx_len")
        private val KEY_MAX_STEPS = intPreferencesKey("max_steps")
        private val KEY_CONFIRM_SENSITIVE = booleanPreferencesKey("confirm_sensitive")
        private val KEY_OVERLAY_ENABLED = booleanPreferencesKey("floating_overlay_enabled")
        private val KEY_CURSOR_ENABLED = booleanPreferencesKey("cursor_overlay_enabled")
        private val KEY_CURSOR_STYLE = stringPreferencesKey("cursor_style_id")
        private val KEY_BG_VOICE = booleanPreferencesKey("background_voice_enabled")
        private val KEY_WAKE_WORD = booleanPreferencesKey("wake_word_enabled")
        private val KEY_CUSTOM_WAKE_WORDS = stringPreferencesKey("custom_wake_words_csv")
        private val KEY_VOICE_PACK = stringPreferencesKey("active_voice_pack_id")
        private val KEY_LAST_MODEL_ID = stringPreferencesKey("last_loaded_model_id")
    }
}
