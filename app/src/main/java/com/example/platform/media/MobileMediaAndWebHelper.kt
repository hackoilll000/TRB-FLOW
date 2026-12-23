package com.example.platform.media

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

data class SavedMediaResult(
    val fileName: String,
    val displayPath: String,
    val uriString: String? = null,
    val bytesWritten: Int = 0,
)

data class ResearchResult(
    val topic: String,
    val title: String,
    val summary: String,
    val sourceUrl: String?,
)

/**
 * Play-policy-compliant web, research, image download, camera/media intent,
 * and canvas sketch engine using scoped storage (zero broad storage permissions).
 */
object MobileMediaAndWebHelper {

    private const val MAX_IMAGE_BYTES = 15L * 1024L * 1024L
    private const val USER_AGENT = "TRBFlowAndroid/1.0 (https://github.com/hackoilll000)"

    fun normalizeAndValidatePublicHttpUrl(rawInput: String): Result<String> = runCatching {
        val trimmed = rawInput.trim().trim('"', '\'', '“', '”')
        require(trimmed.isNotEmpty()) { "URL is empty." }
        val lower = trimmed.lowercase(Locale.US)
        require(!lower.startsWith("file:") && !lower.startsWith("content:") && !lower.startsWith("javascript:")) {
            "Unsafe URL scheme is blocked."
        }
        val candidate = when {
            lower.startsWith("https://") || lower.startsWith("http://") -> trimmed
            else -> "https://$trimmed"
        }
        val uri = URI(candidate)
        val scheme = uri.scheme?.lowercase(Locale.US)
            ?: throw IllegalArgumentException("Missing URL scheme.")
        require(scheme == "https" || scheme == "http") { "Only HTTP/HTTPS URLs are supported." }
        val host = uri.host?.lowercase(Locale.US)
            ?: throw IllegalArgumentException("Invalid website hostname.")
        require(!isBlockedLocalOrPrivateHost(host)) { "Private, loopback, or local-network URLs are blocked." }
        candidate
    }

    fun isBlockedLocalOrPrivateHost(rawHost: String): Boolean {
        val host = rawHost.trim().trim('[', ']').lowercase(Locale.US)
        if (host.isEmpty() || host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) {
            return true
        }
        if (host == "::1" || host == "0.0.0.0" || host.startsWith("127.") ||
            host.startsWith("10.") || host.startsWith("192.168.") || host.startsWith("169.254.") ||
            host.startsWith("fc") || host.startsWith("fd") || host.startsWith("fe80:")
        ) {
            return true
        }
        // Check 172.16.0.0/12
        val parts = host.split('.')
        if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
            val first = parts[0].toInt()
            val second = parts[1].toInt()
            if (first == 172 && second in 16..31) return true
            if (first == 0) return true
        }
        // Avoid DNS hangs on unit tests unless numeric; if already resolved quickly, reject loopback/site-local
        val isNumericIpv4 = parts.size == 4 && parts.all { it.toIntOrNull() != null }
        if (isNumericIpv4) {
            val addr = runCatching { InetAddress.getByName(host) }.getOrNull()
            if (addr != null && (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress)) {
                return true
            }
        }
        return false
    }

    fun looksLikeUrl(input: String): Boolean {
        val t = input.trim().trim('"', '\'')
        if (t.isEmpty() || t.contains(' ')) return false
        val l = t.lowercase(Locale.US)
        if (l.startsWith("https://") || l.startsWith("http://")) return true
        return Regex("""^[a-z0-9-]+(\.[a-z0-9-]+)+(/[^\s]*)?$""", RegexOption.IGNORE_CASE).matches(t)
    }

    fun openWebsite(context: Context, rawUrl: String): Result<String> {
        val validUrl = normalizeAndValidatePublicHttpUrl(rawUrl).getOrElse { return Result.failure(it) }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(validUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            "Opened website $validUrl"
        }
    }

    fun launchCameraCapture(context: Context, videoMode: Boolean = false): Result<String> {
        val action = if (videoMode) MediaStore.ACTION_VIDEO_CAPTURE else MediaStore.ACTION_IMAGE_CAPTURE
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            if (videoMode) "Opened Camera in Video Recording mode." else "Opened Camera to capture photo."
        }.recoverCatching {
            val fallback = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(fallback)
            "Opened Camera."
        }
    }

    fun launchAudioRecorder(context: Context): Result<String> {
        val intent = Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            "Opened device sound recorder."
        }
    }

    fun researchTopic(httpClient: OkHttpClient, rawTopic: String): Result<ResearchResult> = runCatching {
        val topic = rawTopic.trim().trim('"', '\'')
        require(topic.isNotEmpty()) { "Research topic is empty." }

        // 1. Try Wikipedia REST summary first
        val wikiTitleSlug = Uri.encode(topic.replace(' ', '_'))
        val wikiUrl = "https://en.wikipedia.org/api/rest_v1/page/summary/$wikiTitleSlug"
        val wikiReq = Request.Builder()
            .url(wikiUrl)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()

        runCatching {
            httpClient.newCall(wikiReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val json = JSONObject(body)
                    val extract = json.optString("extract").trim()
                    val type = json.optString("type").trim()
                    if (extract.isNotEmpty() && type != "disambiguation") {
                        val title = json.optString("title").ifBlank { topic }
                        val pageUrl = json.optJSONObject("content_urls")
                            ?.optJSONObject("desktop")
                            ?.optString("page")
                            ?.takeIf { it.isNotBlank() }
                        return@runCatching ResearchResult(
                            topic = topic,
                            title = title,
                            summary = extract,
                            sourceUrl = pageUrl ?: "https://en.wikipedia.org/wiki/$wikiTitleSlug",
                        )
                    }
                }
            }
        }

        // 2. Fallback: Wikipedia OpenSearch + Summary OR DuckDuckGo Instant Answer
        val ddgUrl = "https://api.duckduckgo.com/?q=${Uri.encode(topic)}&format=json&no_html=1&skip_disambig=1"
        val ddgReq = Request.Builder()
            .url(ddgUrl)
            .header("User-Agent", USER_AGENT)
            .build()
        httpClient.newCall(ddgReq).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (resp.isSuccessful && body.isNotBlank()) {
                val json = JSONObject(body)
                val absText = json.optString("AbstractText").trim()
                val heading = json.optString("Heading").ifBlank { topic }
                val absUrl = json.optString("AbstractURL").takeIf { it.isNotBlank() }
                if (absText.isNotEmpty()) {
                    return@runCatching ResearchResult(
                        topic = topic,
                        title = heading,
                        summary = absText,
                        sourceUrl = absUrl,
                    )
                }
                val related = json.optJSONArray("RelatedTopics")
                if (related != null && related.length() > 0) {
                    val bullets = buildList {
                        for (i in 0 until minOf(related.length(), 4)) {
                            val obj = related.optJSONObject(i) ?: continue
                            val txt = obj.optString("Text").trim()
                            if (txt.isNotEmpty()) add("• $txt")
                        }
                    }
                    if (bullets.isNotEmpty()) {
                        return@runCatching ResearchResult(
                            topic = topic,
                            title = heading,
                            summary = bullets.joinToString("\n"),
                            sourceUrl = absUrl,
                        )
                    }
                }
            }
        }

        error("No online summary found for \"$topic\". Check internet or refine keywords.")
    }

    fun downloadImage(
        context: Context,
        httpClient: OkHttpClient,
        queryOrUrl: String,
    ): Result<SavedMediaResult> = runCatching {
        val clean = queryOrUrl.trim().trim('"', '\'')
        require(clean.isNotEmpty()) { "Image topic or URL is empty." }

        val targetUrl: String = if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
            normalizeAndValidatePublicHttpUrl(clean).getOrThrow()
        } else {
            findWikimediaImageUrl(httpClient, clean)
                ?: error("Could not find a downloadable public image for \"$clean\".")
        }

        val req = Request.Builder()
            .url(targetUrl)
            .header("User-Agent", USER_AGENT)
            .build()

        val bytes: ByteArray
        val contentType: String
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("Image download failed (HTTP ${resp.code}).")
            }
            contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
            val len = resp.body?.contentLength() ?: -1L
            require(len <= MAX_IMAGE_BYTES) { "Image exceeds 15 MB safety limit." }
            bytes = resp.body?.bytes() ?: error("Empty image response.")
        }
        require(bytes.isNotEmpty() && bytes.size <= MAX_IMAGE_BYTES) { "Invalid or oversized image file." }

        val (ext, mime) = detectImageFormat(contentType, targetUrl, bytes)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val slug = clean.substringAfterLast('/').substringBefore('?').substringBefore('.')
            .replace(Regex("""[^a-zA-Z0-9_-]"""), "_")
            .trim('_')
            .take(28)
            .ifBlank { "TRB_Flow_Image" }
        val fileName = "${slug}_$stamp.$ext"
        saveImageBytes(context, fileName, mime, bytes)
    }

    private fun findWikimediaImageUrl(httpClient: OkHttpClient, query: String): String? {
        val apiUrl = "https://commons.wikimedia.org/w/api.php" +
            "?action=query&generator=search&gsrnamespace=6" +
            "&gsrsearch=${Uri.encode(query)}" +
            "&gsrlimit=6&prop=imageinfo&iiprop=url|mime&iiurlwidth=1280&format=json&origin=*"
        val req = Request.Builder()
            .url(apiUrl)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val raw = resp.body?.string().orEmpty()
            val pages = JSONObject(raw).optJSONObject("query")?.optJSONObject("pages") ?: return null
            val keys = pages.keys()
            while (keys.hasNext()) {
                val page = pages.optJSONObject(keys.next()) ?: continue
                val infoArr = page.optJSONArray("imageinfo") ?: continue
                val info = infoArr.optJSONObject(0) ?: continue
                val mime = info.optString("mime").lowercase(Locale.US)
                if (mime == "image/jpeg" || mime == "image/png" || mime == "image/webp") {
                    val thumb = info.optString("thumburl").trim()
                    val full = info.optString("url").trim()
                    val chosen = thumb.ifBlank { full }
                    if (chosen.startsWith("https://")) return chosen
                }
            }
        }
        return null
    }

    private fun detectImageFormat(contentType: String, url: String, bytes: ByteArray): Pair<String, String> {
        val isPng = bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte()
        val isJpg = bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()
        val isWebp = bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte()
        return when {
            isPng || contentType.contains("png") || url.lowercase(Locale.US).contains(".png") -> "png" to "image/png"
            isWebp || contentType.contains("webp") || url.lowercase(Locale.US).contains(".webp") -> "webp" to "image/webp"
            isJpg || contentType.contains("jpeg") || contentType.contains("jpg") -> "jpg" to "image/jpeg"
            else -> "jpg" to "image/jpeg"
        }
    }

    /**
     * Generates a clean, high-resolution procedural vector sketch PNG on an Android Canvas
     * and saves it into Pictures/TRB Flow/.
     */
    fun drawSketchImage(context: Context, rawSubject: String): Result<SavedMediaResult> = runCatching {
        val subject = rawSubject.trim().trim('"', '\'').ifBlank { "TRB Flow Sketch" }
        val width = 1024
        val height = 1024
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, width.toFloat(), height.toFloat(),
                    intArrayOf(Color.parseColor("#0B1120"), Color.parseColor("#131C31"), Color.parseColor("#0F172A")),
                    null,
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

            // Subtle blueprint grid
            val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(24, 148, 163, 184)
                strokeWidth = 1.5f
            }
            var g = 64f
            while (g < width) {
                canvas.drawLine(g, 0f, g, height.toFloat(), gridPaint)
                canvas.drawLine(0f, g, width.toFloat(), g, gridPaint)
                g += 64f
            }

            // Card border
            val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 4f
                color = Color.parseColor("#38BDF8")
            }
            canvas.drawRoundRect(RectF(40f, 40f, width - 40f, height - 40f), 42f, 42f, framePaint)

            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 14f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                color = Color.parseColor("#38BDF8")
            }
            val accentFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.argb(56, 56, 189, 248)
            }
            val secondaryStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 10f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                color = Color.parseColor("#F59E0B")
            }

            val lower = subject.lowercase(Locale.US)
            val cx = width * 0.5f
            val cy = height * 0.47f
            when {
                lower.contains("heart") || lower.contains("दिल") -> {
                    val p = Path().apply {
                        moveTo(cx, cy + 170f)
                        cubicTo(cx - 260f, cy + 20f, cx - 220f, cy - 180f, cx, cy - 60f)
                        cubicTo(cx + 220f, cy - 180f, cx + 260f, cy + 20f, cx, cy + 170f)
                        close()
                    }
                    accentFill.color = Color.argb(72, 244, 63, 94)
                    strokePaint.color = Color.parseColor("#FB7185")
                    canvas.drawPath(p, accentFill)
                    canvas.drawPath(p, strokePaint)
                }
                lower.contains("star") || lower.contains("तारा") -> {
                    val p = buildStarPath(cx, cy, 210f, 92f, 5)
                    accentFill.color = Color.argb(64, 245, 158, 11)
                    strokePaint.color = Color.parseColor("#FBBF24")
                    canvas.drawPath(p, accentFill)
                    canvas.drawPath(p, strokePaint)
                }
                lower.contains("house") || lower.contains("home") || lower.contains("घर") -> {
                    val roof = Path().apply {
                        moveTo(cx - 210f, cy - 20f)
                        lineTo(cx, cy - 190f)
                        lineTo(cx + 210f, cy - 20f)
                        close()
                    }
                    canvas.drawPath(roof, accentFill)
                    canvas.drawPath(roof, secondaryStroke)
                    canvas.drawRect(cx - 165f, cy - 20f, cx + 165f, cy + 185f, strokePaint)
                    canvas.drawRect(cx - 42f, cy + 60f, cx + 42f, cy + 185f, secondaryStroke)
                }
                lower.contains("sun") || lower.contains("सूरज") -> {
                    accentFill.color = Color.argb(80, 245, 158, 11)
                    strokePaint.color = Color.parseColor("#FBBF24")
                    canvas.drawCircle(cx, cy, 115f, accentFill)
                    canvas.drawCircle(cx, cy, 115f, strokePaint)
                    for (i in 0 until 12) {
                        val a = Math.toRadians(i * 30.0)
                        val x1 = cx + (145f * cos(a)).toFloat()
                        val y1 = cy + (145f * sin(a)).toFloat()
                        val x2 = cx + (210f * cos(a)).toFloat()
                        val y2 = cy + (210f * sin(a)).toFloat()
                        canvas.drawLine(x1, y1, x2, y2, secondaryStroke)
                    }
                }
                lower.contains("mountain") || lower.contains("पहाड़") -> {
                    val p = Path().apply {
                        moveTo(cx - 260f, cy + 150f)
                        lineTo(cx - 75f, cy - 130f)
                        lineTo(cx + 55f, cy + 50f)
                        lineTo(cx + 145f, cy - 85f)
                        lineTo(cx + 275f, cy + 150f)
                        close()
                    }
                    canvas.drawPath(p, accentFill)
                    canvas.drawPath(p, strokePaint)
                    canvas.drawCircle(cx + 185f, cy - 170f, 44f, secondaryStroke)
                }
                lower.contains("flower") || lower.contains("फूल") -> {
                    for (i in 0 until 6) {
                        val a = Math.toRadians(i * 60.0)
                        val px = cx + (108f * cos(a)).toFloat()
                        val py = cy + (108f * sin(a)).toFloat()
                        canvas.drawCircle(px, py, 64f, accentFill)
                        canvas.drawCircle(px, py, 64f, strokePaint)
                    }
                    canvas.drawCircle(cx, cy, 52f, secondaryStroke)
                }
                else -> {
                    // Clean geometric orb + orbit rings for any custom subject
                    canvas.drawCircle(cx, cy, 140f, accentFill)
                    canvas.drawCircle(cx, cy, 140f, strokePaint)
                    canvas.drawOval(RectF(cx - 220f, cy - 75f, cx + 220f, cy + 75f), secondaryStroke)
                    val p = buildStarPath(cx, cy, 78f, 34f, 4)
                    canvas.drawPath(p, strokePaint)
                }
            }

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#F8FAFC")
                textSize = 48f
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#94A3B8")
                textSize = 28f
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(subject.take(28), cx, height - 155f, titlePaint)
            canvas.drawText("Drawn on device by TRB Flow", cx, height - 102f, subPaint)

            val baos = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, baos)
            val pngBytes = baos.toByteArray()
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val slug = subject.replace(Regex("""[^a-zA-Z0-9_-]"""), "_").trim('_').take(24).ifBlank { "Sketch" }
            saveImageBytes(context, "TRB_Flow_${slug}_$stamp.png", "image/png", pngBytes)
        } finally {
            bitmap.recycle()
        }
    }

    private fun buildStarPath(cx: Float, cy: Float, outerR: Float, innerR: Float, points: Int): Path {
        val path = Path()
        val total = points * 2
        for (i in 0 until total) {
            val r = if (i % 2 == 0) outerR else innerR
            val angle = Math.toRadians(-90.0 + i * (360.0 / total))
            val x = cx + (r * cos(angle)).toFloat()
            val y = cy + (r * sin(angle)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    private fun saveImageBytes(
        context: Context,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
    ): SavedMediaResult {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val res = runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/TRB Flow")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching null
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                        out.flush()
                    } ?: error("Could not write image output stream.")
                    val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                    resolver.update(uri, done, null, null)
                    SavedMediaResult(
                        fileName = fileName,
                        displayPath = "Pictures/TRB Flow/$fileName",
                        uriString = uri.toString(),
                        bytesWritten = bytes.size,
                    )
                } catch (e: Throwable) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw e
                }
            }.getOrNull()
            if (res != null) return res
        }

        val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
            ?: File(context.filesDir, "Pictures")
        val appDir = File(baseDir, "TRB Flow").apply { mkdirs() }
        val target = File(appDir, fileName)
        target.writeBytes(bytes)
        return SavedMediaResult(
            fileName = target.name,
            displayPath = "Pictures/TRB Flow/${target.name}",
            uriString = Uri.fromFile(target).toString(),
            bytesWritten = bytes.size,
        )
    }
}
