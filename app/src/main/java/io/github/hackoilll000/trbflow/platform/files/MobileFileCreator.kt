package io.github.hackoilll000.trbflow.platform.files

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import io.github.hackoilll000.trbflow.core.logging.SanitizedLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class SavedDocumentResult(
    val fileName: String,
    val displayPath: String,
    val internalFile: File,
    val mediaStoreUri: Uri?,
)

class MobileFileCreator(private val context: Context) {

    fun workspaceDir(): File = File(context.filesDir, "trb_workspace").apply { mkdirs() }

    suspend fun createDocument(
        requestedName: String,
        content: String,
        subFolder: String = "TRB Flow",
    ): Result<SavedDocumentResult> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = sanitizeFileName(requestedName)
            val internalFile = File(workspaceDir(), safeName).apply {
                writeText(content)
            }
            val uri = saveToSharedDocuments(safeName, content, subFolder) ?: getProviderUri(internalFile)
            val displayPath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri != null) {
                "Documents/$subFolder/$safeName"
            } else {
                "Files/$safeName"
            }
            SanitizedLogger.i("MobileFileCreator", "Saved file $safeName (${content.length} chars) -> $displayPath")
            SavedDocumentResult(
                fileName = safeName,
                displayPath = displayPath,
                internalFile = internalFile,
                mediaStoreUri = uri,
            )
        }
    }

    fun tryOpenFileForEditing(uri: Uri?): Boolean {
        if (uri == null || uri.scheme == "file") return false
        return runCatching {
            val editIntent = Intent(Intent.ACTION_EDIT).apply {
                setDataAndType(uri, "text/plain")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "text/plain")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = if (editIntent.resolveActivity(context.packageManager) != null) editIntent else viewIntent
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    private fun getProviderUri(file: File): Uri? = runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrNull()

    private fun saveToSharedDocuments(fileName: String, content: String, subFolder: String): Uri? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, inferMimeType(fileName))
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOCUMENTS}/$subFolder")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val uri = resolver.insert(collection, values) ?: return@runCatching null
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } else {
                val docs = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: workspaceDir()
                val out = File(File(docs, subFolder).apply { mkdirs() }, fileName)
                out.writeText(content)
                getProviderUri(out)
            }
        }.getOrNull()
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw.trim()
            .replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
            .trim('_')
        return if (cleaned.isBlank()) "trb_note_${System.currentTimeMillis() / 1000}.txt" else cleaned
    }

    private fun inferMimeType(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "html", "htm" -> "text/html"
            "py", "kt", "js", "java", "c", "cpp", "json", "md", "txt", "xml", "csv" -> "text/plain"
            else -> "text/plain"
        }
    }
}
