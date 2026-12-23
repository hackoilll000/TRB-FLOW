package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.ExecutionMode
import com.example.domain.voice.OfflineVoiceModelManager
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.freefallDataStore: DataStore<Preferences> by preferencesDataStore(name = "freefall_settings")

data class AppSettings(
    val onboardingCompleted: Boolean = false,
    val themePreference: ThemePreference = ThemePreference.DARK,
    val executionMode: ExecutionMode = ExecutionMode.ASSISTED,
    val selectedProviderId: String = "local_offline",
    val plannerModelId: String = "on-device-gguf",
    val decisionModelId: String = "heuristic-local",
    val visionModelId: String = "on-device-gguf",
    val lastLoadedModelId: String = "",
    val customEndpointUrl: String = "",
    val ollamaEndpointUrl: String = "http://192.168.1.100:11434/v1",
    val lmStudioEndpointUrl: String = "http://192.168.1.100:1234/v1",
    val vllmEndpointUrl: String = "http://192.168.1.100:8000/v1",
    val requestTimeoutSec: Int = 30,
    val maxTokens: Int = 1024,
    val streamingEnabled: Boolean = true,
    val requireConfirmations: Boolean = true,
    val sendScreenshotsEnabled: Boolean = false,
    val captureQualityPercent: Int = 65,
    val captureMaxWidthPx: Int = 720,
    val captureMinIntervalMs: Int = 1200,
    val recognitionLanguageTag: String = "en-US",
    val plannerLanguage: String = "English",
    val responseLanguage: String = "English",
    val ttsEnabled: Boolean = false,
    val ttsSpeed: Float = 1.0f,
    val ttsVolume: Float = 1.0f,
    val floatingOverlayEnabled: Boolean = false,
    val agentCursorEnabled: Boolean = true,
    val cursorStylePack: String = "aurora_3d",
    val backgroundVoiceEnabled: Boolean = false,
    val activeVoicePackId: String = "en_in",
    val requireWakeWord: Boolean = false,
    val wakeWords: List<String> = OfflineVoiceModelManager.DEFAULT_WAKE_WORDS,
    val offlineOnlyMode: Boolean = false,
    val localContextLength: Int = 2048,
    val excludedPackages: Set<String> = emptySet(),
    val saveTaskHistory: Boolean = true,
    val betaTermsAcceptedVersion: Int = 0,
)

class SettingsRepository(private val context: Context) {

    val settings: Flow<AppSettings> = context.freefallDataStore.data.map { p ->
        AppSettings(
            onboardingCompleted = p[KEY_ONBOARDING_DONE] ?: false,
            themePreference = runCatching { ThemePreference.valueOf(p[KEY_THEME] ?: ThemePreference.DARK.name) }
                .getOrDefault(ThemePreference.DARK),
            executionMode = runCatching { ExecutionMode.valueOf(p[KEY_EXEC_MODE] ?: ExecutionMode.ASSISTED.name) }
                .getOrDefault(ExecutionMode.ASSISTED),
            selectedProviderId = p[KEY_PROVIDER_ID] ?: "local_offline",
            plannerModelId = p[KEY_PLANNER_MODEL] ?: "on-device-gguf",
            decisionModelId = p[KEY_DECISION_MODEL] ?: "heuristic-local",
            visionModelId = p[KEY_VISION_MODEL] ?: "on-device-gguf",
            lastLoadedModelId = p[KEY_LAST_LOADED_MODEL] ?: "",
            customEndpointUrl = p[KEY_CUSTOM_URL] ?: "",
            ollamaEndpointUrl = p[KEY_OLLAMA_URL] ?: "http://192.168.1.100:11434/v1",
            lmStudioEndpointUrl = p[KEY_LMSTUDIO_URL] ?: "http://192.168.1.100:1234/v1",
            vllmEndpointUrl = p[KEY_VLLM_URL] ?: "http://192.168.1.100:8000/v1",
            requestTimeoutSec = (p[KEY_TIMEOUT_SEC] ?: 30).coerceIn(10, 120),
            maxTokens = (p[KEY_MAX_TOKENS] ?: 1024).coerceIn(128, 8192),
            streamingEnabled = p[KEY_STREAMING] ?: true,
            requireConfirmations = p[KEY_REQUIRE_CONFIRM] ?: true,
            sendScreenshotsEnabled = p[KEY_SEND_SCREENSHOTS] ?: false,
            captureQualityPercent = (p[KEY_CAPTURE_QUALITY] ?: 65).coerceIn(25, 95),
            captureMaxWidthPx = (p[KEY_CAPTURE_MAX_WIDTH] ?: 720).coerceIn(360, 1280),
            captureMinIntervalMs = (p[KEY_CAPTURE_INTERVAL] ?: 1200).coerceIn(500, 10_000),
            recognitionLanguageTag = p[KEY_RECOG_LANG] ?: "en-US",
            plannerLanguage = p[KEY_PLANNER_LANG] ?: "English",
            responseLanguage = p[KEY_RESPONSE_LANG] ?: "English",
            ttsEnabled = p[KEY_TTS_ENABLED] ?: false,
            ttsSpeed = (p[KEY_TTS_SPEED] ?: 1.0f).coerceIn(0.6f, 2.0f),
            ttsVolume = (p[KEY_TTS_VOLUME] ?: 1.0f).coerceIn(0.1f, 1.0f),
            floatingOverlayEnabled = p[KEY_OVERLAY_ENABLED] ?: false,
            agentCursorEnabled = p[KEY_AGENT_CURSOR_ENABLED] ?: true,
            cursorStylePack = p[KEY_CURSOR_STYLE] ?: "aurora_3d",
            backgroundVoiceEnabled = p[KEY_BG_VOICE_ENABLED] ?: false,
            activeVoicePackId = p[KEY_VOICE_PACK_ID] ?: "en_in",
            requireWakeWord = p[KEY_REQUIRE_WAKE_WORD] ?: false,
            wakeWords = p[KEY_WAKE_WORDS]
                ?.split(',')
                ?.let { OfflineVoiceModelManager.normalizeWakeWords(it) }
                ?.takeIf { it.isNotEmpty() }
                ?: OfflineVoiceModelManager.DEFAULT_WAKE_WORDS,
            offlineOnlyMode = p[KEY_OFFLINE_ONLY] ?: false,
            localContextLength = (p[KEY_LOCAL_CTX] ?: 2048).coerceIn(512, 8192),
            excludedPackages = p[KEY_EXCLUDED_PKGS] ?: emptySet(),
            saveTaskHistory = p[KEY_SAVE_HISTORY] ?: true,
            betaTermsAcceptedVersion = p[KEY_BETA_TERMS_VERSION] ?: 0,
        )
    }

    suspend fun setOnboardingCompleted(done: Boolean) = edit { it[KEY_ONBOARDING_DONE] = done }
    suspend fun setTheme(theme: ThemePreference) = edit { it[KEY_THEME] = theme.name }
    suspend fun setExecutionMode(mode: ExecutionMode) = edit { it[KEY_EXEC_MODE] = mode.name }
    suspend fun setProvider(providerId: String, modelId: String? = null) = edit {
        it[KEY_PROVIDER_ID] = providerId
        if (!modelId.isNullOrBlank()) it[KEY_PLANNER_MODEL] = modelId
    }
    suspend fun setPlannerModel(modelId: String) = edit { it[KEY_PLANNER_MODEL] = modelId.trim() }
    suspend fun setDecisionModel(modelId: String) = edit { it[KEY_DECISION_MODEL] = modelId.trim() }
    suspend fun setVisionModel(modelId: String) = edit { it[KEY_VISION_MODEL] = modelId.trim() }
    suspend fun setCustomEndpoint(url: String) = edit { it[KEY_CUSTOM_URL] = url.trim() }
    suspend fun setOllamaEndpoint(url: String) = edit { it[KEY_OLLAMA_URL] = url.trim() }
    suspend fun setLmStudioEndpoint(url: String) = edit { it[KEY_LMSTUDIO_URL] = url.trim() }
    suspend fun setVllmEndpoint(url: String) = edit { it[KEY_VLLM_URL] = url.trim() }
    suspend fun setTimeoutSec(sec: Int) = edit { it[KEY_TIMEOUT_SEC] = sec.coerceIn(10, 120) }
    suspend fun setMaxTokens(tokens: Int) = edit { it[KEY_MAX_TOKENS] = tokens.coerceIn(128, 8192) }
    suspend fun setStreamingEnabled(enabled: Boolean) = edit { it[KEY_STREAMING] = enabled }
    suspend fun setRequireConfirmations(required: Boolean) = edit { it[KEY_REQUIRE_CONFIRM] = required }
    suspend fun setSendScreenshotsEnabled(enabled: Boolean) = edit { it[KEY_SEND_SCREENSHOTS] = enabled }
    suspend fun setCaptureQuality(percent: Int) = edit { it[KEY_CAPTURE_QUALITY] = percent.coerceIn(25, 95) }
    suspend fun setCaptureMaxWidth(px: Int) = edit { it[KEY_CAPTURE_MAX_WIDTH] = px.coerceIn(360, 1280) }
    suspend fun setCaptureMinIntervalMs(ms: Int) = edit { it[KEY_CAPTURE_INTERVAL] = ms.coerceIn(500, 10_000) }
    suspend fun setLanguages(recogTag: String, planner: String, response: String) = edit {
        it[KEY_RECOG_LANG] = recogTag
        it[KEY_PLANNER_LANG] = planner
        it[KEY_RESPONSE_LANG] = response
    }
    suspend fun setTts(enabled: Boolean, speed: Float, volume: Float) = edit {
        it[KEY_TTS_ENABLED] = enabled
        it[KEY_TTS_SPEED] = speed.coerceIn(0.6f, 2.0f)
        it[KEY_TTS_VOLUME] = volume.coerceIn(0.1f, 1.0f)
    }
    suspend fun setFloatingOverlayEnabled(enabled: Boolean) = edit { it[KEY_OVERLAY_ENABLED] = enabled }
    suspend fun setAgentCursorEnabled(enabled: Boolean) = edit { it[KEY_AGENT_CURSOR_ENABLED] = enabled }
    suspend fun setCursorStylePack(styleId: String) = edit { it[KEY_CURSOR_STYLE] = styleId }
    suspend fun setBackgroundVoiceEnabled(enabled: Boolean) = edit { it[KEY_BG_VOICE_ENABLED] = enabled }
    suspend fun setActiveVoicePackId(packId: String) = edit { it[KEY_VOICE_PACK_ID] = packId }
    suspend fun setRequireWakeWord(required: Boolean) = edit { it[KEY_REQUIRE_WAKE_WORD] = required }
    suspend fun setWakeWords(words: List<String>) = edit {
        val clean = OfflineVoiceModelManager.normalizeWakeWords(words)
            .ifEmpty { OfflineVoiceModelManager.DEFAULT_WAKE_WORDS }
        it[KEY_WAKE_WORDS] = clean.joinToString(",")
    }
    suspend fun setOfflineOnlyMode(enabled: Boolean) = edit { it[KEY_OFFLINE_ONLY] = enabled }
    suspend fun setLocalContextLength(ctx: Int) = edit { it[KEY_LOCAL_CTX] = ctx.coerceIn(512, 8192) }
    suspend fun toggleExcludedPackage(pkg: String) = edit { prefs ->
        val current = prefs[KEY_EXCLUDED_PKGS]?.toMutableSet() ?: mutableSetOf()
        if (!current.add(pkg)) current.remove(pkg)
        prefs[KEY_EXCLUDED_PKGS] = current
    }
    suspend fun setSaveTaskHistory(save: Boolean) = edit { it[KEY_SAVE_HISTORY] = save }
    suspend fun setLastLoadedModelId(modelId: String) = edit { it[KEY_LAST_LOADED_MODEL] = modelId }
    suspend fun setBetaTermsAcceptedVersion(version: Int) = edit { it[KEY_BETA_TERMS_VERSION] = version }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.freefallDataStore.edit(block)
    }

    companion object {
        private val KEY_ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        private val KEY_THEME = stringPreferencesKey("theme_pref")
        private val KEY_EXEC_MODE = stringPreferencesKey("exec_mode")
        private val KEY_PROVIDER_ID = stringPreferencesKey("provider_id")
        private val KEY_PLANNER_MODEL = stringPreferencesKey("planner_model")
        private val KEY_DECISION_MODEL = stringPreferencesKey("decision_model")
        private val KEY_VISION_MODEL = stringPreferencesKey("vision_model")
        private val KEY_CUSTOM_URL = stringPreferencesKey("custom_url")
        private val KEY_OLLAMA_URL = stringPreferencesKey("ollama_url")
        private val KEY_LMSTUDIO_URL = stringPreferencesKey("lmstudio_url")
        private val KEY_VLLM_URL = stringPreferencesKey("vllm_url")
        private val KEY_TIMEOUT_SEC = intPreferencesKey("timeout_sec")
        private val KEY_MAX_TOKENS = intPreferencesKey("max_tokens")
        private val KEY_STREAMING = booleanPreferencesKey("streaming_enabled")
        private val KEY_REQUIRE_CONFIRM = booleanPreferencesKey("require_confirm")
        private val KEY_SEND_SCREENSHOTS = booleanPreferencesKey("send_screenshots")
        private val KEY_CAPTURE_QUALITY = intPreferencesKey("capture_quality")
        private val KEY_CAPTURE_MAX_WIDTH = intPreferencesKey("capture_max_width")
        private val KEY_CAPTURE_INTERVAL = intPreferencesKey("capture_interval")
        private val KEY_RECOG_LANG = stringPreferencesKey("recog_lang")
        private val KEY_PLANNER_LANG = stringPreferencesKey("planner_lang")
        private val KEY_RESPONSE_LANG = stringPreferencesKey("response_lang")
        private val KEY_TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        private val KEY_TTS_SPEED = floatPreferencesKey("tts_speed")
        private val KEY_TTS_VOLUME = floatPreferencesKey("tts_volume")
        private val KEY_OVERLAY_ENABLED = booleanPreferencesKey("overlay_enabled")
        private val KEY_AGENT_CURSOR_ENABLED = booleanPreferencesKey("agent_cursor_enabled")
        private val KEY_CURSOR_STYLE = stringPreferencesKey("cursor_style_pack")
        private val KEY_BG_VOICE_ENABLED = booleanPreferencesKey("bg_voice_enabled")
        private val KEY_VOICE_PACK_ID = stringPreferencesKey("active_voice_pack_id")
        private val KEY_REQUIRE_WAKE_WORD = booleanPreferencesKey("require_wake_word")
        private val KEY_WAKE_WORDS = stringPreferencesKey("wake_words_csv")
        private val KEY_OFFLINE_ONLY = booleanPreferencesKey("offline_only")
        private val KEY_LOCAL_CTX = intPreferencesKey("local_ctx")
        private val KEY_EXCLUDED_PKGS = stringSetPreferencesKey("excluded_pkgs")
        private val KEY_SAVE_HISTORY = booleanPreferencesKey("save_history")
        private val KEY_LAST_LOADED_MODEL = stringPreferencesKey("last_loaded_model_id")
        private val KEY_BETA_TERMS_VERSION = intPreferencesKey("beta_terms_accepted_version")
    }
}
