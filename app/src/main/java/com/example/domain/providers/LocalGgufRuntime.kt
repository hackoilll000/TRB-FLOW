package com.example.domain.providers

import android.os.Build
import android.os.ParcelFileDescriptor
import com.example.core.database.DownloadedModelEntity
import com.example.core.diagnostics.DeviceHardwareSnapshot
import com.example.core.logging.SanitizedLogger
import com.example.domain.huggingface.GgufInspector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.nehuatl.llamacpp.LlamaContext
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

data class LocalRuntimeState(
    val nativeLlamaCppAvailable: Boolean = true,
    val isLoading: Boolean = false,
    val isGenerating: Boolean = false,
    val loadedModelId: String? = null,
    val loadedModelName: String? = null,
    val loadedModelSizeMb: Long = 0L,
    val activeThreads: Int = 0,
    val activeContextSize: Int = 0,
    val lastTokensPerSecond: Float = 0f,
    val lastError: String? = null,
    val statusMessage: String = "No offline model loaded yet. Download one in Models to run AI completely offline.",
)

/**
 * Real on-device GGUF inference engine powered by llama.cpp (via io.github.ljcamargo:llamacpp-kotlin).
 *
 * Uses zero-copy memory mapping (`use_mmap = true`, `use_mlock = false`) tuned for mobile RAM
 * (e.g. 6 GB RAM ARMv8.2 devices such as Snapdragon 720G) and supports real token-by-token streaming
 * with instant cancellation via Emergency Stop.
 */
class LocalGgufRuntime {
    private val _state = MutableStateFlow(LocalRuntimeState())
    val state: StateFlow<LocalRuntimeState> = _state.asStateFlow()

    private val mutex = Mutex()
    private val nextContextId = AtomicInteger(1)

    @Volatile
    private var activeContext: LlamaContext? = null

    @Volatile
    private var activeContextId: Int = 0

    private val supportsCurrentAbi: Boolean
        get() {
            val primary = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
            return primary == "arm64-v8a" || primary == "x86_64" || primary == "armeabi-v7a" || primary == "x86"
        }

    val isNativeLibraryLoaded: Boolean
        get() = supportsCurrentAbi

    private fun optimalThreadCount(): Int {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        // Reserve ~2 cores for UI/Accessibility so the phone stays responsive while generating.
        return when {
            cores >= 8 -> 4
            cores >= 6 -> 4
            cores >= 4 -> 3
            else -> 2
        }
    }

    private fun optimalContextSize(requestedCtx: Int, totalRamMb: Long): Int {
        val maxSafe = when {
            totalRamMb >= 8000L -> 4096
            totalRamMb >= 5000L -> 2048
            else -> 1024
        }
        return requestedCtx.coerceIn(512, maxSafe)
    }

    /** Estimates active RAM with `use_mmap = true` (KV cache + scratch + ~30% hot weight pages). */
    fun estimateMmapRamMb(fileSizeBytes: Long, contextLength: Int): Long {
        val modelMb = (fileSizeBytes / (1024L * 1024L)).coerceAtLeast(1L)
        val kvMb = (contextLength / 512L) * 48L + 180L
        return (modelMb * 0.35).toLong() + kvMb
    }

    fun canLoadModel(model: DownloadedModelEntity, hw: DeviceHardwareSnapshot): Pair<Boolean, String> {
        val file = File(model.localPath)
        if (!file.exists() || file.length() < 24L) {
            return false to "Model file is missing from storage. Please download it again."
        }
        if (!model.isVerified) {
            return false to "Model failed GGUF verification. Delete and re-download it."
        }
        if (GgufInspector.isSplitShardFile(model.fileName)) {
            return false to "This file is only one part of a split multi-part model. Download a single-file model instead."
        }
        if (GgufInspector.isAuxiliaryFile(model.fileName)) {
            return false to "This file is a LoRA/adapter add-on, not a standalone AI model."
        }
        if (!supportsCurrentAbi) {
            return false to "Device CPU architecture (${Build.SUPPORTED_ABIS.joinToString()}) is not supported."
        }
        val targetCtx = optimalContextSize(model.contextLength, hw.totalRamMb)
        val estMmapMb = estimateMmapRamMb(file.length(), targetCtx)
        val minFallbackMmapMb = estimateMmapRamMb(file.length(), 512)
        val ramBudgetRatio = if (hw.totalRamMb <= 4200L) 0.60 else 0.72
        if (hw.totalRamMb > 0L && minFallbackMmapMb > (hw.totalRamMb * ramBudgetRatio).toLong()) {
            return false to "Model is too large for ${hw.totalRamMb} MB device RAM (needs ~${minFallbackMmapMb} MB minimum)."
        }
        if (hw.isLowMemory && hw.availableRamMb in 1L..200L) {
            return false to "Device memory is critically low (${hw.availableRamMb} MB free). Close background apps or pick a smaller GGUF."
        }
        return true to "Ready to run offline (est. $estMmapMb MB RAM with mmap)."
    }

    suspend fun loadModel(
        model: DownloadedModelEntity,
        hw: DeviceHardwareSnapshot,
        requestedContextLength: Int = 2048,
    ): Result<String> = withContext(Dispatchers.IO) {
        val (ok, reason) = canLoadModel(model, hw)
        if (!ok) {
            _state.value = _state.value.copy(isLoading = false, lastError = reason, statusMessage = reason)
            return@withContext Result.failure(IllegalStateException(reason))
        }

        // Stop any active prediction before waiting on the mutex to switch models cleanly.
        stopActiveGeneration()

        mutex.withLock {
            val currentCtx = activeContext
            if (currentCtx != null &&
                runCatching { currentCtx.context != 0L }.getOrDefault(false) &&
                _state.value.loadedModelId == model.id
            ) {
                return@withLock Result.success(_state.value.statusMessage)
            }
            try {
                _state.value = _state.value.copy(
                    isLoading = true,
                    lastError = null,
                    statusMessage = "Loading ${model.fileName} into offline engine...",
                )

                // Release any previously loaded model first to free native memory.
                releaseLocked()

                val file = File(model.localPath)
                if (!file.canRead()) {
                    throw IllegalStateException("Cannot read model file at ${file.name}.")
                }
                val nCtx = optimalContextSize(requestedContextLength, hw.totalRamMb)
                val nThreads = optimalThreadCount()
                val nBatch = if (hw.totalRamMb >= 5000L) 256 else 128

                val (ctx, ctxId, actualCtx, actualThreads) = createContextWithFallback(
                    file = file,
                    nCtx = nCtx,
                    nBatch = nBatch,
                    nThreads = nThreads,
                )
                activeContext = ctx
                activeContextId = ctxId

                val sizeMb = file.length() / (1024L * 1024L)
                val msg = "Offline AI ready: ${model.fileName} (${sizeMb} MB · $actualThreads threads · ctx $actualCtx)"
                _state.value = LocalRuntimeState(
                    nativeLlamaCppAvailable = true,
                    isLoading = false,
                    isGenerating = false,
                    loadedModelId = model.id,
                    loadedModelName = model.fileName,
                    loadedModelSizeMb = sizeMb,
                    activeThreads = actualThreads,
                    activeContextSize = actualCtx,
                    lastTokensPerSecond = 0f,
                    lastError = null,
                    statusMessage = msg,
                )
                SanitizedLogger.i("LocalAI", "$msg | details=${ctx.modelDetails.keys.take(6)}")
                Result.success(msg)
            } catch (t: Throwable) {
                // Note: UnsatisfiedLinkError is a LinkageError (not Exception), so catch Throwable cleanly.
                val err = t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                val friendly = "Could not start offline AI: $err"
                SanitizedLogger.e("LocalAI", friendly, t)
                _state.value = LocalRuntimeState(
                    nativeLlamaCppAvailable = true,
                    isLoading = false,
                    isGenerating = false,
                    loadedModelId = null,
                    loadedModelName = null,
                    lastError = friendly,
                    statusMessage = friendly,
                )
                Result.failure(IllegalStateException(friendly, t))
            }
        }
    }

    private data class LoadedContextBundle(
        val context: LlamaContext,
        val contextId: Int,
        val nCtx: Int,
        val nThreads: Int,
    )

    private data class LoadAttemptConfig(
        val nCtx: Int,
        val nBatch: Int,
        val nThreads: Int,
        val useMmap: Boolean,
    )

    private fun createContextWithFallback(
        file: File,
        nCtx: Int,
        nBatch: Int,
        nThreads: Int,
    ): LoadedContextBundle {
        val attempts = listOf(
            LoadAttemptConfig(nCtx, nBatch, nThreads, useMmap = true),
            LoadAttemptConfig(nCtx.coerceAtMost(1024), nBatch.coerceAtMost(128), nThreads, useMmap = true),
            LoadAttemptConfig(512, 64, nThreads.coerceAtMost(2), useMmap = false),
        ).distinct()
        var lastError: Throwable? = null
        for ((idx, cfg) in attempts.withIndex()) {
            var pfd: ParcelFileDescriptor? = null
            var handedToNative = false
            try {
                pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val detachedFd = pfd.detachFd()
                pfd = null
                val ctxId = nextContextId.getAndIncrement()
                val params = mapOf<String, Any>(
                    "model" to file.absolutePath,
                    "model_fd" to detachedFd,
                    "n_ctx" to cfg.nCtx,
                    "n_batch" to cfg.nBatch,
                    "n_threads" to cfg.nThreads,
                    "n_gpu_layers" to 0,
                    "use_mmap" to cfg.useMmap,
                    "use_mlock" to false,
                    "embedding" to false,
                    "vocab_only" to false,
                )
                handedToNative = true
                val ctx = LlamaContext(ctxId, params)
                check(ctx.context != 0L) {
                    "Native engine returned empty context handle (0)."
                }
                return LoadedContextBundle(ctx, ctxId, cfg.nCtx, cfg.nThreads)
            } catch (t: Throwable) {
                lastError = t
                if (!handedToNative) {
                    runCatching { pfd?.close() }
                }
                SanitizedLogger.w(
                    "LocalAI",
                    "Load attempt ${idx + 1} failed (ctx=${cfg.nCtx}, batch=${cfg.nBatch}, threads=${cfg.nThreads}, mmap=${cfg.useMmap}): ${t.javaClass.simpleName}: ${t.message}",
                )
            }
        }
        throw lastError ?: IllegalStateException("Failed to initialize offline model context.")
    }

    fun streamCompletion(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 384,
        temperature: Double = 0.35,
    ): Flow<String> = channelFlow {
        mutex.withLock {
            val ctx = activeContext?.takeIf { runCatching { it.context != 0L }.getOrDefault(false) }
                ?: run {
                    activeContext = null
                    throw IllegalStateException("No offline AI model loaded. Open Models and tap Download & Use.")
                }

            val modelName = _state.value.loadedModelName.orEmpty()
            val formattedPrompt = formatPrompt(ctx, modelName, systemPrompt, userPrompt)
            val threads = _state.value.activeThreads.takeIf { it > 0 } ?: optimalThreadCount()
            val startNanos = System.nanoTime()
            var tokenCount = 0
            val streamedBuffer = StringBuilder()

            _state.value = _state.value.copy(
                isGenerating = true,
                lastError = null,
                statusMessage = "Thinking offline on-device…",
            )

            val worker = launch(Dispatchers.IO) {
                try {
                    ctx.setTokenCallback { token ->
                        if (token.isNotEmpty()) {
                            tokenCount++
                            streamedBuffer.append(token)
                            trySend(token)
                        }
                    }

                    fun buildParams(promptText: String, repeatPenalty: Double): Map<String, Any> = mapOf(
                        "prompt" to promptText,
                        "emit_partial_completion" to true,
                        "n_predict" to maxTokens.coerceIn(64, 1024),
                        "n_threads" to threads,
                        "temperature" to temperature,
                        "top_k" to 40,
                        "top_p" to 0.92,
                        "min_p" to 0.05,
                        "penalty_repeat" to repeatPenalty,
                        "stop" to listOf(
                            "<|im_end|>",
                            "<|eot_id|>",
                            "<end_of_turn>",
                            "<|end|>",
                            "</s>",
                            "<|endoftext|>",
                        ),
                    )

                    var result = ctx.completion(buildParams(formattedPrompt, 1.12))
                    var finalText = (result["text"] as? String).orEmpty()

                    // Recovery retry: if a custom Hugging Face GGUF emitted 0 tokens (e.g. template mismatch -> instant EOS),
                    // retry once with a minimal universal prompt so the user still gets a real answer.
                    if (finalText.isBlank() && streamedBuffer.isBlank()) {
                        SanitizedLogger.w("LocalAI", "Empty first pass for $modelName; retrying with universal prompt template.")
                        val minimalPrompt = "System: $systemPrompt\nUser: $userPrompt\nAssistant:"
                        result = ctx.completion(buildParams(minimalPrompt, 1.05))
                        finalText = (result["text"] as? String).orEmpty()
                    }

                    if (finalText.isNotBlank() && streamedBuffer.isBlank()) {
                        tokenCount = (result["tokens_predicted"] as? Number)?.toInt()
                            ?.takeIf { it > 0 }
                            ?: finalText.split(Regex("\\s+")).size
                        trySend(finalText)
                    } else if (finalText.length > streamedBuffer.length && finalText.startsWith(streamedBuffer.toString())) {
                        trySend(finalText.substring(streamedBuffer.length))
                    }

                    if (finalText.isBlank() && streamedBuffer.isBlank()) {
                        throw IllegalStateException("Offline model generated 0 tokens. Tap Retry Load or try Qwen 2.5 / SmolLM2 in Models.")
                    }

                    val elapsedSec = ((System.nanoTime() - startNanos) / 1_000_000_000.0).coerceAtLeast(0.05)
                    val tps = (tokenCount / elapsedSec).toFloat()
                    val name = _state.value.loadedModelName ?: "Local model"
                    _state.value = _state.value.copy(
                        isGenerating = false,
                        lastTokensPerSecond = tps,
                        statusMessage = "Offline AI ready: $name (${String.format(java.util.Locale.US, "%.1f", tps)} tok/s)",
                    )
                    SanitizedLogger.i(
                        "LocalAI",
                        "Generated $tokenCount tok (${finalText.length} chars) in ${String.format(java.util.Locale.US, "%.1f", elapsedSec)}s (${String.format(java.util.Locale.US, "%.1f", tps)} tok/s) stopped_eos=${result["stopped_eos"]}",
                    )
                    close()
                } catch (t: Throwable) {
                    val msg = t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                    SanitizedLogger.e("LocalAI", "Offline generation error: $msg", t)
                    _state.value = _state.value.copy(
                        isGenerating = false,
                        lastError = msg,
                        statusMessage = "Offline generation error: $msg",
                    )
                    close(IllegalStateException(msg, t))
                } finally {
                    runCatching { ctx.setTokenCallback {} }
                    if (_state.value.isGenerating) {
                        _state.value = _state.value.copy(isGenerating = false)
                    }
                }
            }

            awaitClose {
                if (runCatching { ctx.isPredicting() }.getOrDefault(false)) {
                    runCatching { ctx.stopCompletion() }
                }
                worker.cancel()
                _state.value = _state.value.copy(isGenerating = false)
            }
        }
    }

    internal fun formatPromptForModel(
        modelName: String,
        systemPrompt: String,
        userPrompt: String,
        nativeTemplated: String? = null,
    ): String {
        val hasAssistantTurn = !nativeTemplated.isNullOrBlank() && (
            nativeTemplated.contains("assistant", ignoreCase = true) ||
                nativeTemplated.contains("<start_of_turn>model", ignoreCase = true) ||
                nativeTemplated.contains("<|im_start|>", ignoreCase = true) ||
                nativeTemplated.contains("[/INST]", ignoreCase = true)
            )
        if (hasAssistantTurn && nativeTemplated != null) {
            return nativeTemplated
        }
        val lower = modelName.lowercase()
        return when {
            lower.contains("llama-3") || lower.contains("llama3") -> buildString {
                append("<|begin_of_text|><|start_header_id|>system<|end_header_id|>\n\n")
                append(systemPrompt)
                append("<|eot_id|><|start_header_id|>user<|end_header_id|>\n\n")
                append(userPrompt)
                append("<|eot_id|><|start_header_id|>assistant<|end_header_id|>\n\n")
            }
            lower.contains("gemma") -> buildString {
                append("<start_of_turn>user\n")
                append(systemPrompt).append("\n\n").append(userPrompt)
                append("<end_of_turn>\n<start_of_turn>model\n")
            }
            lower.contains("phi-3") || lower.contains("phi3") -> buildString {
                append("<|system|>\n").append(systemPrompt).append("<|end|>\n")
                append("<|user|>\n").append(userPrompt).append("<|end|>\n")
                append("<|assistant|>\n")
            }
            lower.contains("mistral") -> "[INST] $systemPrompt\n\n$userPrompt [/INST]"
            else -> buildString {
                append("<|im_start|>system\n")
                append(systemPrompt)
                append("<|im_end|>\n<|im_start|>user\n")
                append(userPrompt)
                append("<|im_end|>\n<|im_start|>assistant\n")
            }
        }
    }

    private fun formatPrompt(
        ctx: LlamaContext,
        modelName: String,
        systemPrompt: String,
        userPrompt: String,
    ): String {
        val messages = listOf(
            mapOf<String, Any>("role" to "system", "content" to systemPrompt),
            mapOf<String, Any>("role" to "user", "content" to userPrompt),
        )
        val templated = runCatching { ctx.getFormattedChat(messages, "") }.getOrNull()
        return formatPromptForModel(modelName, systemPrompt, userPrompt, templated)
    }

    fun stopActiveGeneration() {
        runCatching {
            val ctx = activeContext
            if (ctx != null && ctx.context != 0L && ctx.isPredicting()) {
                ctx.stopCompletion()
            }
        }
    }

    suspend fun unloadModel() = withContext(Dispatchers.IO) {
        stopActiveGeneration()
        mutex.withLock {
            releaseLocked()
            _state.value = LocalRuntimeState(
                nativeLlamaCppAvailable = supportsCurrentAbi,
                loadedModelId = null,
                loadedModelName = null,
                statusMessage = "No offline model loaded. Memory released.",
            )
        }
    }

    private fun releaseLocked() {
        val ctx = activeContext
        activeContext = null
        activeContextId = 0
        if (ctx != null) {
            runCatching { ctx.stopCompletion() }
            runCatching { ctx.release() }
        }
    }
}
