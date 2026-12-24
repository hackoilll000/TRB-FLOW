package io.github.hackoilll000.trbflow.domain.huggingface

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

data class HuggingFaceModelSummary(
    val repoId: String,
    val author: String,
    val downloads: Long,
    val likes: Long,
    val tags: List<String>,
)

data class HuggingFaceGgufFile(
    val repoId: String,
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String,
    val quantization: String,
    val downloadUrl: String,
)

class HuggingFaceApiClient(
    private val httpClient: OkHttpClient,
) {
    suspend fun searchGgufRepos(query: String, limit: Int = 20): Result<List<HuggingFaceModelSummary>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encoded = URLEncoder.encode(query.ifBlank { "gguf qwen" }, "UTF-8")
                val url = "https://huggingface.co/api/models?search=$encoded&filter=gguf&sort=downloads&direction=-1&limit=$limit"
                val req = Request.Builder().url(url).get().build()
                httpClient.newCall(req).execute().use { resp ->
                    check(resp.isSuccessful) { "Hugging Face search failed (HTTP ${resp.code})" }
                    val body = resp.body?.string().orEmpty()
                    val arr = JSONArray(body)
                    buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                            val tagsArr = obj.optJSONArray("tags")
                            val tags = buildList {
                                if (tagsArr != null) {
                                    for (t in 0 until minOf(tagsArr.length(), 8)) {
                                        add(tagsArr.optString(t))
                                    }
                                }
                            }
                            add(
                                HuggingFaceModelSummary(
                                    repoId = id,
                                    author = id.substringBefore('/', "community"),
                                    downloads = obj.optLong("downloads", 0L),
                                    likes = obj.optLong("likes", 0L),
                                    tags = tags,
                                )
                            )
                        }
                    }
                }
            }
        }

    suspend fun listRepoGgufFiles(repoId: String): Result<List<HuggingFaceGgufFile>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "https://huggingface.co/api/models/$repoId/tree/main"
                val req = Request.Builder().url(url).get().build()
                httpClient.newCall(req).execute().use { resp ->
                    check(resp.isSuccessful) { "Repo inspect failed (HTTP ${resp.code})" }
                    val arr = JSONArray(resp.body?.string().orEmpty())
                    parseTreeArray(repoId, arr)
                }
            }
        }

    internal fun parseTreeArray(repoId: String, arr: JSONArray): List<HuggingFaceGgufFile> = buildList {
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val path = obj.optString("path")
            if (!path.endsWith(".gguf", ignoreCase = true)) continue
            val lfs: JSONObject? = obj.optJSONObject("lfs")
            val size = lfs?.optLong("size", 0L)?.takeIf { it > 0L } ?: obj.optLong("size", 0L)
            val sha = lfs?.optString("oid", "").orEmpty()
            add(
                HuggingFaceGgufFile(
                    repoId = repoId,
                    fileName = path.substringAfterLast('/'),
                    sizeBytes = size,
                    sha256 = sha,
                    quantization = inferQuantization(path),
                    downloadUrl = "https://huggingface.co/$repoId/resolve/main/$path?download=true",
                )
            )
        }
    }.sortedBy { it.sizeBytes }

    companion object {
        fun inferQuantization(fileName: String): String {
            val upper = fileName.uppercase()
            val candidates = listOf("Q2_K", "Q3_K_S", "Q3_K_M", "Q4_0", "Q4_K_S", "Q4_K_M", "Q5_K_S", "Q5_K_M", "Q6_K", "Q8_0")
            return candidates.firstOrNull { upper.contains(it) } ?: "GGUF"
        }
    }
}
