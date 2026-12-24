package io.github.hackoilll000.trbflow.platform.media

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.graphics.createBitmap
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
import io.github.hackoilll000.trbflow.platform.files.MobileFileCreator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import kotlin.math.cos
import kotlin.math.sin

class MobileMediaAndWebHelper(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val fileCreator: MobileFileCreator,
) {
    suspend fun openHttpsUrl(rawUrl: String): Result<String> = withContext(Dispatchers.Main) {
        runCatching {
            val url = normalizeHttps(rawUrl)
            val intent = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "Opened $url"
        }
    }

    suspend fun runResearch(topic: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val q = topic.trim().ifBlank { "TRB Flow" }
            val encoded = URLEncoder.encode(q, "UTF-8")
            val ddgUrl = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
            var summary = fetchDdgSummary(ddgUrl)
            if (summary.isBlank()) {
                val wikiTitle = q.replace(' ', '_')
                summary = fetchWikiSummary("https://en.wikipedia.org/api/rest_v1/page/summary/${URLEncoder.encode(wikiTitle, "UTF-8")}")
            }
            val safeFile = "research_${q.lowercase().replace(Regex("[^a-z0-9]+"), "_").take(28)}.md"
            val usedWebFallback = if (summary.isBlank()) {
                summary = "Topic: $q\nPrepared offline research note and opened web search for deeper references."
                openHttpsUrl("https://www.google.com/search?q=$encoded")
                true
            } else {
                false
            }
            val doc = "# Research: $q\n\n$summary\n\nSource: https://www.google.com/search?q=$encoded\n"
            val saved = fileCreator.createDocument(safeFile, doc).getOrNull()
            val prefix = if (usedWebFallback) "Research note & web search ready" else "Research saved"
            "$prefix (${saved?.displayPath ?: safeFile}): ${summary.take(180)}"
        }
    }

    suspend fun downloadImage(queryOrUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = queryOrUrl.trim()
            val imageUrl = if (clean.startsWith("https://", ignoreCase = true)) {
                clean
            } else {
                val title = clean.replace(' ', '_')
                resolveWikimediaThumb("https://en.wikipedia.org/api/rest_v1/page/summary/${URLEncoder.encode(title, "UTF-8")}")
                    ?: error("No direct HTTPS image found for \"$clean\"")
            }
            val req = Request.Builder().url(imageUrl).get().build()
            val bytes = httpClient.newCall(req).execute().use { resp ->
                check(resp.isSuccessful) { "Image download failed (HTTP ${resp.code})" }
                resp.body?.bytes() ?: error("Empty image body")
            }
            val fileName = "trb_img_${System.currentTimeMillis() / 1000}.jpg"
            val savedPath = savePictureBytes(fileName, "image/jpeg", bytes)
            "Saved image ($savedPath)"
        }
    }

    suspend fun drawOfflineSketch(subject: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val bmp = createBitmap(720, 720)
            val canvas = Canvas(bmp)
            canvas.drawColor("#0B111A".toColorInt())

            val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = "#00E5D1".toColorInt()
                style = Paint.Style.STROKE
                strokeWidth = 10f
                strokeCap = Paint.Cap.ROUND
            }
            val warm = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = "#F59E0B".toColorInt()
                style = Paint.Style.FILL
            }
            val lower = subject.lowercase()
            when {
                lower.contains("sunset") || lower.contains("sun") -> {
                    canvas.drawCircle(360f, 340f, 110f, warm)
                    accent.color = "#FB7185".toColorInt()
                    canvas.drawLine(80f, 450f, 640f, 450f, accent)
                    canvas.drawLine(140f, 510f, 580f, 510f, accent)
                }
                lower.contains("cat") -> {
                    canvas.drawCircle(360f, 380f, 150f, accent)
                    val ears = Path().apply {
                        moveTo(230f, 280f); lineTo(250f, 160f); lineTo(320f, 240f)
                        moveTo(490f, 280f); lineTo(470f, 160f); lineTo(400f, 240f)
                    }
                    canvas.drawPath(ears, accent)
                    canvas.drawCircle(310f, 355f, 16f, warm)
                    canvas.drawCircle(410f, 355f, 16f, warm)
                }
                else -> {
                    for (i in 0 until 8) {
                        val angle = (i * Math.PI / 4.0).toFloat()
                        val cx = 360f + cos(angle) * 140f
                        val cy = 360f + sin(angle) * 140f
                        canvas.drawCircle(cx, cy, 85f, accent)
                    }
                    canvas.drawCircle(360f, 360f, 36f, warm)
                }
            }
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 36f
            }
            canvas.drawText("TRB Flow: ${subject.take(24)}", 48f, 660f, textPaint)

            val outStream = java.io.ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, outStream)
            bmp.recycle()
            val fileName = "sketch_${System.currentTimeMillis() / 1000}.png"
            val savedPath = savePictureBytes(fileName, "image/png", outStream.toByteArray())
            "Drew \"$subject\" -> $savedPath"
        }
    }

    fun triggerCameraCapture(): Result<String> = runCatching {
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        "Opened camera for photo capture"
    }

    fun triggerMediaRecorder(kind: String): Result<String> = runCatching {
        val action = if (kind.equals("audio", ignoreCase = true)) {
            MediaStore.Audio.Media.RECORD_SOUND_ACTION
        } else {
            MediaStore.ACTION_VIDEO_CAPTURE
        }
        val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
        "Opened $kind recorder"
    }

    private fun fetchDdgSummary(url: String): String = runCatching {
        httpClient.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
            if (!resp.isSuccessful) return@use ""
            val json = JSONObject(resp.body?.string().orEmpty())
            json.optString("AbstractText").ifBlank { json.optString("Answer") }
        }
    }.getOrDefault("")

    private fun fetchWikiSummary(url: String): String = runCatching {
        httpClient.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
            if (!resp.isSuccessful) return@use ""
            JSONObject(resp.body?.string().orEmpty()).optString("extract")
        }
    }.getOrDefault("")

    private fun resolveWikimediaThumb(url: String): String? = runCatching {
        httpClient.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val json = JSONObject(resp.body?.string().orEmpty())
            json.optJSONObject("originalimage")?.optString("source")
                ?.takeIf { it.startsWith("https://") }
                ?: json.optJSONObject("thumbnail")?.optString("source")?.takeIf { it.startsWith("https://") }
        }
    }.getOrNull()

    private fun savePictureBytes(fileName: String, mime: String, bytes: ByteArray): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/TRB Flow")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                return "Pictures/TRB Flow/$fileName"
            }
        }
        val dir = File(context.filesDir, "trb_pictures").apply { mkdirs() }
        val file = File(dir, fileName).apply { writeBytes(bytes) }
        return file.absolutePath
    }

    private fun normalizeHttps(raw: String): String {
        val clean = raw.trim()
        return when {
            clean.startsWith("https://", ignoreCase = true) -> clean
            clean.startsWith("http://", ignoreCase = true) -> "https://${clean.removePrefix("http://")}"
            else -> "https://$clean"
        }
    }
}
