package com.example.platform.files

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CreatedFileResult(
    val fileName: String,
    val displayPath: String,
    val uriString: String? = null,
    val bytesWritten: Int = 0,
)

/**
 * Play-policy-compliant mobile file/document/note creator using zero storage permissions.
 *
 * - API 29+ (Android 10+): Writes directly into shared `Documents/TRB Flow/` via Scoped Storage (`MediaStore.Files`).
 * - API 24-28 (Android 7-9): Writes into app-scoped external `Documents/TRB Flow/` (`getExternalFilesDir`) or `filesDir/TRB Flow/`.
 */
object MobileFileCreator {

    private val allowedExtensions = setOf("txt", "md", "note", "csv", "json", "log")

    fun sanitizeFileName(rawName: String?): String {
        val candidate = rawName.orEmpty()
            .replace('\\', ' ')
            .replace('/', ' ')
            .replace("..", "")
            .replace(Regex("""[^a-zA-Z0-9._\-\s]"""), "")
            .trim()
            .replace(Regex("""\s+"""), "_")

        val base = if (candidate.isBlank()) {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            "TRB_Flow_Note_$stamp.txt"
        } else {
            candidate.take(64)
        }

        val dotIdx = base.lastIndexOf('.')
        return if (dotIdx in 1 until base.length - 1) {
            val ext = base.substring(dotIdx + 1).lowercase()
            if (ext in allowedExtensions) base else "${base.substring(0, dotIdx)}.txt"
        } else {
            "${base.trimEnd('.')}.txt"
        }
    }

    fun createTextDocument(
        context: Context,
        rawFileName: String?,
        rawContent: String?,
    ): Result<CreatedFileResult> = runCatching {
        val fileName = sanitizeFileName(rawFileName)
        val content = rawContent?.trim().takeIf { !it.isNullOrBlank() }
            ?: buildDefaultContent(fileName)
        val bytes = content.toByteArray(Charsets.UTF_8)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val writtenViaMediaStore = runCatching {
                writeViaMediaStore(context, fileName, bytes)
            }.getOrNull()
            if (writtenViaMediaStore != null) {
                return@runCatching writtenViaMediaStore
            }
        }

        val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
            ?: File(context.filesDir, "Documents")
        val appDir = File(baseDir, "TRB Flow").apply { mkdirs() }
        val target = resolveUniqueFile(appDir, fileName)
        target.writeBytes(bytes)
        CreatedFileResult(
            fileName = target.name,
            displayPath = "Documents/TRB Flow/${target.name}",
            uriString = Uri.fromFile(target).toString(),
            bytesWritten = bytes.size,
        )
    }

    private fun writeViaMediaStore(
        context: Context,
        fileName: String,
        bytes: ByteArray,
    ): CreatedFileResult? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val mime = when {
            fileName.endsWith(".md", ignoreCase = true) -> "text/markdown"
            fileName.endsWith(".json", ignoreCase = true) -> "application/json"
            fileName.endsWith(".csv", ignoreCase = true) -> "text/csv"
            else -> "text/plain"
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOCUMENTS}/TRB Flow")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val itemUri = resolver.insert(collection, values) ?: return null
        try {
            resolver.openOutputStream(itemUri)?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: error("Could not open output stream for $fileName")

            val publish = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(itemUri, publish, null, null)
            return CreatedFileResult(
                fileName = fileName,
                displayPath = "Documents/TRB Flow/$fileName",
                uriString = itemUri.toString(),
                bytesWritten = bytes.size,
            )
        } catch (e: Throwable) {
            runCatching { resolver.delete(itemUri, null, null) }
            throw e
        }
    }

    private fun resolveUniqueFile(dir: File, fileName: String): File {
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val stem = fileName.substringBeforeLast('.')
        val ext = fileName.substringAfterLast('.', "txt")
        for (i in 1..99) {
            candidate = File(dir, "${stem}_$i.$ext")
            if (!candidate.exists()) return candidate
        }
        return File(dir, "${stem}_${System.currentTimeMillis()}.$ext")
    }

    private fun buildDefaultContent(fileName: String): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        return "Created by TRB Flow on $stamp\nFile: $fileName\n"
    }
}
