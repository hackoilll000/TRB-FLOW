package io.github.hackoilll000.trbflow.domain.voice

import android.content.Context
import io.github.hackoilll000.trbflow.core.text.FuzzyMatcher
import io.github.hackoilll000.trbflow.domain.download.ParallelRangeDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipInputStream

data class OfflineVoicePackSpec(
    val id: String,
    val title: String,
    val languageLabel: String,
    val sizeMb: Int,
    val downloadUrl: String,
)

data class OfflineVoicePackState(
    val activePackId: String = "",
    val installedPackIds: Set<String> = emptySet(),
    val isDownloading: Boolean = false,
    val downloadingPackId: String = "",
    val progress: Float = 0f,
    val statusText: String = "Download an offline Vosk voice pack for zero-internet speech recognition.",
    val errorText: String? = null,
)

class OfflineVoiceModelManager(
    private val context: Context,
    private val downloader: ParallelRangeDownloader,
) {
    val availablePacks: List<OfflineVoicePackSpec> = listOf(
        OfflineVoicePackSpec(
            id = "vosk_en_in",
            title = "Vosk English (India) Compact",
            languageLabel = "English / Hinglish",
            sizeMb = 36,
            downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-en-in-0.4.zip",
        ),
        OfflineVoicePackSpec(
            id = "vosk_hi_in",
            title = "Vosk Hindi Compact",
            languageLabel = "Hindi (हिन्दी)",
            sizeMb = 42,
            downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip",
        ),
        OfflineVoicePackSpec(
            id = "vosk_en_us",
            title = "Vosk English (US) Compact",
            languageLabel = "English (US)",
            sizeMb = 40,
            downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip",
        ),
    )

    private val _state = MutableStateFlow(OfflineVoicePackState())
    val state: StateFlow<OfflineVoicePackState> = _state.asStateFlow()

    fun voicePacksRoot(): File = File(context.filesDir, "vosk_voice_packs").apply { mkdirs() }

    fun refreshInstalledPacks(preferredPackId: String = "") {
        val installed = availablePacks
            .filter { packDir(it.id).let { d -> d.exists() && d.listFiles()?.isNotEmpty() == true } }
            .map { it.id }
            .toSet()

        val active = when {
            preferredPackId in installed -> preferredPackId
            installed.isNotEmpty() -> installed.first()
            else -> ""
        }
        _state.value = _state.value.copy(
            installedPackIds = installed,
            activePackId = active,
            statusText = if (active.isNotBlank()) {
                "Offline voice pack ready: ${availablePacks.firstOrNull { it.id == active }?.title ?: active}"
            } else {
                "No offline Vosk pack downloaded yet (Android speech recognizer remains available)."
            },
        )
    }

    fun resolveActiveModelDirectory(preferredPackId: String = ""): File? {
        refreshInstalledPacks(preferredPackId)
        val activeId = _state.value.activePackId
        if (activeId.isBlank()) return null
        val base = packDir(activeId)
        // Vosk zip archives often unpack one folder inside (e.g., vosk-model-small-en-in-0.4)
        val subDirs = base.listFiles()?.filter { it.isDirectory } ?: emptyList()
        return if (subDirs.size == 1 && !File(base, "conf").exists()) {
            subDirs.first()
        } else {
            base
        }
    }

    fun packDir(packId: String): File = File(voicePacksRoot(), packId)

    suspend fun downloadAndInstallPack(spec: OfflineVoicePackSpec): Result<File> = withContext(Dispatchers.IO) {
        val zipFile = File(voicePacksRoot(), "${spec.id}.zip")
        val extractDir = packDir(spec.id)
        _state.value = _state.value.copy(
            isDownloading = true,
            downloadingPackId = spec.id,
            progress = 0f,
            errorText = null,
            statusText = "Downloading ${spec.title} (${spec.sizeMb} MB)…",
        )
        val res = downloader.downloadFile(
            url = spec.downloadUrl,
            targetFile = zipFile,
            maxConnections = 2,
        ) { p ->
            _state.value = _state.value.copy(
                isDownloading = true,
                downloadingPackId = spec.id,
                progress = p.progressFraction,
                statusText = "Downloading ${spec.title} (${(p.progressFraction * 100).toInt()}%)…",
            )
        }
        return@withContext res.fold(
            onSuccess = {
                runCatching {
                    _state.value = _state.value.copy(statusText = "Extracting ${spec.title}…")
                    if (extractDir.exists()) extractDir.deleteRecursively()
                    extractDir.mkdirs()
                    unzipSafely(zipFile, extractDir)
                    zipFile.delete()
                    refreshInstalledPacks(spec.id)
                    _state.value = _state.value.copy(
                        isDownloading = false,
                        downloadingPackId = "",
                        progress = 1f,
                        activePackId = spec.id,
                        statusText = "${spec.title} ready for offline speech-to-action.",
                    )
                    extractDir
                }.onFailure { err ->
                    _state.value = _state.value.copy(
                        isDownloading = false,
                        downloadingPackId = "",
                        errorText = err.message ?: "Unzip failed",
                    )
                }
            },
            onFailure = { err ->
                _state.value = _state.value.copy(
                    isDownloading = false,
                    downloadingPackId = "",
                    errorText = err.message ?: "Voice pack download failed",
                )
                Result.failure(err)
            },
        )
    }

    suspend fun deletePack(packId: String) = withContext(Dispatchers.IO) {
        packDir(packId).deleteRecursively()
        refreshInstalledPacks("")
    }

    private fun unzipSafely(zipFile: File, destDir: File) {
        val canonicalDest = destDir.canonicalPath
        ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val outFile = File(destDir, entry.name)
                check(outFile.canonicalPath.startsWith(canonicalDest)) { "Blocked zip slip entry: ${entry.name}" }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    outFile.outputStream().use { zis.copyTo(it) }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    companion object {
        fun parseWakeWords(csv: String): List<String> =
            csv.split(',')
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
                .distinct()
                .ifEmpty { listOf("fire", "ops", "trb", "teddy") }

        fun extractCommandIfWakeWordMatches(
            transcript: String,
            wakeWords: List<String>,
            wakeWordRequired: Boolean,
        ): String? {
            val clean = transcript.trim()
            if (clean.isEmpty()) return null
            if (!wakeWordRequired) {
                return stripLeadingWakeWord(clean, wakeWords).ifBlank { clean }
            }
            val stripped = stripLeadingWakeWord(clean, wakeWords)
            if (stripped != clean && stripped.isNotBlank()) return stripped

            val words = clean.lowercase().split(Regex("""\s+""")).filter { it.isNotEmpty() }
            if (words.isEmpty()) return null
            for (wake in wakeWords) {
                val first = words.first()
                if (FuzzyMatcher.similarityScore(first, wake) >= 72) {
                    return clean.substringAfter(' ', "").trim().ifBlank { null }
                }
                val idx = words.indexOfFirst { FuzzyMatcher.similarityScore(it, wake) >= 80 }
                if (idx in 0 until words.size - 1) {
                    return words.drop(idx + 1).joinToString(" ").trim()
                }
            }
            return null
        }

        private fun stripLeadingWakeWord(text: String, wakeWords: List<String>): String {
            val current = text.trim()
            val prefixes = listOf("hey ", "hi ", "ok ", "okay ", "hello ", "yo ")
            for (p in prefixes) {
                if (current.lowercase().startsWith(p)) {
                    val afterPrefix = current.drop(p.length).trim()
                    val firstWord = afterPrefix.substringBefore(' ').trim(',', '.', ':', ';', '!')
                    if (wakeWords.any { FuzzyMatcher.similarityScore(firstWord.lowercase(), it) >= 74 }) {
                        return afterPrefix.substringAfter(' ', "").trimStart(',', '.', ':', ';', '!', ' ').trim()
                    }
                }
            }
            val firstWord = current.substringBefore(' ').trim(',', '.', ':', ';', '!')
            if (wakeWords.any { FuzzyMatcher.similarityScore(firstWord.lowercase(), it) >= 78 }) {
                return current.substringAfter(' ', "").trimStart(',', '.', ':', ';', '!', ' ').trim()
            }
            return current
        }
    }
}
