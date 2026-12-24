package io.github.hackoilll000.trbflow.domain.huggingface

import android.content.Context
import io.github.hackoilll000.trbflow.core.database.DownloadedModelEntity
import io.github.hackoilll000.trbflow.core.diagnostics.DeviceHardwareSnapshot
import io.github.hackoilll000.trbflow.data.model_registry.LocalModelRepository
import io.github.hackoilll000.trbflow.domain.download.ParallelRangeDownloader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class RecommendedModelSpec(
    val id: String,
    val title: String,
    val repoId: String,
    val fileName: String,
    val quantization: String,
    val sizeMb: Int,
    val estimatedRamMb: Int,
    val description: String,
    val downloadUrl: String,
    val minTierNote: String,
)

data class ModelDownloadUiState(
    val isDownloading: Boolean = false,
    val activeFileName: String = "",
    val progress: Float = 0f,
    val downloadedMb: Float = 0f,
    val totalMb: Float = 0f,
    val speedMbps: Float = 0f,
    val etaSeconds: Long = -1L,
    val statusText: String = "",
    val errorText: String? = null,
)

class ModelDownloadManager(
    private val context: Context,
    private val repository: LocalModelRepository,
    private val downloader: ParallelRangeDownloader,
) {
    private val _downloadState = MutableStateFlow(ModelDownloadUiState())
    val downloadState: StateFlow<ModelDownloadUiState> = _downloadState.asStateFlow()

    val recommendedModels: List<RecommendedModelSpec> = listOf(
        RecommendedModelSpec(
            id = "smollm2_135m_q4",
            title = "SmolLM2 135M Instruct (Quick Download)",
            repoId = "bartowski/SmolLM2-135M-Instruct-GGUF",
            fileName = "SmolLM2-135M-Instruct-Q4_K_M.gguf",
            quantization = "Q4_K_M",
            sizeMb = 105,
            estimatedRamMb = 320,
            description = "Fastest 105 MB offline GGUF brain for instant install on any phone.",
            downloadUrl = "https://huggingface.co/bartowski/SmolLM2-135M-Instruct-GGUF/resolve/main/SmolLM2-135M-Instruct-Q4_K_M.gguf?download=true",
            minTierNote = "2GB+ RAM",
        ),
        RecommendedModelSpec(
            id = "qwen25_05b_q4",
            title = "Qwen 2.5 0.5B Instruct (Ultra-Light)",
            repoId = "Qwen/Qwen2.5-0.5B-Instruct-GGUF",
            fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
            quantization = "Q4_K_M",
            sizeMb = 469,
            estimatedRamMb = 760,
            description = "Fast offline command & code generation for 3GB+ RAM phones.",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf?download=true",
            minTierNote = "3GB+ RAM",
        ),
        RecommendedModelSpec(
            id = "smollm2_360m_q8",
            title = "SmolLM2 360M Instruct (Featherweight)",
            repoId = "bartowski/SmolLM2-360M-Instruct-GGUF",
            fileName = "SmolLM2-360M-Instruct-Q8_0.gguf",
            quantization = "Q8_0",
            sizeMb = 386,
            estimatedRamMb = 650,
            description = "Quick short-command router ideal for entry-level devices.",
            downloadUrl = "https://huggingface.co/bartowski/SmolLM2-360M-Instruct-GGUF/resolve/main/SmolLM2-360M-Instruct-Q8_0.gguf?download=true",
            minTierNote = "3GB+ RAM",
        ),
        RecommendedModelSpec(
            id = "qwen25_15b_q4",
            title = "Qwen 2.5 1.5B Instruct (Balanced)",
            repoId = "Qwen/Qwen2.5-1.5B-Instruct-GGUF",
            fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            quantization = "Q4_K_M",
            sizeMb = 986,
            estimatedRamMb = 1700,
            description = "Strong coding, ZArchiver scripting, and Hinglish reasoning offline.",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf?download=true",
            minTierNote = "6GB+ RAM",
        ),
    )

    fun modelsDir(): File = File(context.filesDir, "gguf_models").apply { mkdirs() }

    suspend fun downloadModel(
        repoId: String,
        fileName: String,
        downloadUrl: String,
        quantization: String,
        expectedSha256: String,
        hardware: DeviceHardwareSnapshot,
    ): Result<DownloadedModelEntity> {
        val target = File(modelsDir(), fileName)
        if (_downloadState.value.isDownloading) {
            return Result.failure(IllegalStateException("Another model download is already running"))
        }
        _downloadState.value = ModelDownloadUiState(
            isDownloading = true,
            activeFileName = fileName,
            statusText = "Connecting to Hugging Face…",
        )
        val result = downloader.downloadFile(
            url = downloadUrl,
            targetFile = target,
            expectedSha256 = expectedSha256.takeIf { it.isNotBlank() },
            maxConnections = hardware.performanceProfile.downloadStreams,
        ) { p ->
            _downloadState.value = ModelDownloadUiState(
                isDownloading = true,
                activeFileName = fileName,
                progress = p.progressFraction,
                downloadedMb = p.downloadedBytes / (1024f * 1024f),
                totalMb = if (p.totalBytes > 0) p.totalBytes / (1024f * 1024f) else 0f,
                speedMbps = p.speedBytesPerSec / (1024f * 1024f),
                etaSeconds = p.etaSeconds,
                statusText = "Downloading (${p.activeConnections}x streams)…",
            )
        }

        return result.fold(
            onSuccess = { sha ->
                val inspection = GgufInspector.inspect(target)
                if (!inspection.isValidGguf) {
                    target.delete()
                    val err = "Downloaded file failed GGUF header check: ${inspection.summary}"
                    _downloadState.value = ModelDownloadUiState(errorText = err)
                    return Result.failure(IllegalStateException(err))
                }
                val entity = DownloadedModelEntity(
                    id = "${repoId.replace('/', '_')}_$fileName",
                    repoId = repoId,
                    fileName = fileName,
                    localPath = target.absolutePath,
                    quantization = quantization,
                    sizeBytes = target.length(),
                    expectedSha256 = expectedSha256,
                    actualSha256 = sha,
                    isVerified = true,
                    isLoaded = false,
                    downloadedAtMs = System.currentTimeMillis(),
                )
                repository.upsert(entity)
                _downloadState.value = ModelDownloadUiState(
                    isDownloading = false,
                    activeFileName = fileName,
                    progress = 1f,
                    statusText = "Verified GGUF ready (${target.length() / (1024 * 1024)} MB)",
                )
                Result.success(entity)
            },
            onFailure = { err ->
                _downloadState.value = ModelDownloadUiState(
                    isDownloading = false,
                    activeFileName = fileName,
                    errorText = err.message ?: "Model download failed",
                )
                Result.failure(err)
            },
        )
    }

    suspend fun deleteModel(entity: DownloadedModelEntity) {
        runCatching { File(entity.localPath).delete() }
        repository.deleteById(entity.id)
    }
}
