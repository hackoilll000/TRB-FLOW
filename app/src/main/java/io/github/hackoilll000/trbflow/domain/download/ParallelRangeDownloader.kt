package io.github.hackoilll000.trbflow.domain.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong

data class ParallelDownloadProgress(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val activeConnections: Int,
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toDouble() / totalBytes).toFloat().coerceIn(0f, 1f) else 0f

    val etaSeconds: Long
        get() = if (speedBytesPerSec > 0L && totalBytes > downloadedBytes) {
            (totalBytes - downloadedBytes) / speedBytesPerSec
        } else {
            -1L
        }
}

class ParallelRangeDownloader(
    httpClient: OkHttpClient,
) {
    private val downloadClient: OkHttpClient = httpClient.newBuilder()
        .readTimeout(120, java.util.concurrent.TimeUnit.SECONDS)
        .writeTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun downloadFile(
        url: String,
        targetFile: File,
        expectedSha256: String? = null,
        maxConnections: Int = 2,
        onProgress: (ParallelDownloadProgress) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            targetFile.parentFile?.mkdirs()
            val partFile = File(targetFile.parentFile, "${targetFile.name}.part")
            val probe = probeRemoteFile(url)
            val resolvedUrl = probe.finalUrl.ifBlank { url }
            val totalBytes = probe.contentLength
            val supportsRange = probe.acceptsRanges && totalBytes > 4_000_000L

            val downloadedCounter = AtomicLong(0L)
            val startTime = System.currentTimeMillis()
            val connections = if (supportsRange) maxConnections.coerceIn(1, 2) else 1

            fun emitProgress() {
                val now = System.currentTimeMillis()
                val elapsedMs = (now - startTime).coerceAtLeast(250L)
                val done = downloadedCounter.get()
                val speed = (done * 1000L) / elapsedMs
                onProgress(
                    ParallelDownloadProgress(
                        downloadedBytes = done,
                        totalBytes = totalBytes,
                        speedBytesPerSec = speed,
                        activeConnections = connections,
                    )
                )
            }

            if (connections == 1 || totalBytes <= 0L) {
                downloadSingleStream(
                    url = resolvedUrl,
                    expectedTotalBytes = totalBytes,
                    partFile = partFile,
                    resumeAllowed = probe.acceptsRanges,
                    downloadedCounter = downloadedCounter,
                    onTick = ::emitProgress,
                )
            } else {
                val chunkedOk = runCatching {
                    // Clean any stale partial file from an interrupted attempt before chunking
                    if (partFile.exists()) partFile.delete()
                    RandomAccessFile(partFile, "rw").use { raf ->
                        raf.setLength(totalBytes)
                    }
                    val chunkSize = totalBytes / connections
                    coroutineScope {
                        (0 until connections).map { index ->
                            val start = index * chunkSize
                            val end = if (index == connections - 1) totalBytes - 1L else (start + chunkSize - 1L)
                            async(Dispatchers.IO) {
                                downloadChunkWithRetry(
                                    url = resolvedUrl,
                                    partFile = partFile,
                                    startByte = start,
                                    endByte = end,
                                    downloadedCounter = downloadedCounter,
                                    onTick = ::emitProgress,
                                )
                            }
                        }.awaitAll()
                    }
                    true
                }.getOrDefault(false)

                if (!chunkedOk) {
                    if (partFile.exists()) partFile.delete()
                    downloadedCounter.set(0L)
                    downloadSingleStream(
                        url = resolvedUrl,
                        expectedTotalBytes = totalBytes,
                        partFile = partFile,
                        resumeAllowed = false,
                        downloadedCounter = downloadedCounter,
                        onTick = ::emitProgress,
                    )
                }
            }

            if (partFile.exists()) {
                if (targetFile.exists()) targetFile.delete()
                check(partFile.renameTo(targetFile)) { "Failed to finalize ${targetFile.name}" }
            }

            val actualSha = computeSha256(targetFile)
            if (!expectedSha256.isNullOrBlank() && !actualSha.equals(expectedSha256, ignoreCase = true)) {
                targetFile.delete()
                error("SHA-256 verification failed for ${targetFile.name}")
            }
            actualSha
        }
    }

    private data class RemoteProbe(
        val finalUrl: String,
        val contentLength: Long,
        val acceptsRanges: Boolean,
    )

    private fun probeRemoteFile(url: String): RemoteProbe {
        // Use single GET Range: bytes=0-0 (avoids S3/CDN 403/405 rejections on HEAD and resolves redirects)
        val rangeReq = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Range", "bytes=0-0")
            .get()
            .build()
        return runCatching {
            downloadClient.newCall(rangeReq).execute().use { resp ->
                val resolved = resp.request.url.toString()
                val cr = resp.header("Content-Range")
                val total = cr?.substringAfter('/')?.toLongOrNull()
                    ?: resp.header("X-Linked-Size")?.toLongOrNull()
                    ?: resp.header("Content-Length")?.toLongOrNull()
                    ?: -1L
                val accepts = resp.code == 206 ||
                    resp.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
                RemoteProbe(resolved, total, accepts)
            }
        }.getOrElse {
            RemoteProbe(url, -1L, false)
        }
    }

    private suspend fun downloadChunkWithRetry(
        url: String,
        partFile: File,
        startByte: Long,
        endByte: Long,
        downloadedCounter: AtomicLong,
        onTick: () -> Unit,
    ) {
        var attempt = 0
        var offset = startByte
        var lastError: Throwable? = null
        while (attempt < 3 && offset <= endByte) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Range", "bytes=$offset-$endByte")
                    .get()
                    .build()
                downloadClient.newCall(req).execute().use { resp ->
                    check(resp.isSuccessful) { "HTTP ${resp.code} while downloading chunk" }
                    val body = resp.body ?: error("Empty response body")
                    RandomAccessFile(partFile, "rw").use { raf ->
                        raf.seek(offset)
                        val buf = ByteArray(64 * 1024)
                        var lastUiUpdate = 0L
                        body.byteStream().use { input ->
                            while (currentCoroutineContext().isActive) {
                                val read = input.read(buf)
                                if (read == -1) break
                                raf.write(buf, 0, read)
                                offset += read
                                downloadedCounter.addAndGet(read.toLong())
                                val now = System.currentTimeMillis()
                                if (now - lastUiUpdate > 220L) {
                                    lastUiUpdate = now
                                    onTick()
                                }
                            }
                        }
                    }
                }
                onTick()
                return
            } catch (t: Throwable) {
                lastError = t
                attempt++
                kotlinx.coroutines.delay(500L * attempt)
            }
        }
        if (offset <= endByte) {
            throw lastError ?: IllegalStateException("Chunk download aborted at $offset")
        }
    }

    private suspend fun downloadSingleStream(
        url: String,
        expectedTotalBytes: Long,
        partFile: File,
        resumeAllowed: Boolean,
        downloadedCounter: AtomicLong,
        onTick: () -> Unit,
    ) {
        val rawExisting = if (resumeAllowed && partFile.exists()) partFile.length() else 0L
        val existingBytes = if (expectedTotalBytes > 0L && rawExisting >= expectedTotalBytes) {
            partFile.delete()
            0L
        } else {
            rawExisting
        }
        downloadedCounter.set(existingBytes)
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
        if (existingBytes > 0L) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
        }
        downloadClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (resp.code == 416 && partFile.exists()) {
                partFile.delete()
                downloadedCounter.set(0L)
                error("Reset stale partial download; please retry.")
            }
            check(resp.isSuccessful) { "HTTP ${resp.code} while downloading ${partFile.name}" }
            val append = existingBytes > 0L && resp.code == 206
            if (!append && partFile.exists()) {
                partFile.delete()
                downloadedCounter.set(0L)
            }
            val body = resp.body ?: error("Empty response body")
            RandomAccessFile(partFile, "rw").use { raf ->
                if (append) raf.seek(existingBytes) else raf.setLength(0L)
                val buf = ByteArray(64 * 1024)
                var lastUiUpdate = 0L
                body.byteStream().use { input ->
                    while (currentCoroutineContext().isActive) {
                        val read = input.read(buf)
                        if (read == -1) break
                        raf.write(buf, 0, read)
                        downloadedCounter.addAndGet(read.toLong())
                        val now = System.currentTimeMillis()
                        if (now - lastUiUpdate > 220L) {
                            lastUiUpdate = now
                            onTick()
                        }
                    }
                }
            }
        }
        onTick()
    }

    companion object {
        private const val USER_AGENT = "TRB-Flow-Android/1.0"

        fun computeSha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(64 * 1024)
            file.inputStream().use { input ->
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    md.update(buf, 0, read)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
