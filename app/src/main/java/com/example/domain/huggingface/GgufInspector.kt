package com.example.domain.huggingface

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

data class GgufInspectionResult(
    val isValidGguf: Boolean,
    val version: Int?,
    val tensorCount: Long?,
    val metadataKvCount: Long?,
    val quantization: String,
    val architecture: String,
    val estimatedRamMb: Long,
    val compatibilityNote: String,
)

/**
 * Real binary GGUF header validator and hardware RAM estimator.
 * Rejects corrupted/non-GGUF files without loading arbitrary code.
 */
object GgufInspector {
    private const val GGUF_MAGIC = 0x46554747 // "GGUF" little-endian
    private val quantRegex = Regex("""(IQ[1-4]_[A-Z0-9]+|Q[2-8]_[0-9A-Z_]+|F16|F32|BF16)""", RegexOption.IGNORE_CASE)
    private val splitShardRegex = Regex("""^(.+)-(\d{2,5})-of-(\d{2,5})\.gguf$""", RegexOption.IGNORE_CASE)
    private val auxiliaryRegex = Regex("""(lora|mmproj|imatrix|adapter|vision-proj|projector)""", RegexOption.IGNORE_CASE)

    data class SplitShardInfo(
        val groupKey: String,
        val partIndex: Int,
        val partTotal: Int,
    )

    fun parseSplitShardInfo(fileName: String): SplitShardInfo? {
        val base = fileName.substringAfterLast('/')
        val match = splitShardRegex.find(base) ?: return null
        val groupKey = match.groupValues[1]
        val part = match.groupValues[2].toIntOrNull() ?: return null
        val total = match.groupValues[3].toIntOrNull() ?: return null
        if (total <= 1 || part < 1 || part > total) return null
        return SplitShardInfo(groupKey = groupKey, partIndex = part, partTotal = total)
    }

    fun isSplitShardFile(fileName: String): Boolean = parseSplitShardInfo(fileName) != null

    fun isAuxiliaryFile(fileName: String): Boolean =
        auxiliaryRegex.containsMatchIn(fileName.substringAfterLast('/'))

    fun inferQuantization(fileName: String): String =
        quantRegex.find(fileName)?.value?.uppercase() ?: "UNKNOWN"

    fun inferCapability(pipelineTag: String?, tags: List<String>, repoId: String): String {
        val all = (tags + listOfNotNull(pipelineTag, repoId)).joinToString(" ").lowercase()
        return when {
            pipelineTag == "image-text-to-text" || all.contains("llava") || all.contains("vision") || all.contains("vlm") || all.contains("vl-") -> "Vision"
            pipelineTag == "feature-extraction" || all.contains("embed") || all.contains("bge") -> "Embedding"
            pipelineTag == "automatic-speech-recognition" || all.contains("whisper") -> "Speech-to-Text"
            else -> "Text"
        }
    }

    fun inferArchitecture(repoId: String, fileName: String): String {
        val s = "$repoId $fileName".lowercase()
        return when {
            s.contains("qwen") -> "qwen"
            s.contains("llama-3") || s.contains("llama3") -> "llama3"
            s.contains("llama") -> "llama"
            s.contains("gemma") -> "gemma"
            s.contains("phi-3") || s.contains("phi3") -> "phi3"
            s.contains("phi") -> "phi"
            s.contains("mistral") -> "mistral"
            s.contains("smollm") -> "smollm"
            s.contains("deepseek") -> "deepseek"
            s.contains("whisper") -> "whisper"
            else -> "unknown"
        }
    }

    fun estimateRamMb(fileSizeBytes: Long, contextLength: Int = 2048): Long {
        val modelMb = (fileSizeBytes / (1024L * 1024L)).coerceAtLeast(1L)
        // Weights + KV cache overhead (~28%) + runtime scratch buffer (~280 MB)
        val kvOverhead = (modelMb * 0.28).toLong() + (contextLength / 1024L) * 48L
        return modelMb + kvOverhead + 280L
    }

    fun evaluateCompatibility(
        fileSizeBytes: Long,
        totalRamMb: Long,
        freeStorageMb: Long,
        isArm64: Boolean,
        fileName: String,
    ): Pair<Boolean, String> {
        val fileMb = fileSizeBytes / (1024L * 1024L)
        val estRamMb = estimateRamMb(fileSizeBytes)
        return when {
            !fileName.lowercase().endsWith(".gguf") -> false to "Unsupported format (requires .gguf)."
            !isArm64 -> false to "Device ABI is not ARM64; local GGUF runtime requires arm64-v8a."
            freeStorageMb > 0L && fileMb > freeStorageMb - 128L -> false to "Insufficient free storage (${fileMb} MB needed, ${freeStorageMb} MB free)."
            estRamMb > (totalRamMb * 0.72).toLong() -> false to "Too large for ${totalRamMb} MB RAM (est. ${estRamMb} MB needed)."
            estRamMb > (totalRamMb * 0.55).toLong() -> true to "Tight fit: est. ${estRamMb} MB RAM. Keep other apps closed."
            else -> true to "Compatible size for ${totalRamMb} MB RAM (est. ${estRamMb} MB)."
        }
    }

    fun inspectFile(file: File, repoId: String, totalRamMb: Long): GgufInspectionResult {
        val quant = inferQuantization(file.name)
        val arch = inferArchitecture(repoId, file.name)
        val estRam = estimateRamMb(file.length())
        if (!file.exists() || file.length() < 24L) {
            return GgufInspectionResult(
                isValidGguf = false,
                version = null,
                tensorCount = null,
                metadataKvCount = null,
                quantization = quant,
                architecture = arch,
                estimatedRamMb = estRam,
                compatibilityNote = "File is missing or too small to contain a valid GGUF header.",
            )
        }
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val header = ByteArray(24)
                raf.readFully(header)
                val buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                val magic = buf.int
                val version = buf.int
                val tensorCount = buf.long
                val metadataKvCount = buf.long
                val validMagic = magic == GGUF_MAGIC
                val validVersion = version in 1..4
                val validCounts = tensorCount >= 0 && metadataKvCount >= 0
                val ok = validMagic && validVersion && validCounts
                val note = when {
                    !validMagic -> "Invalid header magic (not a GGUF binary)."
                    !validVersion -> "Unsupported GGUF version ($version)."
                    estRam > (totalRamMb * 0.72).toLong() -> "Valid GGUF v$version, but est. ${estRam} MB RAM may OOM on ${totalRamMb} MB device."
                    else -> "Verified GGUF v$version header ($tensorCount tensors, $metadataKvCount metadata KV)."
                }
                GgufInspectionResult(
                    isValidGguf = ok,
                    version = version,
                    tensorCount = tensorCount,
                    metadataKvCount = metadataKvCount,
                    quantization = quant,
                    architecture = arch,
                    estimatedRamMb = estRam,
                    compatibilityNote = note,
                )
            }
        }.getOrElse { e ->
            GgufInspectionResult(
                isValidGguf = false,
                version = null,
                tensorCount = null,
                metadataKvCount = null,
                quantization = quant,
                architecture = arch,
                estimatedRamMb = estRam,
                compatibilityNote = "Failed to inspect GGUF header: ${e.message}",
            )
        }
    }

    fun computeSha256(file: File, onProgress: ((Float) -> Unit)? = null): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val total = file.length().coerceAtLeast(1L)
        var processed = 0L
        var lastEmit = -1
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
                processed += read
                if (onProgress != null) {
                    val pct = ((processed * 100L) / total).toInt().coerceIn(0, 100)
                    if (pct != lastEmit && (pct % 5 == 0 || pct == 100)) {
                        lastEmit = pct
                        onProgress(pct / 100f)
                    }
                }
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
