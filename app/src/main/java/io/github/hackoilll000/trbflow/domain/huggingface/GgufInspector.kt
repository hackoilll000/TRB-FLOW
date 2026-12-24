package io.github.hackoilll000.trbflow.domain.huggingface

import java.io.File
import java.io.RandomAccessFile

data class GgufInspection(
    val isValidGguf: Boolean,
    val version: Int,
    val fileSizeBytes: Long,
    val summary: String,
)

object GgufInspector {
    fun inspect(file: File): GgufInspection {
        if (!file.exists() || file.length() < 16L) {
            return GgufInspection(false, 0, file.length(), "File missing or too small")
        }
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val magic = ByteArray(4)
                raf.readFully(magic)
                val magicStr = String(magic, Charsets.US_ASCII)
                val b0 = raf.read()
                val b1 = raf.read()
                val b2 = raf.read()
                val b3 = raf.read()
                val version = (b0 and 0xFF) or ((b1 and 0xFF) shl 8) or ((b2 and 0xFF) shl 16) or ((b3 and 0xFF) shl 24)
                val valid = magicStr == "GGUF" && version in 1..4
                GgufInspection(
                    isValidGguf = valid,
                    version = version,
                    fileSizeBytes = file.length(),
                    summary = if (valid) "Valid GGUF v$version" else "Invalid GGUF header ($magicStr)",
                )
            }
        }.getOrElse {
            GgufInspection(false, 0, file.length(), it.message ?: "Inspection failed")
        }
    }
}
