package com.example.domain.huggingface

import android.content.Context
import com.example.core.database.DownloadedModelEntity
import com.example.core.diagnostics.DeviceDiagnostics
import com.example.core.logging.SanitizedLogger
import com.example.core.security.SecretRedactor
import com.example.data.model_registry.LocalModelRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    COMPLETED,
    FAILED,
    CANCELLED,
}

data class DownloadTaskState(
    val id: String,
    val repoId: String,
    val fileName: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val status: DownloadStatus,
    val message: String,
) {
    val progress: Float
        get() = if (totalBytes > 0) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

private data class TransferOutcome(
    val httpCode: Int,
    val contentType: String,
    val expectedTotalBytes: Long,
    val bytesOnDisk: Long,
)

/**
 * Resumable Hugging Face GGUF downloader writing strictly into app-managed `filesDir/models/`.
 * Supports HTTP Range resume, pause/cancel, free-space check, SHA-256 verification, and GGUF header check.
 */
class ModelDownloadManager(
    private val context: Context,
    private val baseClient: OkHttpClient,
    private val tokenProvider: () -> String?,
    private val modelRepository: LocalModelRepository,
    private val onModelInstalled: (suspend (DownloadedModelEntity) -> Unit)? = null,
    private val onDownloadStarted: (() -> Unit)? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val _downloads = MutableStateFlow<Map<String, DownloadTaskState>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadTaskState>> = _downloads.asStateFlow()

    private val modelsDir: File
        get() = File(context.filesDir, "models").apply { mkdirs() }

    private fun safeFileName(repoId: String, fileName: String): String {
        val raw = "${repoId.replace('/', '_')}_${fileName.substringAfterLast('/')}"
        return raw.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    }

    private fun confinedFile(name: String): File {
        val dir = modelsDir.canonicalFile
        val target = File(dir, name).canonicalFile
        require(target.path.startsWith(dir.path + File.separator)) { "Blocked path traversal attempt." }
        return target
    }

    fun startDownload(summary: HfModelSummary, file: HfGgufFile) {
        val id = "${summary.repoId}::${file.fileName}"
        if (activeJobs[id]?.isActive == true) return

        if (GgufInspector.isSplitShardFile(file.fileName)) {
            updateState(
                DownloadTaskState(
                    id = id,
                    repoId = summary.repoId,
                    fileName = file.fileName,
                    bytesDownloaded = 0L,
                    totalBytes = file.sizeBytes,
                    status = DownloadStatus.FAILED,
                    message = "Split multi-part GGUF cannot run on mobile. Choose a single-file model.",
                )
            )
            return
        }
        if (GgufInspector.isAuxiliaryFile(file.fileName)) {
            updateState(
                DownloadTaskState(
                    id = id,
                    repoId = summary.repoId,
                    fileName = file.fileName,
                    bytesDownloaded = 0L,
                    totalBytes = file.sizeBytes,
                    status = DownloadStatus.FAILED,
                    message = "This is a LoRA/adapter add-on, not a standalone AI model.",
                )
            )
            return
        }

        val snapshot = DeviceDiagnostics.captureSnapshot(context)
        val safeName = safeFileName(summary.repoId, file.fileName)
        val partFile = confinedFile("$safeName.part")
        val finalFile = confinedFile(safeName)

        // Check remaining bytes needed (accounting for partial .part resume) and ignore unknown (0) StatFs readings.
        val existingBytes = if (partFile.exists()) partFile.length() else 0L
        val remainingBytes = (file.sizeBytes - existingBytes).coerceAtLeast(0L)
        val remainingMb = remainingBytes / (1024L * 1024L)
        if (file.sizeBytes > 0L && snapshot.freeStorageMb > 0L && remainingMb > snapshot.freeStorageMb - 128L) {
            val msg = "Not enough free space ($remainingMb MB more needed, ${snapshot.freeStorageMb} MB free)."
            SanitizedLogger.w("HFDownload", msg)
            updateState(
                DownloadTaskState(
                    id = id,
                    repoId = summary.repoId,
                    fileName = file.fileName,
                    bytesDownloaded = existingBytes,
                    totalBytes = file.sizeBytes,
                    status = DownloadStatus.FAILED,
                    message = msg,
                )
            )
            return
        }

        lateinit var job: Job
        job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val parent = partFile.parentFile
                check(parent != null && (parent.exists() || parent.mkdirs())) {
                    "Could not create app model storage directory."
                }
                val client = com.example.domain.download.ParallelRangeDownloader.createTurboClient(baseClient)

                SanitizedLogger.i(
                    "HFDownload",
                    "Starting ${summary.repoId}/${file.fileName} (expected=${file.sizeBytes} B, existing=${if (partFile.exists()) partFile.length() else 0L} B, netOnline=${snapshot.isOnline}, freeMb=${snapshot.freeStorageMb})",
                )

                val outcome = downloadWithTransientRetry(
                    client = client,
                    id = id,
                    summary = summary,
                    file = file,
                    partFile = partFile,
                )

                currentCoroutineContext().ensureActive()

                if (!partFile.exists()) {
                    throw IllegalStateException("Download did not create a local file (HTTP ${outcome.httpCode}). Please retry.")
                }

                val actualBytes = partFile.length()
                val expectedTotal = outcome.expectedTotalBytes.takeIf { it > 0L } ?: file.sizeBytes
                if (actualBytes < MIN_GGUF_HEADER_BYTES) {
                    val typeLabel = outcome.contentType.ifBlank { "unknown" }
                    partFile.delete()
                    throw IllegalStateException(
                        "Download returned only $actualBytes bytes (HTTP ${outcome.httpCode}, type: $typeLabel). Please retry."
                    )
                }
                if (expectedTotal > 0L && actualBytes < expectedTotal) {
                    throw IllegalStateException(
                        "Incomplete download (${formatSize(actualBytes)} of ${formatSize(expectedTotal)} received). Tap Resume to continue."
                    )
                }

                updateState(
                    DownloadTaskState(
                        id = id,
                        repoId = summary.repoId,
                        fileName = file.fileName,
                        bytesDownloaded = actualBytes,
                        totalBytes = expectedTotal.coerceAtLeast(actualBytes),
                        status = DownloadStatus.VERIFYING,
                        message = "Verifying GGUF integrity…",
                    )
                )

                val gguf = GgufInspector.inspectFile(partFile, summary.repoId, snapshot.totalRamMb)
                val shaActual = if (file.sha256Oid != null) {
                    GgufInspector.computeSha256(partFile) { frac ->
                        val pct = (frac * 100f).toInt().coerceIn(0, 100)
                        updateState(
                            DownloadTaskState(
                                id = id,
                                repoId = summary.repoId,
                                fileName = file.fileName,
                                bytesDownloaded = actualBytes,
                                totalBytes = expectedTotal.coerceAtLeast(actualBytes),
                                status = DownloadStatus.VERIFYING,
                                message = "Verifying file integrity ($pct%)…",
                            )
                        )
                    }
                } else null
                val shaOk = file.sha256Oid == null || shaActual.equals(file.sha256Oid, ignoreCase = true)

                if (!gguf.isValidGguf || !shaOk) {
                    partFile.delete()
                    val reason = if (!shaOk) "SHA-256 mismatch — file rejected for safety. Tap Retry to re-download." else gguf.compatibilityNote
                    throw IllegalStateException(reason)
                }

                moveOrCopyFile(partFile, finalFile)

                val entity = DownloadedModelEntity(
                    id = id,
                    repoId = summary.repoId,
                    fileName = file.fileName.substringAfterLast('/'),
                    localPath = finalFile.absolutePath,
                    sizeBytes = finalFile.length(),
                    sha256Expected = file.sha256Oid,
                    sha256Actual = shaActual,
                    format = "GGUF",
                    architecture = gguf.architecture,
                    quantization = gguf.quantization,
                    capability = summary.capability,
                    license = summary.license,
                    contextLength = 2048,
                    ggufVersion = gguf.version,
                    tensorCount = gguf.tensorCount,
                    isVerified = true,
                    estimatedRamMb = gguf.estimatedRamMb,
                    installedAtMs = System.currentTimeMillis(),
                    isLoaded = false,
                    compatibilityNote = gguf.compatibilityNote,
                )
                modelRepository.register(entity)

                updateState(
                    DownloadTaskState(
                        id = id,
                        repoId = summary.repoId,
                        fileName = file.fileName,
                        bytesDownloaded = finalFile.length(),
                        totalBytes = finalFile.length(),
                        status = DownloadStatus.COMPLETED,
                        message = "Installed — activating offline AI…",
                    )
                )

                // Automatically load & activate the downloaded offline model!
                runCatching { onModelInstalled?.invoke(entity) }

                updateState(
                    DownloadTaskState(
                        id = id,
                        repoId = summary.repoId,
                        fileName = file.fileName,
                        bytesDownloaded = finalFile.length(),
                        totalBytes = finalFile.length(),
                        status = DownloadStatus.COMPLETED,
                        message = "Ready to use offline.",
                    )
                )
                SanitizedLogger.i("HFDownload", "Installed ${summary.repoId}/${file.fileName} (${finalFile.length()} bytes)")
            } catch (e: CancellationException) {
                // Keep .part file if paused; UI calls pause or cancel explicitly
                throw e
            } catch (e: Exception) {
                val friendly = describeDownloadError(e)
                SanitizedLogger.e("HFDownload", "Download failed for ${summary.repoId}/${file.fileName}: $friendly", e)
                updateState(
                    DownloadTaskState(
                        id = id,
                        repoId = summary.repoId,
                        fileName = file.fileName,
                        bytesDownloaded = if (partFile.exists()) partFile.length() else 0L,
                        totalBytes = file.sizeBytes,
                        status = DownloadStatus.FAILED,
                        message = SecretRedactor.redact(friendly),
                    )
                )
            } finally {
                activeJobs.remove(id, job)
            }
        }
        val existing = activeJobs.putIfAbsent(id, job)
        if (existing == null || !existing.isActive) {
            if (existing != null) activeJobs[id] = job
            updateState(
                DownloadTaskState(
                    id = id,
                    repoId = summary.repoId,
                    fileName = file.fileName,
                    bytesDownloaded = if (partFile.exists()) partFile.length() else 0L,
                    totalBytes = file.sizeBytes,
                    status = DownloadStatus.QUEUED,
                    message = "Starting download…",
                )
            )
            runCatching { onDownloadStarted?.invoke() }
            job.start()
        } else {
            job.cancel()
        }
    }

    private suspend fun downloadWithTransientRetry(
        client: OkHttpClient,
        id: String,
        summary: HfModelSummary,
        file: HfGgufFile,
        partFile: File,
    ): TransferOutcome {
        val maxAttempts = 3
        var lastError: Exception? = null
        for (attempt in 1..maxAttempts) {
            currentCoroutineContext().ensureActive()
            try {
                return downloadWithResume(
                    client = client,
                    id = id,
                    summary = summary,
                    file = file,
                    partFile = partFile,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: java.io.IOException) {
                lastError = e
                if (attempt == maxAttempts) break
                val existing = if (partFile.exists()) partFile.length() else 0L
                val delayMs = attempt * 1_500L
                SanitizedLogger.w(
                    "HFDownload",
                    "Transient network error on attempt $attempt/$maxAttempts (${e.javaClass.simpleName}: ${e.message}); retrying from $existing B in ${delayMs}ms",
                )
                updateState(
                    DownloadTaskState(
                        id = id,
                        repoId = summary.repoId,
                        fileName = file.fileName,
                        bytesDownloaded = existing,
                        totalBytes = file.sizeBytes,
                        status = DownloadStatus.DOWNLOADING,
                        message = "Connection hiccup — retrying ($attempt/$maxAttempts)…",
                    )
                )
                kotlinx.coroutines.delay(delayMs)
            }
        }
        throw lastError ?: java.io.IOException("Download failed after $maxAttempts attempts.")
    }

    private suspend fun downloadWithResume(
        client: OkHttpClient,
        id: String,
        summary: HfModelSummary,
        file: HfGgufFile,
        partFile: File,
        allowFreshRetry: Boolean = true,
        includeAuth: Boolean = true,
    ): TransferOutcome {
        partFile.parentFile?.mkdirs()
        var existingBytes = if (partFile.exists()) partFile.length() else 0L
        if (file.sizeBytes > 0L && existingBytes > file.sizeBytes) {
            partFile.delete()
            existingBytes = 0L
        }

        // If the exact expected byte count is already present in .part, verify directly without issuing an invalid Range request.
        if (file.sizeBytes > 0L && existingBytes == file.sizeBytes) {
            return TransferOutcome(
                httpCode = 200,
                contentType = "application/octet-stream",
                expectedTotalBytes = file.sizeBytes,
                bytesOnDisk = existingBytes,
            )
        }

        // Turbo parallel multi-connection HTTP Range path (8x streams for large GGUF models)
        val chunkDir = confinedFile("${partFile.name}.chunks")
        val eligibleForParallel = chunkDir.exists() ||
            file.sizeBytes <= 0L ||
            file.sizeBytes >= com.example.domain.download.ParallelRangeDownloader.MIN_PARALLEL_FILE_BYTES
        if (eligibleForParallel && (existingBytes == 0L || chunkDir.exists())) {
            val token = if (includeAuth) tokenProvider()?.trim().orEmpty() else ""
            val headers = buildMap {
                put("User-Agent", USER_AGENT)
                if (token.isNotEmpty()) {
                    SecretRedactor.registerSecret(token)
                    put("Authorization", "Bearer $token")
                }
            }
            val parallelSucceeded = runCatching {
                com.example.domain.download.ParallelRangeDownloader.downloadFile(
                    client = client,
                    url = file.downloadUrl,
                    targetFile = partFile,
                    chunkDir = chunkDir,
                    headers = headers,
                    maxStreams = 8,
                    expectedTotalHint = file.sizeBytes,
                    firstBytesValidator = ::isGgufMagic,
                    onProgress = { tp ->
                        updateState(
                            DownloadTaskState(
                                id = id,
                                repoId = summary.repoId,
                                fileName = file.fileName,
                                bytesDownloaded = tp.bytesDownloaded,
                                totalBytes = tp.totalBytes,
                                status = DownloadStatus.DOWNLOADING,
                                message = tp.statusText,
                            )
                        )
                    },
                )
            }.onFailure { err ->
                if (err is CancellationException) throw err
                SanitizedLogger.w("HFDownload", "Parallel mode fell back to single stream: ${err.message}")
            }.getOrDefault(false)

            if (parallelSucceeded) {
                return TransferOutcome(
                    httpCode = 206,
                    contentType = "application/octet-stream",
                    expectedTotalBytes = if (file.sizeBytes > 0L) file.sizeBytes else partFile.length(),
                    bytesOnDisk = partFile.length(),
                )
            }
        }

        updateState(
            DownloadTaskState(
                id = id,
                repoId = summary.repoId,
                fileName = file.fileName,
                bytesDownloaded = existingBytes,
                totalBytes = file.sizeBytes,
                status = DownloadStatus.DOWNLOADING,
                message = if (existingBytes > 0L) "Resuming from ${formatSize(existingBytes)}…" else "Connecting…",
            )
        )

        val reqBuilder = Request.Builder()
            .url(file.downloadUrl)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "*/*")
            .header("Accept-Encoding", "identity")
            .get()
        if (existingBytes > 0L) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
        }
        val token = if (includeAuth) tokenProvider()?.trim().orEmpty() else ""
        if (token.isNotEmpty()) {
            SecretRedactor.registerSecret(token)
            reqBuilder.header("Authorization", "Bearer $token")
        }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val code = resp.code
            val contentType = resp.header("Content-Type").orEmpty()
            val contentRangeHeader = resp.header("Content-Range")
            val finalHost = resp.request.url.host
            SanitizedLogger.d(
                "HFDownload",
                "HTTP $code from $finalHost type=${contentType.ifBlank { "none" }} range=${contentRangeHeader ?: "none"} len=${resp.header("Content-Length") ?: "unknown"}",
            )

            // If user saved a stale/invalid HF token and the model is public/ungated, retry without auth header.
            if ((code == 401 || code == 403) && !summary.gated && token.isNotEmpty()) {
                SanitizedLogger.w("HFDownload", "HTTP $code with saved token on public model; retrying anonymously.")
                return downloadWithResume(
                    client = client,
                    id = id,
                    summary = summary,
                    file = file,
                    partFile = partFile,
                    allowFreshRetry = allowFreshRetry,
                    includeAuth = false,
                )
            }

            if (code == 416) {
                val remoteTotal = parseTotalFromContentRange(contentRangeHeader) ?: file.sizeBytes
                if (remoteTotal > 0L && existingBytes == remoteTotal && existingBytes >= MIN_GGUF_HEADER_BYTES) {
                    return TransferOutcome(
                        httpCode = code,
                        contentType = contentType,
                        expectedTotalBytes = remoteTotal,
                        bytesOnDisk = existingBytes,
                    )
                }
                if (allowFreshRetry) {
                    partFile.delete()
                    return downloadWithResume(
                        client = client,
                        id = id,
                        summary = summary,
                        file = file,
                        partFile = partFile,
                        allowFreshRetry = false,
                        includeAuth = includeAuth,
                    )
                }
                throw IllegalStateException("HTTP 416: Range could not be satisfied for resume. Please retry.")
            }

            if (code != 200 && code != 206) {
                val hint = when (code) {
                    401, 403 -> "Access denied ($code). Check if the model is gated or requires a Hugging Face token."
                    404 -> "Model file not found on server (HTTP 404)."
                    429 -> "Rate-limited by Hugging Face (HTTP 429). Wait a moment and retry."
                    in 500..599 -> "Server temporarily unavailable (HTTP $code). Please retry."
                    else -> "HTTP $code: ${SecretRedactor.redact(resp.message)}"
                }
                throw IllegalStateException(hint)
            }

            if (contentType.contains("text/html", ignoreCase = true) ||
                contentType.contains("application/json", ignoreCase = true)
            ) {
                throw IllegalStateException("Server returned $contentType instead of a GGUF binary (HTTP $code).")
            }

            val append = code == 206 && existingBytes > 0L
            if (code == 206) {
                val rangeStart = parseStartFromContentRange(contentRangeHeader)
                if (rangeStart != null && rangeStart != existingBytes) {
                    if (allowFreshRetry) {
                        partFile.delete()
                        return downloadWithResume(
                            client = client,
                            id = id,
                            summary = summary,
                            file = file,
                            partFile = partFile,
                            allowFreshRetry = false,
                            includeAuth = includeAuth,
                        )
                    }
                    throw IllegalStateException("Server returned unexpected byte range ($contentRangeHeader).")
                }
            }

            val body = resp.body ?: throw IllegalStateException("Empty download stream (HTTP $code).")
            val contentRangeTotal = parseTotalFromContentRange(contentRangeHeader)
            val total = when {
                contentRangeTotal != null && contentRangeTotal > 0L -> contentRangeTotal
                file.sizeBytes > 0L -> file.sizeBytes
                append && body.contentLength() > 0L -> existingBytes + body.contentLength()
                body.contentLength() > 0L -> body.contentLength()
                else -> 0L
            }

            var downloaded = if (append) existingBytes else 0L
            var lastEmitMs = 0L
            var lastSpeedMs = System.currentTimeMillis()
            var lastSpeedBytes = downloaded
            var smoothedBps = 0L
            var magicChecked = append
            var invalidMagic = false
            val magicBuf = ByteArray(4)
            var magicCount = 0

            FileOutputStream(partFile, append).use { out ->
                body.byteStream().use { input ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buf)
                        if (read <= 0) break

                        if (!magicChecked) {
                            val needed = (4 - magicCount).coerceAtMost(read)
                            System.arraycopy(buf, 0, magicBuf, magicCount, needed)
                            magicCount += needed
                            if (magicCount == 4) {
                                magicChecked = true
                                if (!isGgufMagic(magicBuf)) {
                                    invalidMagic = true
                                    break
                                }
                            }
                        }

                        out.write(buf, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs > 200L) {
                            val dt = (now - lastSpeedMs).coerceAtLeast(1L)
                            if (dt >= 350L || smoothedBps == 0L) {
                                val instant = ((downloaded - lastSpeedBytes).coerceAtLeast(0L) * 1000L) / dt
                                smoothedBps = if (smoothedBps == 0L) instant else ((smoothedBps * 6 + instant * 4) / 10)
                                lastSpeedMs = now
                                lastSpeedBytes = downloaded
                            }
                            lastEmitMs = now
                            updateState(
                                DownloadTaskState(
                                    id = id,
                                    repoId = summary.repoId,
                                    fileName = file.fileName,
                                    bytesDownloaded = downloaded,
                                    totalBytes = total,
                                    status = DownloadStatus.DOWNLOADING,
                                    message = com.example.domain.download.ParallelRangeDownloader.buildSpeedLabel(
                                        bytesPerSec = smoothedBps,
                                        remainingBytes = (total - downloaded).coerceAtLeast(0L),
                                        streams = 1,
                                    ),
                                )
                            )
                        }
                    }
                }
                if (!invalidMagic) {
                    out.flush()
                    runCatching { out.fd.sync() }
                }
            }

            if (invalidMagic) {
                partFile.delete()
                throw IllegalStateException(
                    "Response is not a valid GGUF binary (HTTP $code, type: ${contentType.ifBlank { "unknown" }})."
                )
            }

            val finalBytesOnDisk = if (partFile.exists()) partFile.length() else 0L
            return TransferOutcome(
                httpCode = code,
                contentType = contentType,
                expectedTotalBytes = total,
                bytesOnDisk = finalBytesOnDisk,
            )
        }
    }

    private fun moveOrCopyFile(source: File, destination: File) {
        if (destination.exists()) destination.delete()
        if (source.renameTo(destination)) return
        source.inputStream().use { input ->
            FileOutputStream(destination).use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
                output.flush()
                runCatching { output.fd.sync() }
            }
        }
        check(destination.exists() && destination.length() == source.length()) {
            "Could not finalize downloaded model file (${destination.length()} of ${source.length()} bytes written)."
        }
        source.delete()
    }

    internal companion object {
        const val USER_AGENT = "Freefall-Android/1.0"
        const val MIN_GGUF_HEADER_BYTES = 24L
        private val CONTENT_RANGE_TOTAL_REGEX = Regex("""bytes\s+(?:\d+-\d+|\*)/(\d+)""", RegexOption.IGNORE_CASE)
        private val CONTENT_RANGE_START_REGEX = Regex("""bytes\s+(\d+)-\d+/(?:\d+|\*)""", RegexOption.IGNORE_CASE)

        fun isGgufMagic(bytes: ByteArray): Boolean =
            bytes.size >= 4 &&
                bytes[0] == 'G'.code.toByte() &&
                bytes[1] == 'G'.code.toByte() &&
                bytes[2] == 'U'.code.toByte() &&
                bytes[3] == 'F'.code.toByte()

        fun parseTotalFromContentRange(header: String?): Long? =
            header?.let { CONTENT_RANGE_TOTAL_REGEX.find(it)?.groupValues?.get(1)?.toLongOrNull() }

        fun parseStartFromContentRange(header: String?): Long? =
            header?.let { CONTENT_RANGE_START_REGEX.find(it)?.groupValues?.get(1)?.toLongOrNull() }

        fun describeDownloadError(error: Throwable): String {
            val raw = error.message.orEmpty()
            return when (error) {
                is java.net.UnknownHostException ->
                    "Cannot reach huggingface.co (DNS/offline). Check Wi-Fi, mobile data, or private DNS and retry."
                is java.net.ConnectException ->
                    "Connection refused or blocked while contacting Hugging Face. Check network/VPN and retry."
                is java.net.SocketTimeoutException ->
                    "Connection timed out waiting for Hugging Face server. Tap Resume/Retry on a stronger connection."
                is javax.net.ssl.SSLException ->
                    "Secure HTTPS connection failed (${error.javaClass.simpleName}). Check device date/time or network proxy."
                is java.io.IOException ->
                    if (raw.contains("ENOSPC", ignoreCase = true) || raw.contains("No space left", ignoreCase = true)) {
                        "Device storage is full. Free up space and tap Resume."
                    } else {
                        "Network/storage error (${error.javaClass.simpleName}: ${raw.ifBlank { "connection interrupted" }})."
                    }
                else -> raw.ifBlank { "Download failed (${error.javaClass.simpleName})." }
            }
        }

        fun formatSize(bytes: Long): String = when {
            bytes >= 1024L * 1024L * 1024L -> String.format(java.util.Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
            bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }

    fun pauseDownload(id: String) {
        activeJobs[id]?.cancel()
        val existing = _downloads.value[id] ?: return
        updateState(existing.copy(status = DownloadStatus.PAUSED, message = "Paused (resumable)."))
    }

    fun pauseAllActive() {
        val activeIds = activeJobs.keys.toList()
        activeIds.forEach { pauseDownload(it) }
    }

    fun cancelDownload(summary: HfModelSummary, file: HfGgufFile) {
        val id = "${summary.repoId}::${file.fileName}"
        activeJobs[id]?.cancel()
        val safeName = safeFileName(summary.repoId, file.fileName)
        runCatching { confinedFile("$safeName.part").delete() }
        runCatching { confinedFile("$safeName.part.chunks").deleteRecursively() }
        val existing = _downloads.value[id]
        if (existing != null) {
            updateState(existing.copy(status = DownloadStatus.CANCELLED, bytesDownloaded = 0L, message = "Cancelled."))
        }
    }

    private fun updateState(state: DownloadTaskState) {
        _downloads.value = _downloads.value.toMutableMap().apply { put(state.id, state) }
    }
}
