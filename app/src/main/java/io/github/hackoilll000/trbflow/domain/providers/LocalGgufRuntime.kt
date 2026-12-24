package io.github.hackoilll000.trbflow.domain.providers

import android.content.Context
import android.net.Uri
import io.github.hackoilll000.trbflow.core.database.DownloadedModelEntity
import io.github.hackoilll000.trbflow.core.diagnostics.DeviceHardwareSnapshot
import io.github.hackoilll000.trbflow.core.logging.SanitizedLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.nehuatl.llamacpp.LlamaHelper
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

data class LocalRuntimeState(
    val loadedModelId: String? = null,
    val loadedModelName: String = "",
    val statusMessage: String = "No local GGUF model loaded yet (built-in offline command router ready).",
    val isLoading: Boolean = false,
    val contextLength: Int = 2048,
)

class LocalGgufRuntime(private val context: Context) {
    private val _state = MutableStateFlow(LocalRuntimeState())
    val state: StateFlow<LocalRuntimeState> = _state.asStateFlow()

    private val runtimeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val llmEvents = MutableSharedFlow<LlamaHelper.LLMEvent>(extraBufferCapacity = 256)
    private val helperOrNull: LlamaHelper? by lazy {
        runCatching {
            LlamaHelper(context.applicationContext.contentResolver, runtimeScope, llmEvents)
        }.onFailure { err ->
            SanitizedLogger.e("LocalGGUF", "Native llama runtime unavailable on this ABI", err)
        }.getOrNull()
    }
    private val mutex = Mutex()
    @Volatile
    private var modelLoaded = false

    suspend fun loadModel(
        entity: DownloadedModelEntity,
        hardware: DeviceHardwareSnapshot,
        requestedCtx: Int,
    ): Result<String> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val helper = helperOrNull
                ?: return@withLock Result.failure(IllegalStateException("Native llama runtime unsupported on this CPU ABI."))
            val file = File(entity.localPath)
            if (!file.exists() || !hasGgufMagic(file)) {
                return@withLock Result.failure(IllegalStateException("Missing or invalid GGUF file: ${entity.fileName}"))
            }

            val profile = hardware.performanceProfile
            val safeCtx = requestedCtx.coerceIn(512, profile.recommendedContextLength)
            _state.value = _state.value.copy(
                isLoading = true,
                statusMessage = "Loading ${entity.fileName} (${profile.tier.displayName})…",
            )

            runCatching { helper.release() }
            modelLoaded = false

            // LlamaHelper.load parses path via ContentResolver (requires file:// URI scheme for local files)
            val modelUri = buildModelUriString(file)
            val loadErr: String? = withTimeoutOrNull(45_000L) {
                suspendCoroutine { cont ->
                    val resumed = AtomicBoolean(false)
                    runCatching {
                        helper.load(
                            path = modelUri,
                            contextLength = safeCtx,
                            loaded = {
                                if (resumed.compareAndSet(false, true)) {
                                    cont.resume(null)
                                }
                            },
                            failed = { errMsg ->
                                if (resumed.compareAndSet(false, true)) {
                                    cont.resume(errMsg.ifBlank { "GGUF initialization failed" })
                                }
                            },
                        )
                    }.onFailure { err ->
                        if (resumed.compareAndSet(false, true)) {
                            cont.resume(err.message ?: "Native GGUF load error")
                        }
                    }
                }
            } ?: run {
                runCatching { helper.abort() }
                "Timed out while loading ${entity.fileName}"
            }

            if (loadErr != null) {
                _state.value = LocalRuntimeState(
                    statusMessage = "GGUF load skipped ($loadErr). Built-in offline router remains active.",
                )
                return@withLock Result.failure(IllegalStateException(loadErr))
            }

            modelLoaded = true
            val msg = "Loaded ${entity.fileName} (ctx=$safeCtx)"
            _state.value = LocalRuntimeState(
                loadedModelId = entity.id,
                loadedModelName = entity.fileName,
                statusMessage = msg,
                isLoading = false,
                contextLength = safeCtx,
            )
            SanitizedLogger.i("LocalGGUF", msg)
            Result.success(msg)
        }
    }

    fun unload() {
        runCatching { helperOrNull?.release() }
        modelLoaded = false
        _state.value = LocalRuntimeState()
    }

    fun streamGenerate(systemPrompt: String, userPrompt: String, maxTokens: Int = 384): Flow<AgentChunk> = channelFlow {
        val helper = helperOrNull
        if (helper == null || !modelLoaded || _state.value.loadedModelId == null) {
            send(AgentChunk(error = "No local GGUF model loaded yet."))
            return@channelFlow
        }
        mutex.withLock {
            val sb = StringBuilder()
            val collectorJob = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    llmEvents.collect { ev ->
                        when (ev) {
                            is LlamaHelper.LLMEvent.Ongoing -> {
                                sb.append(ev.word)
                                trySend(AgentChunk(textDelta = ev.word))
                                if (sb.length >= maxTokens * 6) {
                                    runCatching { helper.stopPrediction() }
                                }
                            }
                            is LlamaHelper.LLMEvent.Done -> {
                                trySend(AgentChunk(isFinal = true))
                                close()
                                cancel(CancellationException("GGUF generation completed"))
                            }
                            is LlamaHelper.LLMEvent.Error -> {
                                trySend(AgentChunk(error = ev.message))
                                close()
                                cancel(CancellationException("GGUF generation errored"))
                            }
                            else -> Unit
                        }
                    }
                } catch (_: CancellationException) {
                    // Normal immediate termination upon Done/Error
                }
            }

            try {
                val fullPrompt = "<|im_start|>system\n$systemPrompt<|im_end|>\n<|im_start|>user\n$userPrompt<|im_end|>\n<|im_start|>assistant\n"
                runCatching { helper.predict(prompt = fullPrompt) }
                    .onFailure { err ->
                        trySend(AgentChunk(error = err.message ?: "Local inference failed"))
                        collectorJob.cancel()
                        close()
                        return@withLock
                    }

                val finished = withTimeoutOrNull(45_000L) {
                    collectorJob.join()
                    true
                } ?: false
                if (!finished) {
                    runCatching { helper.stopPrediction() }
                    collectorJob.cancel()
                    trySend(AgentChunk(isFinal = true))
                    close()
                }
            } finally {
                collectorJob.cancel()
            }
        }
    }.flowOn(Dispatchers.IO)

    companion object {
        fun buildModelUriString(file: File): String = Uri.fromFile(file).toString()

        fun hasGgufMagic(file: File): Boolean = runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val buf = ByteArray(4)
                raf.readFully(buf)
                String(buf, Charsets.US_ASCII) == "GGUF"
            }
        }.getOrDefault(false)
    }
}
