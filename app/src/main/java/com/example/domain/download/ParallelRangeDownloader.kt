package com.example.domain.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

data class ByteRange(
    val index: Int,
    val start: Long,
    val end: Long,
) {
    val length: Long get() = (end - start) + 1L
}

data class ProbeResult(
    val finalUrl: String,
    val totalBytes: Long,
    val supportsRanges: Boolean,
    val httpCode: Int,
    val contentType: String,
)

data class TurboProgress(
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val bytesPerSecond: Long,
    val activeStreams: Int,
    val statusText: String,
)

/**
 * Multi-connection parallel HTTP Range downloader (HTTP/2 + HTTP/1.1 connection pooling,
 * 256 KB stream buffers, per-chunk crash-safe resume, exponential backoff retries,
 * and zero-copy FileChannel merge) engineered to saturate full available bandwidth.
 */
object ParallelRangeDownloader {

    private const val STREAM_BUFFER_BYTES = 256 * 1024
    const val MIN_PARALLEL_FILE_BYTES = 8L * 1024L * 1024L
    private const val LARGE_FILE_THRESHOLD_BYTES = 64L * 1024L * 1024L
    private const val MAX_CHUNK_RETRIES = 3

    private val CONTENT_RANGE_TOTAL_REGEX = Regex("""bytes\s+(?:\d+-\d+|\*)/(\d+)""", RegexOption.IGNORE_CASE)

    /** Builds a high-throughput OkHttpClient tuned for parallel CDN range transfers. */
    fun createTurboClient(baseClient: OkHttpClient): OkHttpClient {
        val dispatcher = Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 16
        }
        return baseClient.newBuilder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /** Probes final CDN redirect URL, total size, and byte-range support using a 1-byte Range GET. */
    fun probe(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): ProbeResult {
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Accept", "*/*")
            .header("Accept-Encoding", "identity")
            .header("Range", "bytes=0-0")
            .get()
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val finalUrl = resp.request.url.toString()
            val code = resp.code
            val contentType = resp.header("Content-Type").orEmpty()
            val contentRangeTotal = parseTotalFromContentRange(resp.header("Content-Range"))
            val lenHeader = resp.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L }
            val totalBytes = when {
                contentRangeTotal != null && contentRangeTotal > 0L -> contentRangeTotal
                code == 200 && lenHeader != null -> lenHeader
                else -> -1L
            }
            val supportsRanges = (code == 206 && totalBytes > 0L) ||
                (resp.header("Accept-Ranges")?.equals("bytes", ignoreCase = true) == true && totalBytes > 0L)
            return ProbeResult(
                finalUrl = finalUrl,
                totalBytes = totalBytes,
                supportsRanges = supportsRanges,
                httpCode = code,
                contentType = contentType,
            )
        }
    }

    /**
     * Computes contiguous, non-overlapping byte ranges across `parallelStreams` chunks.
     */
    fun computeChunkRanges(totalBytes: Long, parallelStreams: Int): List<ByteRange> {
        if (totalBytes <= 0L) return emptyList()
        val count = parallelStreams.coerceIn(1, 16)
        val chunkSize = totalBytes / count
        if (chunkSize <= 0L) return listOf(ByteRange(0, 0L, totalBytes - 1L))
        return (0 until count).map { idx ->
            val start = idx * chunkSize
            val end = if (idx == count - 1) totalBytes - 1L else (start + chunkSize - 1L)
            ByteRange(index = idx, start = start, end = end)
        }
    }

    fun recommendedStreams(totalBytes: Long, maxStreams: Int = 8): Int = when {
        totalBytes >= LARGE_FILE_THRESHOLD_BYTES -> maxStreams.coerceIn(1, 8)
        totalBytes >= MIN_PARALLEL_FILE_BYTES -> minOf(4, maxStreams).coerceAtLeast(1)
        else -> 1
    }

    /**
     * Downloads `url` into `targetFile` using parallel HTTP Range workers when supported.
     * Chunks live inside `<chunkDir>` so interrupted transfers resume per chunk.
     * Returns true if parallel mode was used, false if single-stream fallback was used.
     */
    suspend fun downloadFile(
        client: OkHttpClient,
        url: String,
        targetFile: File,
        chunkDir: File,
        headers: Map<String, String> = emptyMap(),
        maxStreams: Int = 8,
        expectedTotalHint: Long = -1L,
        firstBytesValidator: ((ByteArray) -> Boolean)? = null,
        onProgress: (TurboProgress) -> Unit,
    ): Boolean {
        val probe = runCatching { probe(client, url, headers) }.getOrNull()
        val effectiveTotal = probe?.totalBytes?.takeIf { it > 0L } ?: expectedTotalHint
        val effectiveUrl = probe?.finalUrl ?: url

        if (probe != null && probe.httpCode in listOf(401, 403, 404, 429)) {
            throw IOException("HTTP ${probe.httpCode}: Server rejected download probe.")
        }
        if (probe != null &&
            (probe.contentType.contains("text/html", ignoreCase = true) ||
                probe.contentType.contains("application/json", ignoreCase = true))
        ) {
            throw IOException("Server returned ${probe.contentType} instead of a binary file.")
        }

        val streams = if (probe?.supportsRanges == true && effectiveTotal >= MIN_PARALLEL_FILE_BYTES) {
            recommendedStreams(effectiveTotal, maxStreams)
        } else {
            1
        }

        if (streams <= 1) {
            return false
        }

        chunkDir.mkdirs()
        val ranges = computeChunkRanges(effectiveTotal, streams)
        val totalDownloaded = AtomicLong(0L)
        val lastEmitMs = AtomicLong(0L)
        val startMs = System.currentTimeMillis()
        var lastSpeedSampleMs = startMs
        var lastSpeedSampleBytes = 0L
        var smoothedBps = 0L

        // Sum any already-downloaded chunk bytes (crash-safe resume)
        var initialBytes = 0L
        for (r in ranges) {
            val f = File(chunkDir, "chunk_${r.index}.part")
            if (f.exists()) {
                val len = f.length()
                if (len > r.length) f.delete() else initialBytes += len
            }
        }
        totalDownloaded.set(initialBytes)
        lastSpeedSampleBytes = initialBytes

        val lock = Any()
        fun maybeEmit(force: Boolean = false) {
            val now = System.currentTimeMillis()
            val prev = lastEmitMs.get()
            if (!force && now - prev < 180L) return
            if (!force && !lastEmitMs.compareAndSet(prev, now)) return
            val bytes = totalDownloaded.get().coerceAtMost(effectiveTotal)
            val bps = synchronized(lock) {
                val dtMs = (now - lastSpeedSampleMs).coerceAtLeast(1L)
                if (dtMs >= 350L || smoothedBps == 0L) {
                    val delta = (bytes - lastSpeedSampleBytes).coerceAtLeast(0L)
                    val instant = (delta * 1000L) / dtMs
                    smoothedBps = if (smoothedBps == 0L) instant else ((smoothedBps * 6 + instant * 4) / 10)
                    lastSpeedSampleMs = now
                    lastSpeedSampleBytes = bytes
                }
                smoothedBps
            }
            val remaining = (effectiveTotal - bytes).coerceAtLeast(0L)
            onProgress(
                TurboProgress(
                    bytesDownloaded = bytes,
                    totalBytes = effectiveTotal,
                    bytesPerSecond = bps,
                    activeStreams = streams,
                    statusText = buildSpeedLabel(bps, remaining, streams),
                )
            )
        }

        maybeEmit(force = true)

        coroutineScope {
            ranges.map { range ->
                async(Dispatchers.IO) {
                    downloadChunkWithRetry(
                        client = client,
                        url = effectiveUrl,
                        headers = headers,
                        range = range,
                        chunkFile = File(chunkDir, "chunk_${range.index}.part"),
                        totalDownloaded = totalDownloaded,
                        firstBytesValidator = if (range.index == 0) firstBytesValidator else null,
                        onBytesAdded = { maybeEmit(false) },
                    )
                }
            }.awaitAll()
        }

        currentCoroutineContext().ensureActive()
        maybeEmit(force = true)

        // Zero-copy FileChannel merge into targetFile
        targetFile.parentFile?.mkdirs()
        FileOutputStream(targetFile, false).use { out ->
            val outChannel = out.channel
            var position = 0L
            for (range in ranges) {
                val cf = File(chunkDir, "chunk_${range.index}.part")
                if (!cf.exists() || cf.length() != range.length) {
                    throw IOException("Chunk ${range.index} incomplete (${cf.length()} of ${range.length} bytes).")
                }
                FileInputStream(cf).use { input ->
                    val inChannel = input.channel
                    var transferred = 0L
                    while (transferred < range.length) {
                        val count = inChannel.transferTo(transferred, range.length - transferred, outChannel)
                        if (count <= 0L) break
                        transferred += count
                    }
                    position += transferred
                }
            }
            out.flush()
            runCatching { out.fd.sync() }
        }

        if (targetFile.length() != effectiveTotal) {
            throw IOException("Merged file size mismatch (${targetFile.length()} of $effectiveTotal bytes).")
        }
        chunkDir.deleteRecursively()
        return true
    }

    private suspend fun downloadChunkWithRetry(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String>,
        range: ByteRange,
        chunkFile: File,
        totalDownloaded: AtomicLong,
        firstBytesValidator: ((ByteArray) -> Boolean)?,
        onBytesAdded: () -> Unit,
    ) {
        var lastErr: Exception? = null
        for (attempt in 1..MAX_CHUNK_RETRIES) {
            currentCoroutineContext().ensureActive()
            var existing = if (chunkFile.exists()) chunkFile.length() else 0L
            if (existing > range.length) {
                chunkFile.delete()
                totalDownloaded.addAndGet(-existing)
                existing = 0L
            }
            if (existing == range.length) return

            val reqStart = range.start + existing
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Accept", "*/*")
                .header("Accept-Encoding", "identity")
                .header("Range", "bytes=$reqStart-${range.end}")
                .get()
            headers.forEach { (k, v) -> reqBuilder.header(k, v) }

            try {
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.code != 206) {
                        throw IOException("Expected HTTP 206 for chunk ${range.index}, got ${resp.code}.")
                    }
                    val body = resp.body ?: throw IOException("Empty body for chunk ${range.index}.")
                    val append = existing > 0L
                    var magicChecked = append || firstBytesValidator == null
                    val magicBuf = ByteArray(4)
                    var magicCount = 0

                    FileOutputStream(chunkFile, append).use { out ->
                        body.byteStream().use { input ->
                            val buf = ByteArray(STREAM_BUFFER_BYTES)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buf)
                                if (read <= 0) break

                                if (!magicChecked && firstBytesValidator != null) {
                                    val needed = (4 - magicCount).coerceAtMost(read)
                                    System.arraycopy(buf, 0, magicBuf, magicCount, needed)
                                    magicCount += needed
                                    if (magicCount == 4) {
                                        magicChecked = true
                                        if (!firstBytesValidator(magicBuf)) {
                                            chunkFile.delete()
                                            throw IllegalStateException("Response failed binary header check.")
                                        }
                                    }
                                }

                                out.write(buf, 0, read)
                                totalDownloaded.addAndGet(read.toLong())
                                onBytesAdded()
                            }
                        }
                        out.flush()
                    }
                }
                if (chunkFile.length() == range.length) return
                throw IOException("Chunk ${range.index} ended early (${chunkFile.length()}/${range.length} B).")
            } catch (ce: CancellationException) {
                throw ce
            } catch (ise: IllegalStateException) {
                throw ise
            } catch (e: IOException) {
                lastErr = e
                if (attempt == MAX_CHUNK_RETRIES) break
                delay(attempt * 900L)
            }
        }
        throw lastErr ?: IOException("Chunk ${range.index} failed after $MAX_CHUNK_RETRIES attempts.")
    }

    fun parseTotalFromContentRange(header: String?): Long? =
        header?.let { CONTENT_RANGE_TOTAL_REGEX.find(it)?.groupValues?.get(1)?.toLongOrNull() }

    fun formatSpeed(bytesPerSec: Long): String = when {
        bytesPerSec >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB/s", bytesPerSec / (1024.0 * 1024.0))
        bytesPerSec >= 1024L -> String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1024.0)
        bytesPerSec > 0L -> "$bytesPerSec B/s"
        else -> "measuring…"
    }

    fun formatEta(remainingBytes: Long, bytesPerSec: Long): String {
        if (bytesPerSec <= 0L || remainingBytes <= 0L) return ""
        val sec = (remainingBytes / bytesPerSec).coerceAtLeast(1L)
        return when {
            sec >= 3600L -> "${sec / 3600L}h ${(sec % 3600L) / 60L}m left"
            sec >= 60L -> "${sec / 60L}m ${sec % 60L}s left"
            else -> "${sec}s left"
        }
    }

    fun buildSpeedLabel(bytesPerSec: Long, remainingBytes: Long, streams: Int): String {
        val speed = formatSpeed(bytesPerSec)
        val eta = formatEta(remainingBytes, bytesPerSec)
        val streamTag = if (streams > 1) "${streams}x turbo" else "direct"
        return buildString {
            append(streamTag)
            append(" · ")
            append(speed)
            if (eta.isNotEmpty()) {
                append(" · ")
                append(eta)
            }
        }
    }
}
