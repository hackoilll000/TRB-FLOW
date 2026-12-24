package io.github.hackoilll000.trbflow.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.hackoilll000.trbflow.TrbFlowApplication
import io.github.hackoilll000.trbflow.core.database.DownloadedModelEntity
import io.github.hackoilll000.trbflow.core.database.TaskEntity
import io.github.hackoilll000.trbflow.core.diagnostics.DeviceDiagnostics
import io.github.hackoilll000.trbflow.core.diagnostics.DeviceHardwareSnapshot
import io.github.hackoilll000.trbflow.core.model.ExecutionMode
import io.github.hackoilll000.trbflow.core.permissions.PermissionSnapshot
import io.github.hackoilll000.trbflow.core.permissions.PermissionStatusHelper
import io.github.hackoilll000.trbflow.core.security.KeystoreSecretStore
import io.github.hackoilll000.trbflow.data.preferences.AppSettings
import io.github.hackoilll000.trbflow.domain.agent.AgentSessionUiState
import io.github.hackoilll000.trbflow.domain.huggingface.HuggingFaceGgufFile
import io.github.hackoilll000.trbflow.domain.huggingface.HuggingFaceModelSummary
import io.github.hackoilll000.trbflow.domain.huggingface.ModelDownloadUiState
import io.github.hackoilll000.trbflow.domain.huggingface.RecommendedModelSpec
import io.github.hackoilll000.trbflow.domain.providers.LocalRuntimeState
import io.github.hackoilll000.trbflow.domain.remote.AppUpdateInfo
import io.github.hackoilll000.trbflow.domain.remote.RemotePolicyState
import io.github.hackoilll000.trbflow.domain.scanner.RepoScanResult
import io.github.hackoilll000.trbflow.domain.voice.OfflineVoiceModelManager
import io.github.hackoilll000.trbflow.domain.voice.OfflineVoicePackSpec
import io.github.hackoilll000.trbflow.domain.voice.OfflineVoicePackState
import io.github.hackoilll000.trbflow.platform.audio.BackgroundVoiceControlService
import io.github.hackoilll000.trbflow.platform.audio.VoiceUiState
import io.github.hackoilll000.trbflow.platform.download.ModelDownloadService
import io.github.hackoilll000.trbflow.platform.overlay.FloatingOverlayService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FreefallViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as TrbFlowApplication

    val integrityStatus = app.integrityStatus
    val providers = app.providerRegistry.providers
    val recommendedModels = app.modelDownloadManager.recommendedModels
    val availableVoicePacks = app.voiceModelManager.availablePacks

    val settings: StateFlow<AppSettings> = app.settingsRepository.settings.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        AppSettings(),
    )

    val sessionState: StateFlow<AgentSessionUiState> = app.orchestrator.uiState
    val voiceState: StateFlow<VoiceUiState> = app.voiceController.state
    val voicePackState: StateFlow<OfflineVoicePackState> = app.voiceModelManager.state
    val downloadState: StateFlow<ModelDownloadUiState> = app.modelDownloadManager.downloadState
    val localRuntimeState: StateFlow<LocalRuntimeState> = app.localGgufRuntime.state
    val downloadedModels: StateFlow<List<DownloadedModelEntity>> = app.localModelRepository.models.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        emptyList(),
    )
    val taskHistory: StateFlow<List<TaskEntity>> = app.taskRepository.tasks.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        emptyList(),
    )
    val updateInfo: StateFlow<AppUpdateInfo> = app.gitHubUpdateChecker.updateState
    val remotePolicy: StateFlow<RemotePolicyState> = app.remoteControlManager.policyState

    private val _hardwareSnapshot = MutableStateFlow(DeviceDiagnostics.captureSnapshot(app))
    val hardwareSnapshot: StateFlow<DeviceHardwareSnapshot> = _hardwareSnapshot.asStateFlow()

    private val _permissionSnapshot = MutableStateFlow(PermissionStatusHelper.inspect(app))
    val permissionSnapshot: StateFlow<PermissionSnapshot> = _permissionSnapshot.asStateFlow()

    private val _hfSearchResults = MutableStateFlow<List<HuggingFaceModelSummary>>(emptyList())
    val hfSearchResults: StateFlow<List<HuggingFaceModelSummary>> = _hfSearchResults.asStateFlow()

    private val _hfSelectedRepoFiles = MutableStateFlow<List<HuggingFaceGgufFile>>(emptyList())
    val hfSelectedRepoFiles: StateFlow<List<HuggingFaceGgufFile>> = _hfSelectedRepoFiles.asStateFlow()

    private val _hfBusyMessage = MutableStateFlow("")
    val hfBusyMessage: StateFlow<String> = _hfBusyMessage.asStateFlow()

    private val _repoScanResult = MutableStateFlow<RepoScanResult?>(null)
    val repoScanResult: StateFlow<RepoScanResult?> = _repoScanResult.asStateFlow()

    private val _repoScanError = MutableStateFlow<String?>(null)
    val repoScanError: StateFlow<String?> = _repoScanError.asStateFlow()

    private val _repoScanLoading = MutableStateFlow(false)
    val repoScanLoading: StateFlow<Boolean> = _repoScanLoading.asStateFlow()

    private val _cursorTestStatus = MutableStateFlow("")
    val cursorTestStatus: StateFlow<String> = _cursorTestStatus.asStateFlow()

    init {
        app.voiceModelManager.refreshInstalledPacks()
        viewModelScope.launch {
            settings.collectLatest { st ->
                app.providerRegistry.updateSettings(st)
                app.cursorOverlay.setStyleId(st.cursorStyleId)
                app.voiceModelManager.refreshInstalledPacks(st.activeVoicePackId)
                configureVoiceController(st)
                if (st.remotePolicyUrl.isNotBlank()) {
                    app.remoteControlManager.refreshRemotePolicy(st.remotePolicyUrl)
                }
            }
        }
        viewModelScope.launch {
            app.gitHubUpdateChecker.checkForUpdates()
        }
    }

    private fun configureVoiceController(st: AppSettings) {
        app.voiceController.configure(
            wakeWordsList = OfflineVoiceModelManager.parseWakeWords(st.customWakeWordsCsv),
            requireWakeWord = st.wakeWordEnabled,
            voiceLanguageTag = st.voiceLanguageTag,
            onHudMessage = { hud -> app.cursorOverlay.showLiveHud(hud) },
            onCommand = { spokenCmd ->
                app.orchestrator.submitGoal(spokenCmd, settings.value)
            },
        )
    }

    fun refreshDiagnostics() {
        _hardwareSnapshot.value = DeviceDiagnostics.captureSnapshot(app)
        _permissionSnapshot.value = PermissionStatusHelper.inspect(app)
    }

    fun submitGoal(goal: String) {
        app.orchestrator.submitGoal(goal, settings.value)
    }

    fun toggleVoiceListening() {
        if (voiceState.value.isListening) {
            app.voiceController.stopListening()
        } else {
            val st = settings.value
            configureVoiceController(st)
            app.voiceController.startListening(
                preferredPackId = st.activeVoicePackId,
                continuous = false,
            )
        }
    }

    fun toggleBackgroundVoice(enabled: Boolean) {
        viewModelScope.launch {
            val snap = PermissionStatusHelper.inspect(app)
            if (enabled && !snap.microphoneGranted) {
                app.settingsRepository.setBackgroundVoiceEnabled(false)
                BackgroundVoiceControlService.stop(app)
                refreshDiagnostics()
                return@launch
            }
            app.settingsRepository.setBackgroundVoiceEnabled(enabled)
            if (enabled) BackgroundVoiceControlService.start(app) else BackgroundVoiceControlService.stop(app)
            refreshDiagnostics()
        }
    }

    fun toggleFloatingOverlay(enabled: Boolean) {
        viewModelScope.launch {
            val snap = PermissionStatusHelper.inspect(app)
            if (enabled && !snap.overlayGranted) {
                app.settingsRepository.setFloatingOverlayEnabled(false)
                FloatingOverlayService.stop(app)
                refreshDiagnostics()
                return@launch
            }
            app.settingsRepository.setFloatingOverlayEnabled(enabled)
            if (enabled) FloatingOverlayService.start(app) else FloatingOverlayService.stop(app)
            refreshDiagnostics()
        }
    }

    fun confirmAction(approved: Boolean) = app.orchestrator.confirmPending(approved)
    fun togglePause() = app.orchestrator.togglePause()
    fun emergencyStop() = app.orchestrator.emergencyStop()

    fun runCursorSelfTest() {
        viewModelScope.launch {
            _cursorTestStatus.value = "Running live 3D cursor self-test…"
            _cursorTestStatus.value = app.cursorShowcaseRunner.runInteractiveTest()
        }
    }

    fun setExecutionMode(mode: ExecutionMode) {
        viewModelScope.launch { app.settingsRepository.setExecutionMode(mode) }
    }

    fun setProvider(providerId: String, modelName: String) {
        viewModelScope.launch { app.settingsRepository.setProvider(providerId, modelName) }
    }

    fun setProviderEndpoint(providerId: String, url: String) {
        viewModelScope.launch { app.settingsRepository.setProviderEndpoint(providerId, url) }
    }

    fun saveApiKey(providerId: String, apiKey: String) {
        val keyId = providerKeyId(providerId) ?: return
        app.secretStore.saveSecret(keyId, apiKey)
    }

    fun hasApiKey(providerId: String): Boolean {
        val keyId = providerKeyId(providerId) ?: return false
        return app.secretStore.hasSecret(keyId)
    }

    private fun providerKeyId(providerId: String): String? = when (providerId) {
        "openai" -> KeystoreSecretStore.KEY_OPENAI
        "anthropic" -> KeystoreSecretStore.KEY_ANTHROPIC
        "openrouter" -> KeystoreSecretStore.KEY_OPENROUTER
        "custom" -> KeystoreSecretStore.KEY_CUSTOM
        "huggingface" -> KeystoreSecretStore.KEY_HUGGINGFACE
        else -> null
    }

    fun setVoiceSettings(languageTag: String, ttsEnabled: Boolean) {
        viewModelScope.launch { app.settingsRepository.setVoiceSettings(languageTag, ttsEnabled) }
    }

    fun setWakeWordConfig(enabled: Boolean, customWordsCsv: String) {
        viewModelScope.launch {
            app.settingsRepository.setWakeWordEnabled(enabled)
            app.settingsRepository.setCustomWakeWords(OfflineVoiceModelManager.parseWakeWords(customWordsCsv))
        }
    }

    fun setCursorStyle(styleId: String) {
        viewModelScope.launch { app.settingsRepository.setCursorStyleId(styleId) }
    }

    fun setCapturePreferences(quality: Int, maxWidth: Int, intervalMs: Long) {
        viewModelScope.launch { app.settingsRepository.setCapturePreferences(quality, maxWidth, intervalMs) }
    }

    fun setSafetyPreferences(contextLen: Int, maxSteps: Int, confirmSensitive: Boolean) {
        viewModelScope.launch { app.settingsRepository.setSafetyPreferences(contextLen, maxSteps, confirmSensitive) }
    }

    fun completeOnboarding() {
        viewModelScope.launch { app.settingsRepository.setOnboardingCompleted(true) }
    }

    fun acceptBetaDisclaimer() {
        viewModelScope.launch { app.settingsRepository.setBetaDisclaimerAccepted(true) }
    }

    fun markSubscribePromptSeen() {
        viewModelScope.launch { app.settingsRepository.setSubscribedPromptSeen(true) }
    }

    fun downloadVoicePack(spec: OfflineVoicePackSpec) {
        viewModelScope.launch {
            ModelDownloadService.updateNotification(app, spec.title, 0)
            try {
                val res = app.voiceModelManager.downloadAndInstallPack(spec)
                if (res.isSuccess) {
                    app.settingsRepository.setActiveVoicePackId(spec.id)
                }
            } finally {
                ModelDownloadService.stop(app)
            }
        }
    }

    fun selectVoicePack(packId: String) {
        viewModelScope.launch {
            app.settingsRepository.setActiveVoicePackId(packId)
            app.voiceModelManager.refreshInstalledPacks(packId)
        }
    }

    fun deleteVoicePack(packId: String) {
        viewModelScope.launch { app.voiceModelManager.deletePack(packId) }
    }

    fun searchHuggingFace(query: String) {
        viewModelScope.launch {
            _hfBusyMessage.value = "Searching Hugging Face GGUF hub…"
            app.hfApiClient.searchGgufRepos(query).fold(
                onSuccess = { list ->
                    _hfSearchResults.value = list
                    _hfBusyMessage.value = "Found ${list.size} GGUF repository(s)"
                },
                onFailure = { err ->
                    _hfBusyMessage.value = err.message ?: "Hugging Face search failed"
                },
            )
        }
    }

    fun inspectHfRepo(repoId: String) {
        viewModelScope.launch {
            _hfBusyMessage.value = "Inspecting $repoId…"
            app.hfApiClient.listRepoGgufFiles(repoId).fold(
                onSuccess = { files ->
                    _hfSelectedRepoFiles.value = files
                    _hfBusyMessage.value = "${files.size} GGUF file(s) in $repoId"
                },
                onFailure = { err ->
                    _hfBusyMessage.value = err.message ?: "Unable to list repo files"
                },
            )
        }
    }

    fun downloadRecommendedModel(spec: RecommendedModelSpec) {
        viewModelScope.launch {
            ModelDownloadService.updateNotification(app, spec.fileName, 0)
            try {
                val res = app.modelDownloadManager.downloadModel(
                    repoId = spec.repoId,
                    fileName = spec.fileName,
                    downloadUrl = spec.downloadUrl,
                    quantization = spec.quantization,
                    expectedSha256 = "",
                    hardware = _hardwareSnapshot.value,
                )
                res.onSuccess { loadDownloadedModel(it) }
            } finally {
                ModelDownloadService.stop(app)
            }
        }
    }

    fun downloadHfFile(file: HuggingFaceGgufFile) {
        viewModelScope.launch {
            ModelDownloadService.updateNotification(app, file.fileName, 0)
            try {
                val res = app.modelDownloadManager.downloadModel(
                    repoId = file.repoId,
                    fileName = file.fileName,
                    downloadUrl = file.downloadUrl,
                    quantization = file.quantization,
                    expectedSha256 = file.sha256,
                    hardware = _hardwareSnapshot.value,
                )
                res.onSuccess { loadDownloadedModel(it) }
            } finally {
                ModelDownloadService.stop(app)
            }
        }
    }

    fun loadDownloadedModel(entity: DownloadedModelEntity) {
        viewModelScope.launch {
            val res = app.localGgufRuntime.loadModel(entity, _hardwareSnapshot.value, settings.value.localContextLength)
            if (res.isSuccess) {
                app.localModelRepository.setLoadedModel(entity.id)
                app.settingsRepository.setLastLoadedModelId(entity.id)
                app.settingsRepository.setProvider("local_offline", entity.fileName)
            }
        }
    }

    fun unloadLocalModel() {
        viewModelScope.launch {
            app.localGgufRuntime.unload()
            app.localModelRepository.clearLoaded()
        }
    }

    fun deleteDownloadedModel(entity: DownloadedModelEntity) {
        viewModelScope.launch {
            if (localRuntimeState.value.loadedModelId == entity.id) {
                app.localGgufRuntime.unload()
            }
            app.modelDownloadManager.deleteModel(entity)
        }
    }

    fun scanRepository(url: String) {
        viewModelScope.launch {
            _repoScanLoading.value = true
            _repoScanError.value = null
            app.repoScanner.scanRepository(url).fold(
                onSuccess = { _repoScanResult.value = it },
                onFailure = { _repoScanError.value = it.message ?: "Scan failed" },
            )
            _repoScanLoading.value = false
        }
    }

    fun checkForUpdates() {
        viewModelScope.launch { app.gitHubUpdateChecker.checkForUpdates() }
    }

    fun deleteTask(id: Long) {
        viewModelScope.launch { app.taskRepository.deleteTask(id) }
    }

    fun clearAllTasks() {
        viewModelScope.launch { app.taskRepository.clearAll() }
    }

    fun startScreenCaptureFromResult(resultCode: Int, data: Intent) {
        io.github.hackoilll000.trbflow.platform.screen_capture.ScreenCaptureService.start(app, resultCode, data)
        refreshDiagnostics()
    }

    fun stopScreenCapture() {
        io.github.hackoilll000.trbflow.platform.screen_capture.ScreenCaptureService.stop(app)
        refreshDiagnostics()
    }
}
