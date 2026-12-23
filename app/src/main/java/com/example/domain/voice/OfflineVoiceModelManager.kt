package com.example.domain.voice

import android.content.Context
import com.example.core.logging.SanitizedLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipInputStream

data class OfflineVoicePack(
    val id: String,
    val displayName: String,
    val languageTag: String,
    val subtitle: String,
    val badge: String,
    val sizeLabel: String,
    val expectedZipBytes: Long,
    val archiveName: String,
    val downloadUrl: String,
)

enum class VoicePackStatus {
    NOT_INSTALLED,
    DOWNLOADING,
    EXTRACTING,
    READY,
    FAILED,
}

data class VoicePackState(
    val packId: String,
    val status: VoicePackStatus = VoicePackStatus.NOT_INSTALLED,
    val progress: Float = 0f,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val localDirPath: String? = null,
    val message: String = "",
)

/**
 * Manages 1-click download, Zip-Slip-safe extraction, validation, and selection of
 * real offline Vosk acoustic speech-to-text model packs stored inside private app storage.
 *
 * Pure data models only (zero dynamic code loading / .so / .dex / .jar downloads).
 * Attribution: Vosk models by Alpha Cephei (Apache 2.0 License).
 */
class OfflineVoiceModelManager(
    private val context: Context,
    private val baseClient: OkHttpClient,
    private val onPackReady: (suspend (OfflineVoicePack) -> Unit)? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val rootDir: File get() = File(context.filesDir, "vosk_models").apply { mkdirs() }
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val downloadClient: OkHttpClient by lazy {
        com.example.domain.download.ParallelRangeDownloader.createTurboClient(baseClient)
    }

    private val _states = MutableStateFlow<Map<String, VoicePackState>>(emptyMap())
    val states: StateFlow<Map<String, VoicePackState>> = _states.asStateFlow()

    init {
        refreshInstalledPacks()
    }

    fun refreshInstalledPacks() {
        val updated = LinkedHashMap<String, VoicePackState>()
        for (pack in CATALOG) {
            val existing = _states.value[pack.id]
            if (existing != null &&
                (existing.status == VoicePackStatus.DOWNLOADING || existing.status == VoicePackStatus.EXTRACTING)
            ) {
                updated[pack.id] = existing
                continue
            }
            val dir = File(rootDir, pack.id)
            val modelRoot = findModelRoot(dir)
            if (modelRoot != null) {
                updated[pack.id] = VoicePackState(
                    packId = pack.id,
                    status = VoicePackStatus.READY,
                    progress = 1f,
                    localDirPath = modelRoot.absolutePath,
                    message = "Ready offline (${pack.sizeLabel})",
                )
            } else {
                updated[pack.id] = existing?.takeIf { it.status == VoicePackStatus.FAILED }
                    ?: VoicePackState(packId = pack.id, status = VoicePackStatus.NOT_INSTALLED)
            }
        }
        _states.value = updated
    }

    fun getInstalledModelPath(preferredPackId: String? = null): Pair<OfflineVoicePack, File>? {
        val ordered = buildList {
            if (!preferredPackId.isNullOrBlank()) {
                CATALOG.firstOrNull { it.id == preferredPackId }?.let { add(it) }
            }
            CATALOG.forEach { if (none { ex -> ex.id == it.id }) add(it) }
        }
        for (pack in ordered) {
            val root = findModelRoot(File(rootDir, pack.id))
            if (root != null) return pack to root
        }
        return null
    }

    fun startDownload(pack: OfflineVoicePack) {
        if (activeJobs[pack.id]?.isActive == true) return
        val job = scope.launch {
            val tmpZip = File(rootDir, ".tmp_${pack.id}.zip")
            val tmpExtract = File(rootDir, ".tmp_extract_${pack.id}")
            val finalDir = File(rootDir, pack.id)
            try {
                updateState(pack.id) {
                    it.copy(
                        status = VoicePackStatus.DOWNLOADING,
                        progress = 0f,
                        bytesDownloaded = 0L,
                        totalBytes = pack.expectedZipBytes,
                        message = "Connecting to voice model server…",
                    )
                }

                val chunkDir = File(rootDir, ".chunks_${pack.id}")
                val parallelOk = runCatching {
                    com.example.domain.download.ParallelRangeDownloader.downloadFile(
                        client = downloadClient,
                        url = pack.downloadUrl,
                        targetFile = tmpZip,
                        chunkDir = chunkDir,
                        headers = mapOf("User-Agent" to "Freefall-Android/1.0"),
                        maxStreams = 4,
                        expectedTotalHint = pack.expectedZipBytes,
                        onProgress = { tp ->
                            val prog = if (tp.totalBytes > 0L) (tp.bytesDownloaded.toFloat() / tp.totalBytes.toFloat()).coerceIn(0f, 0.94f) else 0f
                            updateState(pack.id) {
                                it.copy(
                                    status = VoicePackStatus.DOWNLOADING,
                                    progress = prog,
                                    bytesDownloaded = tp.bytesDownloaded,
                                    totalBytes = tp.totalBytes,
                                    message = tp.statusText,
                                )
                            }
                        },
                    )
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    SanitizedLogger.w("VoicePack", "Parallel download fallback for ${pack.id}: ${err.message}")
                }.getOrDefault(false)

                if (!parallelOk) {
                    val req = Request.Builder()
                        .url(pack.downloadUrl)
                        .header("User-Agent", "Freefall-Android/1.0")
                        .build()

                    downloadClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            throw IllegalStateException("Server returned HTTP ${resp.code} while downloading ${pack.displayName}.")
                        }
                        val body = resp.body ?: throw IllegalStateException("Empty download response.")
                        val total = body.contentLength().takeIf { it > 0L } ?: pack.expectedZipBytes
                        var downloaded = 0L
                        var lastEmitMs = 0L
                        var lastSpeedMs = System.currentTimeMillis()
                        var lastSpeedBytes = 0L
                        var smoothedBps = 0L

                        tmpZip.parentFile?.mkdirs()
                        body.byteStream().use { input ->
                            FileOutputStream(tmpZip).use { output ->
                                val buf = ByteArray(128 * 1024)
                                while (true) {
                                    val read = input.read(buf)
                                    if (read < 0) break
                                    output.write(buf, 0, read)
                                    downloaded += read
                                    val now = System.currentTimeMillis()
                                    if (now - lastEmitMs > 180L || downloaded >= total) {
                                        val dt = (now - lastSpeedMs).coerceAtLeast(1L)
                                        if (dt >= 350L || smoothedBps == 0L) {
                                            val instant = ((downloaded - lastSpeedBytes).coerceAtLeast(0L) * 1000L) / dt
                                            smoothedBps = if (smoothedBps == 0L) instant else ((smoothedBps * 6 + instant * 4) / 10)
                                            lastSpeedMs = now
                                            lastSpeedBytes = downloaded
                                        }
                                        lastEmitMs = now
                                        val prog = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 0.94f) else 0f
                                        updateState(pack.id) {
                                            it.copy(
                                                status = VoicePackStatus.DOWNLOADING,
                                                progress = prog,
                                                bytesDownloaded = downloaded,
                                                totalBytes = total,
                                                message = com.example.domain.download.ParallelRangeDownloader.buildSpeedLabel(
                                                    bytesPerSec = smoothedBps,
                                                    remainingBytes = (total - downloaded).coerceAtLeast(0L),
                                                    streams = 1,
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                chunkDir.deleteRecursively()

                if (tmpZip.length() < 1_000_000L) {
                    throw IllegalStateException("Downloaded voice pack is incomplete (${tmpZip.length()} bytes).")
                }

                updateState(pack.id) {
                    it.copy(
                        status = VoicePackStatus.EXTRACTING,
                        progress = 0.95f,
                        message = "Unpacking & verifying voice model…",
                    )
                }

                tmpExtract.deleteRecursively()
                tmpExtract.mkdirs()
                extractZipSafely(tmpZip, tmpExtract, maxExtractedBytes = MAX_EXTRACTED_BYTES)

                val verifiedRoot = findModelRoot(tmpExtract)
                    ?: throw IllegalStateException("Downloaded archive did not contain a valid Vosk speech model (missing am/conf/graph).")

                finalDir.deleteRecursively()
                if (!verifiedRoot.renameTo(finalDir)) {
                    // Fallback copy if rename crosses directories
                    verifiedRoot.copyRecursively(finalDir, overwrite = true)
                    tmpExtract.deleteRecursively()
                }
                tmpZip.delete()
                tmpExtract.deleteRecursively()

                val finalRoot = findModelRoot(finalDir) ?: finalDir
                updateState(pack.id) {
                    it.copy(
                        status = VoicePackStatus.READY,
                        progress = 1f,
                        localDirPath = finalRoot.absolutePath,
                        message = "Ready offline (${pack.sizeLabel})",
                    )
                }
                SanitizedLogger.i("VoicePack", "Installed offline voice pack ${pack.id} at ${finalRoot.name}")
                onPackReady?.invoke(pack)
            } catch (ce: CancellationException) {
                tmpZip.delete()
                tmpExtract.deleteRecursively()
                updateState(pack.id) {
                    it.copy(status = VoicePackStatus.NOT_INSTALLED, progress = 0f, message = "Cancelled")
                }
            } catch (e: Exception) {
                tmpZip.delete()
                tmpExtract.deleteRecursively()
                val msg = e.message ?: "Voice pack download failed."
                SanitizedLogger.e("VoicePack", "Failed downloading ${pack.id}: $msg", e)
                updateState(pack.id) {
                    it.copy(status = VoicePackStatus.FAILED, progress = 0f, message = msg)
                }
            } finally {
                activeJobs.remove(pack.id)
            }
        }
        activeJobs[pack.id] = job
    }

    fun cancelDownload(packId: String) {
        activeJobs.remove(packId)?.cancel()
    }

    fun deletePack(packId: String): Boolean {
        cancelDownload(packId)
        val ok = File(rootDir, packId).deleteRecursively()
        File(rootDir, ".tmp_${packId}.zip").delete()
        File(rootDir, ".tmp_extract_${packId}").deleteRecursively()
        File(rootDir, ".chunks_${packId}").deleteRecursively()
        updateState(packId) {
            VoicePackState(packId = packId, status = VoicePackStatus.NOT_INSTALLED)
        }
        return ok
    }

    private fun updateState(packId: String, transform: (VoicePackState) -> VoicePackState) {
        _states.update { map ->
            val current = map[packId] ?: VoicePackState(packId = packId)
            LinkedHashMap(map).apply { put(packId, transform(current)) }
        }
    }

    companion object {
        private const val MAX_EXTRACTED_BYTES = 350L * 1024L * 1024L // 350 MB zip-bomb cap

        val CATALOG: List<OfflineVoicePack> = listOf(
            OfflineVoicePack(
                id = "en_in",
                displayName = "English (India) · Hinglish",
                languageTag = "en-IN",
                subtitle = "Fast offline voice-to-text tuned for Indian English & everyday commands",
                badge = "RECOMMENDED",
                sizeLabel = "36 MB",
                expectedZipBytes = 37_500_000L,
                archiveName = "vosk-model-small-en-in-0.4.zip",
                downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-en-in-0.4.zip",
            ),
            OfflineVoicePack(
                id = "hi_in",
                displayName = "Hindi (हिन्दी)",
                languageTag = "hi-IN",
                subtitle = "Offline Hindi speech recognition for hands-free mobile commands",
                badge = "HINDI",
                sizeLabel = "42 MB",
                expectedZipBytes = 44_000_000L,
                archiveName = "vosk-model-small-hi-0.22.zip",
                downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip",
            ),
            OfflineVoicePack(
                id = "en_us",
                displayName = "English (US)",
                languageTag = "en-US",
                subtitle = "Compact offline US English acoustic model for fast command dispatch",
                badge = "LIGHTWEIGHT",
                sizeLabel = "40 MB",
                expectedZipBytes = 41_200_000L,
                archiveName = "vosk-model-small-en-us-0.15.zip",
                downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip",
            ),
        )

        /** Checks whether a directory contains the core Kaldi/Vosk subfolders (`am`, `conf`, `graph`). */
        fun isValidVoskModelDir(dir: File): Boolean {
            if (!dir.isDirectory) return false
            return File(dir, "am").isDirectory &&
                File(dir, "conf").isDirectory &&
                File(dir, "graph").isDirectory
        }

        /** Finds either `dir` itself or a single nested child directory matching Vosk layout. */
        fun findModelRoot(dir: File): File? {
            if (!dir.isDirectory) return null
            if (isValidVoskModelDir(dir)) return dir
            val children = dir.listFiles()?.filter { it.isDirectory } ?: return null
            return children.firstOrNull { isValidVoskModelDir(it) }
        }

        /**
         * Zip-Slip-hardened archive extractor with total uncompressed byte limit.
         */
        fun extractZipSafely(zipFile: File, destDir: File, maxExtractedBytes: Long = MAX_EXTRACTED_BYTES) {
            val destCanonical = destDir.canonicalPath + File.separator
            var totalBytes = 0L
            val buffer = ByteArray(16 * 1024)

            ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val outFile = File(destDir, entry.name)
                    val outCanonical = outFile.canonicalPath
                    if (!outCanonical.startsWith(destCanonical) && outCanonical != destDir.canonicalPath) {
                        throw SecurityException("Blocked unsafe archive path entry: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            while (true) {
                                val count = zis.read(buffer)
                                if (count < 0) break
                                totalBytes += count
                                if (totalBytes > maxExtractedBytes) {
                                    throw IllegalStateException("Voice archive exceeded safe extraction size limit.")
                                }
                                fos.write(buffer, 0, count)
                            }
                        }
                    }
                    zis.closeEntry()
                }
            }
        }

        /** Extracts `"text"` or `"partial"` cleanly from Vosk JSON hypothesis payloads. */
        fun parseVoskJsonText(json: String?, key: String = "text"): String {
            if (json.isNullOrBlank()) return ""
            return runCatching {
                JSONObject(json).optString(key, "").trim()
            }.getOrDefault("")
        }

        val DEFAULT_WAKE_WORDS: List<String> = listOf("fire", "ops", "trb", "teddy")

        fun normalizeWakeWords(words: List<String>): List<String> =
            words.map { it.trim().lowercase().replace(",", " ").replace(Regex("""\s+"""), " ").trim() }
                .filter { it.length >= 2 }
                .distinct()

        /**
         * If wake word is enabled, strips any matching configured wake word (plus "hey/ok/hi <word>"
         * variants) and returns the trailing command, or null when no wake word matched.
         * Defaults to: fire, ops, trb, teddy.
         */
        fun filterByWakeWord(
            rawTranscript: String,
            requireWakeWord: Boolean,
            customWakeWords: List<String> = DEFAULT_WAKE_WORDS,
        ): String? {
            val clean = rawTranscript.trim()
            if (clean.length < 2) return null
            if (!requireWakeWord) return clean

            val activeWords = normalizeWakeWords(customWakeWords).ifEmpty { DEFAULT_WAKE_WORDS }
            val prefixes = buildList {
                activeWords.forEach { w ->
                    add("hey $w")
                    add("ok $w")
                    add("hi $w")
                    add(w)
                }
                add("hey trb flow")
                add("ok trb flow")
                add("trb flow")
                add("trbflow")
                add("सुनो")
            }.distinct().sortedByDescending { it.length }

            val lower = clean.lowercase()
            for (prefix in prefixes) {
                if (lower == prefix) return null
                if (lower.startsWith("$prefix ") ||
                    lower.startsWith("$prefix,") ||
                    lower.startsWith("$prefix:")
                ) {
                    val rest = clean.substring(prefix.length).trimStart(',', ' ', ':', '.')
                    return rest.takeIf { it.length >= 2 }
                }
            }
            return null
        }
    }
}
