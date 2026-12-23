package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.FreefallApplication
import com.example.core.database.DownloadedModelEntity
import com.example.core.database.TaskEntity
import com.example.core.diagnostics.DeviceDiagnostics
import com.example.core.diagnostics.DeviceHardwareSnapshot
import com.example.core.logging.LogEntry
import com.example.core.logging.SanitizedLogger
import com.example.core.model.ExecutionMode
import com.example.core.permissions.PermissionSnapshot
import com.example.core.permissions.PermissionStatusHelper
import com.example.core.security.KeystoreSecretStore
import com.example.data.preferences.AppSettings
import com.example.domain.agent.LiveSessionSnapshot
import com.example.domain.huggingface.DownloadTaskState
import com.example.domain.huggingface.HfCategoryFilter
import com.example.domain.huggingface.HfGgufFile
import com.example.domain.huggingface.HfModelDetail
import com.example.domain.huggingface.HfModelSummary
import com.example.domain.providers.LocalRuntimeState
import com.example.domain.providers.ProviderDescriptor
import com.example.domain.providers.ProviderStatus
import com.example.platform.applications.InstalledAppsHelper
import com.example.platform.applications.LaunchableApp
import com.example.platform.overlay.FloatingOverlayService
import com.example.platform.screen_capture.ScreenCaptureService
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HfBrowserState(
    val query: String = "",
    val category: HfCategoryFilter = HfCategoryFilter.ALL,
    val isLoading: Boolean = false,
    val results: List<HfModelSummary> = emptyList(),
    val error: String? = null,
    val selectedDetail: HfModelDetail? = null,
    val isDetailLoading: Boolean = false,
    val detailError: String? = null,
)

class FreefallViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as FreefallApplication).container
    private val appContext = application.applicationContext

    val settings: StateFlow<AppSettings> = container.settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val session: StateFlow<LiveSessionSnapshot> = container.orchestrator.session

    val tasks: StateFlow<List<TaskEntity>> = container.taskRepository.allTasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val installedModels: StateFlow<List<DownloadedModelEntity>> = container.localModelRepository.models
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloads: StateFlow<Map<String, DownloadTaskState>> = container.modelDownloadManager.downloads
    val localRuntime: StateFlow<LocalRuntimeState> = container.localGgufRuntime.state
    val isListening: StateFlow<Boolean> = container.voiceController.isListening
    val isSpeaking: StateFlow<Boolean> = container.voiceController.isSpeaking
    val partialTranscript: StateFlow<String> = container.voiceController.partialText
    val voiceError: StateFlow<String?> = container.voiceController.lastError
    val logs: StateFlow<List<LogEntry>> = SanitizedLogger.entries
    val isOverlayRunning: StateFlow<Boolean> = FloatingOverlayService.isRunning
    val isCursorVisible: StateFlow<Boolean> = com.example.platform.overlay.AgentCursorOverlay.isVisible
    val cursorTelemetry: StateFlow<com.example.platform.overlay.CursorTelemetry> = com.example.platform.overlay.AgentCursorOverlay.telemetry
    val cursorStylePack: StateFlow<com.example.platform.overlay.CursorStylePack> = com.example.platform.overlay.AgentCursorOverlay.stylePack
    val voicePackStates: StateFlow<Map<String, com.example.domain.voice.VoicePackState>> = container.voiceModelManager.states
    val bgVoiceRunning: StateFlow<Boolean> = com.example.platform.audio.BackgroundVoiceControlService.isRunning
    val bgVoicePaused: StateFlow<Boolean> = com.example.platform.audio.BackgroundVoiceControlService.isPaused
    val bgVoiceTranscript: StateFlow<String> = com.example.platform.audio.BackgroundVoiceControlService.liveTranscript
    val bgVoiceStatus: StateFlow<String> = com.example.platform.audio.BackgroundVoiceControlService.statusText
    val bgVoiceError: StateFlow<String?> = com.example.platform.audio.BackgroundVoiceControlService.lastError
    val isCapturing: StateFlow<Boolean> = ScreenCaptureService.isCapturing
    val capturedFrameCount: StateFlow<Int> = ScreenCaptureService.frameCount
    val remotePolicyState: StateFlow<com.example.domain.remote.RemoteControlUiState> = container.remoteControlManager.state

    val integrityReport: com.example.core.security.IntegrityReport =
        com.example.core.security.AppIntegrityGuard.verify(appContext)

    val performanceProfile: com.example.core.diagnostics.DevicePerformanceProfile =
        com.example.core.diagnostics.DevicePerformanceProfileSelector.detect(appContext)

    private val _isScanningRepo = MutableStateFlow(false)
    val isScanningRepo: StateFlow<Boolean> = _isScanningRepo.asStateFlow()

    private val _repoScanError = MutableStateFlow<String?>(null)
    val repoScanError: StateFlow<String?> = _repoScanError.asStateFlow()

    private val _repoScanResult = MutableStateFlow<com.example.domain.scanner.RepoScanResult?>(null)
    val repoScanResult: StateFlow<com.example.domain.scanner.RepoScanResult?> = _repoScanResult.asStateFlow()

    private val _githubUpdateRepo = MutableStateFlow(
        appContext.getSharedPreferences("freefall_github_update", android.content.Context.MODE_PRIVATE)
            .getString("repo", null)
            ?.takeIf { it.isNotBlank() }
            ?: com.example.domain.remote.GitHubUpdateChecker.DEFAULT_GITHUB_UPDATE_REPO
    )
    val githubUpdateRepo: StateFlow<String> = _githubUpdateRepo.asStateFlow()

    private val _isCheckingGitHubUpdate = MutableStateFlow(false)
    val isCheckingGitHubUpdate: StateFlow<Boolean> = _isCheckingGitHubUpdate.asStateFlow()

    private val _githubUpdateInfo = MutableStateFlow<com.example.domain.remote.GitHubUpdateInfo?>(null)
    val githubUpdateInfo: StateFlow<com.example.domain.remote.GitHubUpdateInfo?> = _githubUpdateInfo.asStateFlow()

    private val _githubUpdateMessage = MutableStateFlow<String?>(null)
    val githubUpdateMessage: StateFlow<String?> = _githubUpdateMessage.asStateFlow()

    private val _dismissedGitHubUpdateTag = MutableStateFlow<String?>(null)
    val dismissedGitHubUpdateTag: StateFlow<String?> = _dismissedGitHubUpdateTag.asStateFlow()

    private val _permissions = MutableStateFlow(PermissionStatusHelper.inspect(appContext))
    val permissions: StateFlow<PermissionSnapshot> = _permissions.asStateFlow()

    private val _hardware = MutableStateFlow(DeviceDiagnostics.captureSnapshot(appContext))
    val hardware: StateFlow<DeviceHardwareSnapshot> = _hardware.asStateFlow()

    private val _providerTestStatus = MutableStateFlow<Map<String, ProviderStatus>>(emptyMap())
    val providerTestStatus: StateFlow<Map<String, ProviderStatus>> = _providerTestStatus.asStateFlow()

    private val _providerTestingId = MutableStateFlow<String?>(null)
    val providerTestingId: StateFlow<String?> = _providerTestingId.asStateFlow()

    private val _secretRefreshTick = MutableStateFlow(0)
    val secretRefreshTick: StateFlow<Int> = _secretRefreshTick.asStateFlow()

    private val _hfState = MutableStateFlow(HfBrowserState())
    val hfState: StateFlow<HfBrowserState> = _hfState.asStateFlow()

    private val _installedApps = MutableStateFlow<List<LaunchableApp>>(emptyList())
    val installedApps: StateFlow<List<LaunchableApp>> = _installedApps.asStateFlow()

    private val _uiBannerMessage = MutableStateFlow<String?>(null)
    val uiBannerMessage: StateFlow<String?> = _uiBannerMessage.asStateFlow()

    private val _hfProbeResult = MutableStateFlow<Pair<Boolean, String>?>(null)
    val hfProbeResult: StateFlow<Pair<Boolean, String>?> = _hfProbeResult.asStateFlow()

    private val _isProbingHf = MutableStateFlow(false)
    val isProbingHf: StateFlow<Boolean> = _isProbingHf.asStateFlow()

    val providerDescriptors: List<ProviderDescriptor> = container.providerRegistry.descriptors

    val searchQuery = MutableStateFlow("")
    val filteredTasks: StateFlow<List<TaskEntity>> = combine(tasks, searchQuery) { list, q ->
        val clean = q.trim().lowercase()
        if (clean.isEmpty()) list
        else list.filter {
            it.prompt.lowercase().contains(clean) ||
                it.completionSummary.orEmpty().lowercase().contains(clean) ||
                it.modelId.lowercase().contains(clean)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        refreshSystemStatus()
        loadInstalledApps()
        viewModelScope.launch(Dispatchers.IO) {
            container.ensureLocalModelLoaded()
        }
        viewModelScope.launch {
            container.settingsRepository.settings.collect { s ->
                com.example.platform.overlay.AgentCursorOverlay.setEnabled(s.agentCursorEnabled)
                com.example.platform.overlay.AgentCursorOverlay.setStylePack(
                    com.example.platform.overlay.CursorStylePack.fromId(s.cursorStylePack)
                )
            }
        }
        restorePersistentServices()
        checkRemotePolicy(showFeedback = false)
        checkGitHubUpdate(silent = true)
    }

    fun restorePersistentServices() {
        val s = settings.value
        if (s.floatingOverlayEnabled &&
            android.provider.Settings.canDrawOverlays(appContext) &&
            !FloatingOverlayService.isRunning.value
        ) {
            FloatingOverlayService.start(appContext)
        }
        if (s.backgroundVoiceEnabled &&
            com.example.platform.audio.BackgroundVoiceControlService.hasMicPermission(appContext) &&
            !com.example.platform.audio.BackgroundVoiceControlService.isRunning.value &&
            container.voiceModelManager.getInstalledModelPath(s.activeVoicePackId) != null
        ) {
            com.example.platform.audio.BackgroundVoiceControlService.start(appContext)
        }
    }

    fun refreshSystemStatus() {
        _permissions.value = PermissionStatusHelper.inspect(appContext)
        _hardware.value = DeviceDiagnostics.captureSnapshot(appContext)
        container.voiceModelManager.refreshInstalledPacks()
    }

    private fun loadInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            _installedApps.value = InstalledAppsHelper.listLaunchableApps(appContext)
        }
    }

    fun clearBanner() {
        _uiBannerMessage.value = null
    }

    fun postBanner(message: String) {
        _uiBannerMessage.value = message
    }

    // --- Onboarding & Settings ---
    fun completeOnboarding() {
        viewModelScope.launch { container.settingsRepository.setOnboardingCompleted(true) }
    }

    fun reopenOnboarding() {
        viewModelScope.launch { container.settingsRepository.setOnboardingCompleted(false) }
    }

    fun setTheme(theme: ThemePreference) {
        viewModelScope.launch { container.settingsRepository.setTheme(theme) }
    }

    fun setExecutionMode(mode: ExecutionMode) {
        viewModelScope.launch { container.settingsRepository.setExecutionMode(mode) }
    }

    fun selectProvider(providerId: String, modelId: String? = null) {
        viewModelScope.launch { container.settingsRepository.setProvider(providerId, modelId) }
    }

    fun updateModels(planner: String, decision: String, vision: String) {
        viewModelScope.launch {
            container.settingsRepository.setPlannerModel(planner)
            container.settingsRepository.setDecisionModel(decision)
            container.settingsRepository.setVisionModel(vision)
        }
    }

    fun updateProviderEndpoint(providerId: String, url: String) {
        viewModelScope.launch {
            when (providerId) {
                "ollama" -> container.settingsRepository.setOllamaEndpoint(url)
                "lmstudio" -> container.settingsRepository.setLmStudioEndpoint(url)
                "vllm" -> container.settingsRepository.setVllmEndpoint(url)
                else -> container.settingsRepository.setCustomEndpoint(url)
            }
        }
    }

    fun updateNetworkSettings(timeoutSec: Int, maxTokens: Int, streaming: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setTimeoutSec(timeoutSec)
            container.settingsRepository.setMaxTokens(maxTokens)
            container.settingsRepository.setStreamingEnabled(streaming)
        }
    }

    fun setRequireConfirmations(required: Boolean) {
        viewModelScope.launch { container.settingsRepository.setRequireConfirmations(required) }
    }

    fun setSendScreenshots(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setSendScreenshotsEnabled(enabled) }
    }

    fun setCaptureTuning(quality: Int, maxWidth: Int, intervalMs: Int) {
        viewModelScope.launch {
            container.settingsRepository.setCaptureQuality(quality)
            container.settingsRepository.setCaptureMaxWidth(maxWidth)
            container.settingsRepository.setCaptureMinIntervalMs(intervalMs)
        }
    }

    fun setLanguages(recogTag: String, planner: String, response: String) {
        viewModelScope.launch { container.settingsRepository.setLanguages(recogTag, planner, response) }
    }

    fun setTts(enabled: Boolean, speed: Float, volume: Float) {
        viewModelScope.launch { container.settingsRepository.setTts(enabled, speed, volume) }
    }

    fun toggleTtsEnabled(enabled: Boolean) {
        val s = settings.value
        setTts(enabled, s.ttsSpeed, s.ttsVolume)
    }

    fun testSpeak() {
        val s = settings.value
        container.voiceController.speak("TRB Flow voice output ready.", s.recognitionLanguageTag, s.ttsSpeed, s.ttsVolume)
    }

    fun setOfflineOnlyMode(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setOfflineOnlyMode(enabled) }
    }

    fun setLocalContextLength(ctx: Int) {
        viewModelScope.launch { container.settingsRepository.setLocalContextLength(ctx) }
    }

    fun toggleExcludedPackage(pkg: String) {
        viewModelScope.launch { container.settingsRepository.toggleExcludedPackage(pkg) }
    }

    fun setSaveTaskHistory(save: Boolean) {
        viewModelScope.launch { container.settingsRepository.setSaveTaskHistory(save) }
    }

    fun setOverlayEnabled(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setFloatingOverlayEnabled(enabled) }
        if (enabled) FloatingOverlayService.start(appContext) else FloatingOverlayService.stop(appContext)
    }

    fun setAgentCursorEnabled(enabled: Boolean) {
        com.example.platform.overlay.AgentCursorOverlay.setEnabled(enabled)
        viewModelScope.launch { container.settingsRepository.setAgentCursorEnabled(enabled) }
    }

    fun setCursorStylePack(styleId: String) {
        val pack = com.example.platform.overlay.CursorStylePack.fromId(styleId)
        com.example.platform.overlay.AgentCursorOverlay.setStylePack(pack)
        viewModelScope.launch { container.settingsRepository.setCursorStylePack(pack.id) }
        postBanner("Cursor style: ${pack.displayName}")
    }

    fun downloadVoicePack(pack: com.example.domain.voice.OfflineVoicePack) {
        container.voiceModelManager.startDownload(pack)
    }

    fun cancelVoicePackDownload(packId: String) {
        container.voiceModelManager.cancelDownload(packId)
    }

    fun deleteVoicePack(packId: String) {
        val ok = container.voiceModelManager.deletePack(packId)
        if (settings.value.activeVoicePackId == packId &&
            container.voiceModelManager.getInstalledModelPath(null) == null
        ) {
            setBackgroundVoiceEnabled(false)
        }
        postBanner(if (ok) "Offline voice pack removed." else "Could not remove voice pack.")
    }

    fun selectVoicePack(packId: String) {
        viewModelScope.launch {
            container.settingsRepository.setActiveVoicePackId(packId)
            if (com.example.platform.audio.BackgroundVoiceControlService.isRunning.value) {
                com.example.platform.audio.BackgroundVoiceControlService.reload(appContext)
            }
        }
    }

    fun setBackgroundVoiceEnabled(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setBackgroundVoiceEnabled(enabled) }
        if (enabled) {
            if (!com.example.platform.audio.BackgroundVoiceControlService.hasMicPermission(appContext)) {
                postBanner("Grant Microphone permission to enable background offline voice.")
                return
            }
            if (container.voiceModelManager.getInstalledModelPath(settings.value.activeVoicePackId) == null) {
                postBanner("Download an Offline Voice Pack first.")
                return
            }
            com.example.platform.audio.BackgroundVoiceControlService.start(appContext)
        } else {
            com.example.platform.audio.BackgroundVoiceControlService.stop(appContext)
        }
    }

    fun toggleBgVoicePause() {
        com.example.platform.audio.BackgroundVoiceControlService.togglePause(appContext)
    }

    fun setRequireWakeWord(required: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setRequireWakeWord(required)
            if (com.example.platform.audio.BackgroundVoiceControlService.isRunning.value) {
                com.example.platform.audio.BackgroundVoiceControlService.reload(appContext)
            }
        }
    }

    fun addWakeWord(rawWord: String) {
        val clean = rawWord.trim().lowercase().replace(",", " ").replace(Regex("""\s+"""), " ").trim()
        if (clean.length < 2) {
            postBanner("Wake word must be at least 2 characters.")
            return
        }
        val updated = com.example.domain.voice.OfflineVoiceModelManager.normalizeWakeWords(
            settings.value.wakeWords + clean
        )
        viewModelScope.launch {
            container.settingsRepository.setWakeWords(updated)
            if (com.example.platform.audio.BackgroundVoiceControlService.isRunning.value) {
                com.example.platform.audio.BackgroundVoiceControlService.reload(appContext)
            }
            postBanner("Added wake word \"$clean\"")
        }
    }

    fun removeWakeWord(word: String) {
        val current = settings.value.wakeWords
        if (current.size <= 1) {
            postBanner("Keep at least 1 wake word or tap Reset.")
            return
        }
        val updated = current.filterNot { it.equals(word, ignoreCase = true) }
        viewModelScope.launch {
            container.settingsRepository.setWakeWords(updated)
            if (com.example.platform.audio.BackgroundVoiceControlService.isRunning.value) {
                com.example.platform.audio.BackgroundVoiceControlService.reload(appContext)
            }
        }
    }

    fun resetDefaultWakeWords() {
        viewModelScope.launch {
            container.settingsRepository.setWakeWords(
                com.example.domain.voice.OfflineVoiceModelManager.DEFAULT_WAKE_WORDS
            )
            if (com.example.platform.audio.BackgroundVoiceControlService.isRunning.value) {
                com.example.platform.audio.BackgroundVoiceControlService.reload(appContext)
            }
            postBanner("Wake words reset to fire, ops, trb, teddy")
        }
    }

    fun previewAgentCursor() {
        com.example.platform.overlay.CursorShowcaseRunner.runYouTubeSubscribeShowcase(
            context = appContext,
            scope = viewModelScope,
            onStatus = { msg -> postBanner(msg) },
            onUnavailable = {
                postBanner("Enable Accessibility or Floating Overlay in Permissions to watch the YouTube cursor test.")
            },
        )
    }

    fun openAccessibilitySettings() {
        runCatching {
            appContext.startActivity(
                android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure {
            postBanner("Open Android Settings → Accessibility → TRB Flow Interaction Engine.")
        }
    }

    // --- Beta Disclaimer & Remote Control ---
    fun acceptBetaTerms() {
        viewModelScope.launch {
            container.settingsRepository.setBetaTermsAcceptedVersion(
                com.example.ui.components.CURRENT_BETA_TERMS_VERSION
            )
        }
    }

    fun checkRemotePolicy(showFeedback: Boolean = false) {
        viewModelScope.launch {
            val result = container.remoteControlManager.refreshPolicy()
            if (showFeedback) {
                result.onSuccess {
                    postBanner(container.remoteControlManager.state.value.lastStatusText)
                }.onFailure {
                    postBanner("Could not reach update server. Keeping offline state.")
                }
            }
        }
    }

    fun saveRemotePolicyEndpoint(url: String) {
        val ok = container.remoteControlManager.setEndpointOverride(url)
        if (!ok) {
            postBanner("Only valid HTTPS URLs are allowed.")
            return
        }
        if (url.isNotBlank()) {
            checkRemotePolicy(showFeedback = true)
        } else {
            postBanner("Remote endpoint cleared.")
        }
    }

    fun dismissUpdateBanner() {
        container.remoteControlManager.dismissOptionalBanner()
    }

    fun openExternalHttpsUrl(url: String) {
        if (!com.example.domain.remote.RemoteControlManager.isSafeHttpsUrl(url)) {
            postBanner("Blocked invalid or non-HTTPS link.")
            return
        }
        runCatching {
            appContext.startActivity(
                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure {
            postBanner("No browser available to open the update link.")
        }
    }

    fun scanRepository(rawUrl: String) {
        if (_isScanningRepo.value) return
        viewModelScope.launch {
            _isScanningRepo.value = true
            _repoScanError.value = null
            val res = container.universalRepoScanner.scanRepository(rawUrl)
            res.onSuccess { _repoScanResult.value = it }
                .onFailure { _repoScanError.value = it.message ?: "Failed to scan repository." }
            _isScanningRepo.value = false
        }
    }

    fun saveGitHubUpdateRepo(repo: String) {
        val clean = repo.trim()
        appContext.getSharedPreferences("freefall_github_update", android.content.Context.MODE_PRIVATE)
            .edit().putString("repo", clean).apply()
        _githubUpdateRepo.value = clean
        postBanner(if (clean.isEmpty()) "GitHub update repo cleared." else "Saved GitHub repo: $clean")
    }

    fun checkGitHubUpdate(repoOverride: String? = null, silent: Boolean = false) {
        val target = (repoOverride ?: _githubUpdateRepo.value).trim()
        if (target.isBlank() || _isCheckingGitHubUpdate.value) return
        viewModelScope.launch {
            _isCheckingGitHubUpdate.value = true
            if (!silent) _githubUpdateMessage.value = null
            val res = container.gitHubUpdateChecker.checkForUpdate(target)
            res.onSuccess { info ->
                _githubUpdateInfo.value = info
                if (info != null || !silent) {
                    _githubUpdateMessage.value = info?.message ?: "You are on the latest version."
                }
            }.onFailure { err ->
                if (!silent) {
                    _githubUpdateMessage.value = "Update check failed: ${err.message}"
                }
            }
            _isCheckingGitHubUpdate.value = false
        }
    }

    fun dismissGitHubUpdatePopup() {
        _dismissedGitHubUpdateTag.value = _githubUpdateInfo.value?.latestTag
    }

    fun shutDownServicesOnTamper() {
        runCatching { com.example.platform.audio.BackgroundVoiceControlService.stop(appContext) }
        runCatching { com.example.platform.overlay.FloatingOverlayService.stop(appContext) }
        runCatching { com.example.platform.screen_capture.ScreenCaptureService.stop(appContext) }
    }

    // --- Secrets ---
    fun saveSecret(keyName: String, value: String) {
        runCatching { container.secretStore.putSecret(keyName, value) }
            .onSuccess {
                _secretRefreshTick.value += 1
                postBanner("Saved encrypted key in Android Keystore.")
            }
            .onFailure { postBanner("Failed to encrypt secret: ${it.message}") }
    }

    fun deleteSecret(keyName: String) {
        container.secretStore.deleteSecret(keyName)
        _secretRefreshTick.value += 1
        postBanner("Key removed.")
    }

    fun clearAllSecrets() {
        container.secretStore.clearAll()
        _secretRefreshTick.value += 1
        postBanner("All stored API keys and tokens deleted.")
    }

    fun maskedSecret(keyName: String): String = container.secretStore.maskedSecret(keyName)
    fun hasSecret(keyName: String): Boolean = container.secretStore.hasSecret(keyName)

    // --- Agent & Voice ---
    fun submitPrompt(prompt: String) {
        container.orchestrator.startTask(prompt, settings.value)
    }

    fun runOfflineSafetyDryRun(prompt: String = "Scroll down and check the page") {
        container.orchestrator.runOfflineSafetyDryRun(prompt, settings.value)
    }

    fun startVoiceInput(onTranscript: (String) -> Unit) {
        val lang = settings.value.recognitionLanguageTag
        container.voiceController.startListening(
            languageTag = lang,
            onFinalResult = { text -> onTranscript(text) },
            onError = { msg -> postBanner(msg) },
        )
    }

    fun stopVoiceInput() {
        container.voiceController.stopListening()
    }

    fun respondConfirmation(approved: Boolean) {
        container.orchestrator.respondToConfirmation(approved)
    }

    fun togglePauseResume() {
        container.orchestrator.togglePauseResume()
    }

    fun emergencyStop() {
        container.orchestrator.emergencyStop()
    }

    // --- Provider testing ---
    fun testProvider(providerId: String) {
        viewModelScope.launch {
            _providerTestingId.value = providerId
            val current = settings.value.copy(selectedProviderId = providerId)
            val provider = container.providerRegistry.providerFor(current)
            val status = withContext(Dispatchers.IO) {
                provider.validateConnection(current.plannerModelId, current.requestTimeoutSec)
            }
            _providerTestStatus.value = _providerTestStatus.value.toMutableMap().apply { put(providerId, status) }
            _providerTestingId.value = null
        }
    }

    // --- Hugging Face Model Store ---
    fun updateHfQuery(query: String) {
        _hfState.value = _hfState.value.copy(query = query)
    }

    fun updateHfCategory(category: HfCategoryFilter) {
        _hfState.value = _hfState.value.copy(category = category)
        searchHuggingFace()
    }

    fun searchHuggingFace() {
        viewModelScope.launch {
            val s = _hfState.value
            _hfState.value = s.copy(isLoading = true, error = null)
            val result = container.huggingFaceClient.searchGgufModels(
                query = s.query,
                category = s.category,
            )
            _hfState.value = result.fold(
                onSuccess = { list -> _hfState.value.copy(isLoading = false, results = list, error = null) },
                onFailure = { e -> _hfState.value.copy(isLoading = false, error = e.message ?: "Failed to query Hugging Face Hub.") },
            )
        }
    }

    fun openHfDetail(summary: HfModelSummary) {
        viewModelScope.launch {
            _hfState.value = _hfState.value.copy(isDetailLoading = true, detailError = null, selectedDetail = null)
            val result = container.huggingFaceClient.fetchModelDetail(summary.repoId)
            _hfState.value = result.fold(
                onSuccess = { detail -> _hfState.value.copy(isDetailLoading = false, selectedDetail = detail) },
                onFailure = { e -> _hfState.value.copy(isDetailLoading = false, detailError = e.message ?: "Could not load model details.") },
            )
        }
    }

    fun dismissHfDetail() {
        _hfState.value = _hfState.value.copy(selectedDetail = null, detailError = null, isDetailLoading = false)
    }

    fun downloadGgufFile(summary: HfModelSummary, file: HfGgufFile) {
        container.modelDownloadManager.startDownload(summary, file)
    }

    fun pauseDownload(id: String) {
        container.modelDownloadManager.pauseDownload(id)
    }

    fun cancelDownload(summary: HfModelSummary, file: HfGgufFile) {
        container.modelDownloadManager.cancelDownload(summary, file)
    }

    fun testHfDownloadConnection() {
        if (_isProbingHf.value) return
        viewModelScope.launch {
            _isProbingHf.value = true
            _hfProbeResult.value = null
            refreshSystemStatus()
            val result = container.huggingFaceClient.probeDownloadConnectivity()
            _hfProbeResult.value = result.fold(
                onSuccess = { msg ->
                    SanitizedLogger.i("HFProbe", msg)
                    true to msg
                },
                onFailure = { e ->
                    val friendly = com.example.domain.huggingface.ModelDownloadManager.describeDownloadError(e)
                    SanitizedLogger.e("HFProbe", "Connectivity test failed: $friendly", e)
                    false to friendly
                },
            )
            _isProbingHf.value = false
        }
    }

    fun loadLocalModel(model: DownloadedModelEntity) {
        viewModelScope.launch {
            val hw = DeviceDiagnostics.captureSnapshot(appContext)
            _hardware.value = hw
            container.activateLocalModel(model).fold(
                onSuccess = { msg -> postBanner(msg) },
                onFailure = { e -> postBanner(e.message ?: "Could not load offline model.") },
            )
        }
    }

    fun retryLoadOfflineModel() {
        viewModelScope.launch(Dispatchers.IO) {
            container.ensureLocalModelLoaded().fold(
                onSuccess = { msg -> postBanner(msg) },
                onFailure = { e -> postBanner(e.message ?: "Could not load offline model.") },
            )
        }
    }

    fun quickTestOfflineAi() {
        val current = settings.value.copy(selectedProviderId = "local_offline")
        container.orchestrator.startTask("Say hello in one short sentence.", current)
    }

    fun unloadLocalModel() {
        viewModelScope.launch {
            container.localGgufRuntime.unloadModel()
            container.localModelRepository.setLoadedModel(null)
            postBanner("Offline model unloaded; memory freed.")
        }
    }

    fun deleteLocalModel(model: DownloadedModelEntity) {
        viewModelScope.launch {
            if (localRuntime.value.loadedModelId == model.id) {
                container.localGgufRuntime.unloadModel()
            }
            val ok = container.localModelRepository.delete(model)
            refreshSystemStatus()
            postBanner(if (ok) "Deleted ${model.fileName}" else "Removed DB entry; file could not be deleted.")
        }
    }

    // --- History & Logs ---
    fun deleteTask(id: String) {
        viewModelScope.launch { container.taskRepository.deleteTask(id) }
    }

    fun clearAllTasks() {
        viewModelScope.launch {
            container.taskRepository.clearAll()
            postBanner("Task history cleared.")
        }
    }

    fun exportTasksText(): String = container.taskRepository.exportSanitizedLog(tasks.value)
    fun exportDiagnosticLogs(): String = SanitizedLogger.exportSanitizedText()
    fun clearDiagnosticLogs() = SanitizedLogger.clear()

    fun stopScreenCapture() {
        ScreenCaptureService.stop(appContext)
        refreshSystemStatus()
    }

    override fun onCleared() {
        super.onCleared()
        container.voiceController.release()
    }
}
