package com.example.domain.huggingface

import com.example.core.security.SecretRedactor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class HfModelSummary(
    val repoId: String,
    val author: String,
    val modelName: String,
    val downloads: Long,
    val likes: Long,
    val pipelineTag: String?,
    val capability: String,
    val architecture: String,
    val license: String,
    val gated: Boolean,
    val isGguf: Boolean,
    val tags: List<String>,
    val lastModified: String?,
)

data class HfGgufFile(
    val fileName: String,
    val sizeBytes: Long,
    val sha256Oid: String?,
    val quantization: String,
    val downloadUrl: String,
)

data class HfSplitModelGroup(
    val groupName: String,
    val quantization: String,
    val partCount: Int,
    val totalSizeBytes: Long,
)

data class HfModelDetail(
    val summary: HfModelSummary,
    val ggufFiles: List<HfGgufFile>,
    val splitGroups: List<HfSplitModelGroup> = emptyList(),
    val hiddenAuxiliaryCount: Int = 0,
    val totalSiblings: Int,
)

data class RecommendedOfflineModel(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val badge: String,
    val sizeLabel: String,
    val ramNeededLabel: String,
    val summary: HfModelSummary,
    val file: HfGgufFile,
)

/**
 * Live-verified, ungated, single-file mobile GGUF models with exact byte sizes and SHA-256 hashes.
 * Zero split shards, zero LoRA add-ons, tuned for Android phones (including 6 GB RAM devices).
 */
object RecommendedOfflineModels {
    val catalog: List<RecommendedOfflineModel> = listOf(
        RecommendedOfflineModel(
            id = "smollm2-360m",
            displayName = "SmolLM2 360M",
            subtitle = "Ultra-fast · Instant offline chat & basic commands",
            badge = "FASTEST",
            sizeLabel = "258 MB",
            ramNeededLabel = "~450 MB RAM",
            summary = HfModelSummary(
                repoId = "bartowski/SmolLM2-360M-Instruct-GGUF",
                author = "bartowski",
                modelName = "SmolLM2-360M-Instruct-GGUF",
                downloads = 100_000L,
                likes = 100L,
                pipelineTag = "text-generation",
                capability = "Text",
                architecture = "smollm",
                license = "apache-2.0",
                gated = false,
                isGguf = true,
                tags = listOf("gguf", "recommended"),
                lastModified = null,
            ),
            file = HfGgufFile(
                fileName = "SmolLM2-360M-Instruct-Q4_K_M.gguf",
                sizeBytes = 270_590_880L,
                sha256Oid = "2fa3f013dcdd7b99f9b237717fa0b12d75bbb89984cc1274be1471a465bac9c2",
                quantization = "Q4_K_M",
                downloadUrl = "https://huggingface.co/bartowski/SmolLM2-360M-Instruct-GGUF/resolve/main/SmolLM2-360M-Instruct-Q4_K_M.gguf",
            ),
        ),
        RecommendedOfflineModel(
            id = "qwen25-0.5b",
            displayName = "Qwen 2.5 0.5B",
            subtitle = "Balanced · Smart, multilingual (EN/HI/BN) & light",
            badge = "RECOMMENDED",
            sizeLabel = "469 MB",
            ramNeededLabel = "~650 MB RAM",
            summary = HfModelSummary(
                repoId = "Qwen/Qwen2.5-0.5B-Instruct-GGUF",
                author = "Qwen",
                modelName = "Qwen2.5-0.5B-Instruct-GGUF",
                downloads = 500_000L,
                likes = 500L,
                pipelineTag = "text-generation",
                capability = "Text",
                architecture = "qwen",
                license = "apache-2.0",
                gated = false,
                isGguf = true,
                tags = listOf("gguf", "recommended"),
                lastModified = null,
            ),
            file = HfGgufFile(
                fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
                sizeBytes = 491_400_032L,
                sha256Oid = "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db",
                quantization = "Q4_K_M",
                downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf",
            ),
        ),
        RecommendedOfflineModel(
            id = "llama32-1b",
            displayName = "Llama 3.2 1B",
            subtitle = "Strong reasoning & instruction following",
            badge = "BALANCED",
            sizeLabel = "770 MB",
            ramNeededLabel = "~950 MB RAM",
            summary = HfModelSummary(
                repoId = "bartowski/Llama-3.2-1B-Instruct-GGUF",
                author = "bartowski",
                modelName = "Llama-3.2-1B-Instruct-GGUF",
                downloads = 400_000L,
                likes = 400L,
                pipelineTag = "text-generation",
                capability = "Text",
                architecture = "llama3",
                license = "llama3.2",
                gated = false,
                isGguf = true,
                tags = listOf("gguf", "recommended"),
                lastModified = null,
            ),
            file = HfGgufFile(
                fileName = "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
                sizeBytes = 807_694_464L,
                sha256Oid = "6f85a640a97cf2bf5b8e764087b1e83da0fdb51d7c9fab7d0fece9385611df83",
                quantization = "Q4_K_M",
                downloadUrl = "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            ),
        ),
        RecommendedOfflineModel(
            id = "qwen25-1.5b",
            displayName = "Qwen 2.5 1.5B",
            subtitle = "Best quality for 6 GB+ RAM · Multilingual",
            badge = "BEST QUALITY",
            sizeLabel = "1.07 GB",
            ramNeededLabel = "~1.2 GB RAM",
            summary = HfModelSummary(
                repoId = "Qwen/Qwen2.5-1.5B-Instruct-GGUF",
                author = "Qwen",
                modelName = "Qwen2.5-1.5B-Instruct-GGUF",
                downloads = 800_000L,
                likes = 800L,
                pipelineTag = "text-generation",
                capability = "Text",
                architecture = "qwen",
                license = "apache-2.0",
                gated = false,
                isGguf = true,
                tags = listOf("gguf", "recommended"),
                lastModified = null,
            ),
            file = HfGgufFile(
                fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
                sizeBytes = 1_117_320_736L,
                sha256Oid = "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e",
                quantization = "Q4_K_M",
                downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
            ),
        ),
    )
}

enum class HfCategoryFilter(val label: String, val pipelineTag: String?) {
    ALL("All GGUF", null),
    TEXT("Text / Plan", "text-generation"),
    VISION("Vision", "image-text-to-text"),
    EMBEDDING("Embedding", "feature-extraction"),
    SPEECH("Speech", "automatic-speech-recognition"),
}

/**
 * Real Hugging Face Hub REST API client for GGUF model discovery, filtering, and file inspection.
 * Never downloads or executes repository Python/JS code.
 */
class HuggingFaceApiClient(
    private val baseClient: OkHttpClient,
    private val tokenProvider: () -> String?,
) {
    private fun client(): OkHttpClient = baseClient.newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private fun Request.Builder.withStandardHeaders(includeAuth: Boolean = true): Request.Builder {
        header("User-Agent", "Freefall-Android/1.0")
        if (includeAuth) {
            val token = tokenProvider()?.trim().orEmpty()
            if (token.isNotEmpty()) {
                SecretRedactor.registerSecret(token)
                header("Authorization", "Bearer $token")
            }
        }
        return this
    }

    /**
     * Tests real end-to-end Hugging Face model download reachability including 302 CDN redirect
     * and binary GGUF magic bytes using a tiny 64-byte HTTP Range request.
     */
    suspend fun probeDownloadConnectivity(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val startMs = System.currentTimeMillis()
            val probeUrl = RecommendedOfflineModels.catalog.first().file.downloadUrl
            val req = Request.Builder()
                .url(probeUrl)
                .withStandardHeaders(includeAuth = false)
                .header("Accept-Encoding", "identity")
                .header("Range", "bytes=0-63")
                .get()
                .build()
            client().newCall(req).execute().use { resp ->
                val latency = System.currentTimeMillis() - startMs
                val code = resp.code
                val finalHost = resp.request.url.host
                val body = resp.body?.bytes() ?: ByteArray(0)
                if (code != 200 && code != 206) {
                    throw IllegalStateException("HTTP $code from $finalHost: ${SecretRedactor.redact(resp.message)}")
                }
                if (!ModelDownloadManager.isGgufMagic(body)) {
                    val ct = resp.header("Content-Type").orEmpty().ifBlank { "unknown" }
                    throw IllegalStateException("Unexpected response from $finalHost (HTTP $code, type: $ct).")
                }
                "Connected to $finalHost (${latency} ms · GGUF OK)"
            }
        }
    }

    suspend fun searchGgufModels(
        query: String,
        category: HfCategoryFilter = HfCategoryFilter.ALL,
        sort: String = "downloads",
        limit: Int = 24,
    ): Result<List<HfModelSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val urlBuilder = "https://huggingface.co/api/models".toHttpUrl().newBuilder()
                .addQueryParameter("filter", "gguf")
                .addQueryParameter("sort", sort)
                .addQueryParameter("direction", "-1")
                .addQueryParameter("limit", limit.coerceIn(5, 50).toString())
            if (query.isNotBlank()) {
                urlBuilder.addQueryParameter("search", query.trim())
            }
            category.pipelineTag?.let { urlBuilder.addQueryParameter("pipeline_tag", it) }

            val req = Request.Builder()
                .url(urlBuilder.build())
                .withStandardHeaders()
                .get()
                .build()

            client().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Hugging Face Hub HTTP ${resp.code}: ${SecretRedactor.redact(resp.message)}")
                }
                val body = resp.body?.string().orEmpty()
                val arr = JSONArray(body)
                (0 until arr.length()).mapNotNull { i ->
                    val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                    parseSummary(obj)
                }
            }
        }
    }

    suspend fun fetchModelDetail(repoId: String): Result<HfModelDetail> = withContext(Dispatchers.IO) {
        runCatching {
            val apiUrl = buildModelApiUrl(repoId)
            val req = Request.Builder()
                .url(apiUrl)
                .withStandardHeaders()
                .get()
                .build()

            client().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val hint = if (resp.code == 401 || resp.code == 403) {
                        "This model may be gated. Add your Hugging Face access token in Privacy & Security."
                    } else {
                        SecretRedactor.redact(resp.message)
                    }
                    throw IllegalStateException("HTTP ${resp.code}: $hint")
                }
                parseModelDetailJson(repoId, resp.body?.string().orEmpty())
            }
        }
    }

    internal fun buildModelApiUrl(repoId: String): okhttp3.HttpUrl {
        val parts = repoId.split("/").filter { it.isNotBlank() }
        require(parts.size >= 2 && parts.none { it == "." || it == ".." }) {
            "Invalid Hugging Face repository ID."
        }
        val builder = "https://huggingface.co/api/models".toHttpUrl().newBuilder()
        parts.forEach { builder.addPathSegment(it) }
        builder.addQueryParameter("blobs", "true")
        return builder.build()
    }

    internal fun buildResolveUrl(repoId: String, fileName: String): String {
        val repoParts = repoId.split("/").filter { it.isNotBlank() }
        require(repoParts.size >= 2 && repoParts.none { it == "." || it == ".." }) {
            "Invalid Hugging Face repository ID."
        }
        val fileParts = fileName.split("/").filter { it.isNotBlank() }
        require(fileParts.isNotEmpty() && fileParts.none { it == "." || it == ".." }) {
            "Invalid Hugging Face file path."
        }
        val builder = "https://huggingface.co".toHttpUrl().newBuilder()
        repoParts.forEach { builder.addPathSegment(it) }
        builder.addPathSegment("resolve").addPathSegment("main")
        fileParts.forEach { builder.addPathSegment(it) }
        return builder.build().toString()
    }

    internal fun parseModelDetailJson(repoId: String, jsonBody: String): HfModelDetail {
        val obj = JSONObject(jsonBody)
        val summary = parseSummary(obj) ?: throw IllegalStateException("Malformed model response.")
        val siblings = obj.optJSONArray("siblings") ?: JSONArray()
        val standaloneFiles = mutableListOf<HfGgufFile>()
        val splitBuckets = linkedMapOf<String, MutableList<Pair<GgufInspector.SplitShardInfo, Long>>>()
        var hiddenAux = 0

        for (i in 0 until siblings.length()) {
            val s = siblings.optJSONObject(i) ?: continue
            val name = s.optString("rfilename")
            if (!name.lowercase().endsWith(".gguf")) continue
            val lfs = s.optJSONObject("lfs")
            val lfsSize = lfs?.optLong("size", 0L) ?: 0L
            val size = if (lfsSize > 0L) lfsSize else s.optLong("size", 0L)

            val splitInfo = GgufInspector.parseSplitShardInfo(name)
            if (splitInfo != null) {
                splitBuckets.getOrPut(splitInfo.groupKey) { mutableListOf() }.add(splitInfo to size)
                continue
            }

            if (GgufInspector.isAuxiliaryFile(name)) {
                hiddenAux++
                continue
            }

            val sha256 = lfs?.optString("sha256")
                ?.trim()
                ?.takeIf { it.length == 64 }
                ?: lfs?.optString("oid")
                    ?.removePrefix("sha256:")
                    ?.trim()
                    ?.takeIf { it.length == 64 }

            standaloneFiles.add(
                HfGgufFile(
                    fileName = name,
                    sizeBytes = size,
                    sha256Oid = sha256,
                    quantization = GgufInspector.inferQuantization(name),
                    downloadUrl = buildResolveUrl(summary.repoId, name),
                )
            )
        }

        val splitGroups = splitBuckets.map { (groupKey, parts) ->
            HfSplitModelGroup(
                groupName = groupKey,
                quantization = GgufInspector.inferQuantization(groupKey),
                partCount = parts.maxOfOrNull { it.first.partTotal } ?: parts.size,
                totalSizeBytes = parts.sumOf { it.second },
            )
        }.sortedBy { it.totalSizeBytes }

        return HfModelDetail(
            summary = summary,
            ggufFiles = standaloneFiles.sortedBy { it.sizeBytes },
            splitGroups = splitGroups,
            hiddenAuxiliaryCount = hiddenAux,
            totalSiblings = siblings.length(),
        )
    }

    private fun parseSummary(obj: JSONObject): HfModelSummary? {
        val id = obj.optString("id").ifBlank { obj.optString("modelId") }
        if (id.isBlank()) return null
        val parts = id.split("/")
        val tagsArr = obj.optJSONArray("tags") ?: JSONArray()
        val tags = (0 until tagsArr.length()).mapNotNull { tagsArr.optString(it).takeIf { t -> t.isNotBlank() } }
        val license = tags.firstOrNull { it.startsWith("license:") }?.removePrefix("license:") ?: "check repo card"
        val pipelineTag = obj.optString("pipeline_tag").takeIf { it.isNotBlank() }
        val gatedValue = obj.opt("gated")
        val gated = when (gatedValue) {
            is Boolean -> gatedValue
            is String -> gatedValue.equals("auto", true) || gatedValue.equals("manual", true)
            null -> false
            else -> false
        }
        return HfModelSummary(
            repoId = id,
            author = parts.firstOrNull().orEmpty(),
            modelName = parts.drop(1).joinToString("/").ifBlank { id },
            downloads = obj.optLong("downloads", 0L),
            likes = obj.optLong("likes", 0L),
            pipelineTag = pipelineTag,
            capability = GgufInspector.inferCapability(pipelineTag, tags, id),
            architecture = GgufInspector.inferArchitecture(id, id),
            license = license,
            gated = gated,
            isGguf = tags.any { it.equals("gguf", true) } || id.contains("gguf", true),
            tags = tags.take(12),
            lastModified = obj.optString("lastModified").takeIf { it.isNotBlank() },
        )
    }
}
