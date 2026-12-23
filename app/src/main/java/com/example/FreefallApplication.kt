package com.example

import android.app.Application
import com.example.core.database.DownloadedModelEntity
import com.example.core.database.FreefallDatabase
import com.example.core.diagnostics.DeviceDiagnostics
import com.example.core.security.KeystoreSecretStore
import com.example.data.history.TaskRepository
import com.example.data.model_registry.LocalModelRepository
import com.example.data.preferences.SettingsRepository
import com.example.domain.agent.AgentOrchestrator
import com.example.domain.huggingface.HuggingFaceApiClient
import com.example.domain.huggingface.ModelDownloadManager
import com.example.domain.providers.LocalGgufRuntime
import com.example.domain.providers.ProviderRegistry
import com.example.platform.accessibility.NativeAndroidInteractionEngine
import com.example.platform.audio.VoiceController
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class AppContainer(application: Application) {
    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    val database: FreefallDatabase = FreefallDatabase.getInstance(application)
    val secretStore: KeystoreSecretStore = KeystoreSecretStore(application)
    val settingsRepository: SettingsRepository = SettingsRepository(application)
    val taskRepository: TaskRepository = TaskRepository(database.taskDao())
    val localModelRepository: LocalModelRepository = LocalModelRepository(database.downloadedModelDao())
    val localGgufRuntime: LocalGgufRuntime = LocalGgufRuntime()

    /** Automatically loads the last-used or first valid installed offline GGUF model. */
    suspend fun ensureLocalModelLoaded(): Result<String> {
        if (localGgufRuntime.state.value.loadedModelId != null) {
            return Result.success(localGgufRuntime.state.value.statusMessage)
        }
        val models = localModelRepository.models.first()
        val settings = settingsRepository.settings.first()
        val candidate = models.firstOrNull {
            it.id == settings.lastLoadedModelId && it.isVerified && File(it.localPath).exists()
        } ?: models.firstOrNull {
            it.isVerified && File(it.localPath).exists()
        } ?: return Result.failure(
            IllegalStateException("No offline AI model installed yet. Open Models and tap Download & Use.")
        )
        return activateLocalModel(candidate)
    }

    suspend fun activateLocalModel(model: DownloadedModelEntity): Result<String> {
        val hw = DeviceDiagnostics.captureSnapshot(applicationRef)
        val settings = settingsRepository.settings.first()
        val res = localGgufRuntime.loadModel(model, hw, settings.localContextLength)
        if (res.isSuccess) {
            localModelRepository.setLoadedModel(model.id)
            settingsRepository.setLastLoadedModelId(model.id)
            settingsRepository.setProvider("local_offline", model.fileName)
        } else {
            com.example.core.logging.SanitizedLogger.e(
                "LocalAI",
                "Failed to activate ${model.fileName}: ${res.exceptionOrNull()?.message}",
            )
        }
        return res
    }

    private val applicationRef: Application = application

    val providerRegistry: ProviderRegistry = ProviderRegistry(
        secretStore = secretStore,
        httpClient = httpClient,
        localGgufRuntime = localGgufRuntime,
        ensureLocalModelLoaded = ::ensureLocalModelLoaded,
    )
    val huggingFaceClient: HuggingFaceApiClient = HuggingFaceApiClient(httpClient) {
        secretStore.getSecret(KeystoreSecretStore.KEY_HUGGINGFACE)
    }
    val modelDownloadManager: ModelDownloadManager = ModelDownloadManager(
        context = application,
        baseClient = httpClient,
        tokenProvider = { secretStore.getSecret(KeystoreSecretStore.KEY_HUGGINGFACE) },
        modelRepository = localModelRepository,
        onModelInstalled = { entity ->
            activateLocalModel(entity).onFailure { err ->
                com.example.core.logging.SanitizedLogger.e(
                    "LocalAI",
                    "Post-download auto-load failed for ${entity.fileName}",
                    err,
                )
            }
        },
        onDownloadStarted = { com.example.platform.download.ModelDownloadService.start(application) },
    )
    val voiceController: VoiceController = VoiceController(application)
    val voiceModelManager: com.example.domain.voice.OfflineVoiceModelManager =
        com.example.domain.voice.OfflineVoiceModelManager(
            context = application,
            baseClient = httpClient,
            onPackReady = { pack ->
                settingsRepository.setActiveVoicePackId(pack.id)
                if (com.example.platform.audio.BackgroundVoiceControlService.isRunning.value) {
                    com.example.platform.audio.BackgroundVoiceControlService.reload(application)
                }
            },
        )
    val remoteControlManager: com.example.domain.remote.RemoteControlManager =
        com.example.domain.remote.RemoteControlManager(
            context = application,
            httpClient = httpClient,
        )
    val universalRepoScanner: com.example.domain.scanner.UniversalRepoScanner =
        com.example.domain.scanner.UniversalRepoScanner(
            httpClient = httpClient,
            githubTokenProvider = { secretStore.getSecret("api_key_github") },
        )
    val gitHubUpdateChecker: com.example.domain.remote.GitHubUpdateChecker =
        com.example.domain.remote.GitHubUpdateChecker(
            scanner = universalRepoScanner,
        )
    val interactionEngine: NativeAndroidInteractionEngine = NativeAndroidInteractionEngine(application, httpClient)
    val orchestrator: AgentOrchestrator = AgentOrchestrator(
        providerRegistry = providerRegistry,
        interactionEngine = interactionEngine,
        taskRepository = taskRepository,
        voiceController = voiceController,
        localGgufRuntime = localGgufRuntime,
        appContext = application,
    )
}

class FreefallApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { com.example.platform.overlay.AgentCursorOverlay.detach() }
            runCatching { com.example.platform.screen_capture.ScreenCaptureService.stop(this) }
            previousHandler?.uncaughtException(thread, throwable)
        }
        container = AppContainer(this)
    }
}
