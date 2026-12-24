package io.github.hackoilll000.trbflow.domain.scanner

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

enum class RepoHost { GITHUB, GITLAB, CODEBERG, GENERIC_HTTPS }

data class RepoDownloadAsset(
    val name: String,
    val sizeBytes: Long,
    val url: String,
    val category: String,
)

data class RepoScanResult(
    val repoUrl: String,
    val host: RepoHost,
    val owner: String,
    val name: String,
    val defaultBranch: String,
    val description: String,
    val stars: Int,
    val licenseName: String,
    val releaseTag: String,
    val releaseAssets: List<RepoDownloadAsset>,
    val treeHighlights: List<String>,
    val readmePreview: String,
    val summary: String,
)

class UniversalRepoScanner(
    private val httpClient: OkHttpClient,
) {
    suspend fun scanRepository(inputUrl: String): Result<RepoScanResult> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = normalizeUrl(inputUrl)
            val parsed = parseRepoCoordinates(normalized)
            when (parsed.host) {
                RepoHost.GITHUB -> scanGitHub(normalized, parsed.owner, parsed.repo)
                RepoHost.GITLAB -> scanGitLab(normalized, parsed.owner, parsed.repo)
                RepoHost.CODEBERG -> scanCodeberg(normalized, parsed.owner, parsed.repo)
                RepoHost.GENERIC_HTTPS -> scanGeneric(normalized)
            }
        }
    }

    private fun scanGitHub(repoUrl: String, owner: String, repo: String): RepoScanResult {
        val metaReq = Request.Builder().url("https://api.github.com/repos/$owner/$repo").build()
        val meta = httpClient.newCall(metaReq).execute().use { resp ->
            check(resp.isSuccessful) { "GitHub API returned HTTP ${resp.code}" }
            JSONObject(resp.body?.string().orEmpty())
        }
        val branch = meta.optString("default_branch", "main")
        val desc = meta.optString("description", "")
        val stars = meta.optInt("stargazers_count", 0)
        val license = meta.optJSONObject("license")?.optString("spdx_id", "Unknown") ?: "Unknown"

        var releaseTag = ""
        val assets = mutableListOf<RepoDownloadAsset>()
        runCatching {
            val relReq = Request.Builder().url("https://api.github.com/repos/$owner/$repo/releases/latest").build()
            httpClient.newCall(relReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val rel = JSONObject(resp.body?.string().orEmpty())
                    releaseTag = rel.optString("tag_name", "")
                    val arr = rel.optJSONArray("assets")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val a = arr.optJSONObject(i) ?: continue
                            val assetName = a.optString("name", "asset")
                            assets.add(
                                RepoDownloadAsset(
                                    name = assetName,
                                    sizeBytes = a.optLong("size", 0L),
                                    url = a.optString("browser_download_url", ""),
                                    category = classifyAsset(assetName),
                                )
                            )
                        }
                    }
                }
            }
        }

        val highlights = mutableListOf<String>()
        runCatching {
            val treeReq = Request.Builder().url("https://api.github.com/repos/$owner/$repo/git/trees/$branch?recursive=1").build()
            httpClient.newCall(treeReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val tree = JSONObject(resp.body?.string().orEmpty()).optJSONArray("tree") ?: JSONArray()
                    for (i in 0 until minOf(tree.length(), 400)) {
                        val path = tree.optJSONObject(i)?.optString("path", "").orEmpty()
                        if (isInterestingPath(path)) highlights.add(path)
                    }
                }
            }
        }

        val readme = fetchText("https://raw.githubusercontent.com/$owner/$repo/$branch/README.md").take(1400)
        return RepoScanResult(
            repoUrl = repoUrl,
            host = RepoHost.GITHUB,
            owner = owner,
            name = repo,
            defaultBranch = branch,
            description = desc,
            stars = stars,
            licenseName = license,
            releaseTag = releaseTag,
            releaseAssets = assets,
            treeHighlights = highlights.take(25),
            readmePreview = readme,
            summary = "Scanned $owner/$repo ($branch): ${assets.size} release asset(s), ${highlights.size} key file(s).",
        )
    }

    private fun scanGitLab(repoUrl: String, owner: String, repo: String): RepoScanResult {
        val encoded = URLEncoder.encode("$owner/$repo", "UTF-8")
        val req = Request.Builder().url("https://gitlab.com/api/v4/projects/$encoded").build()
        val obj = httpClient.newCall(req).execute().use { resp ->
            check(resp.isSuccessful) { "GitLab API returned HTTP ${resp.code}" }
            JSONObject(resp.body?.string().orEmpty())
        }
        val branch = obj.optString("default_branch", "main")
        val readme = fetchText("https://gitlab.com/$owner/$repo/-/raw/$branch/README.md").take(1400)
        return RepoScanResult(
            repoUrl = repoUrl,
            host = RepoHost.GITLAB,
            owner = owner,
            name = repo,
            defaultBranch = branch,
            description = obj.optString("description", ""),
            stars = obj.optInt("star_count", 0),
            licenseName = "See repository",
            releaseTag = "",
            releaseAssets = emptyList(),
            treeHighlights = emptyList(),
            readmePreview = readme,
            summary = "Scanned GitLab $owner/$repo ($branch).",
        )
    }

    private fun scanCodeberg(repoUrl: String, owner: String, repo: String): RepoScanResult {
        val req = Request.Builder().url("https://codeberg.org/api/v1/repos/$owner/$repo").build()
        val obj = httpClient.newCall(req).execute().use { resp ->
            check(resp.isSuccessful) { "Codeberg API returned HTTP ${resp.code}" }
            JSONObject(resp.body?.string().orEmpty())
        }
        val branch = obj.optString("default_branch", "main")
        val readme = fetchText("https://codeberg.org/$owner/$repo/raw/branch/$branch/README.md").take(1400)
        return RepoScanResult(
            repoUrl = repoUrl,
            host = RepoHost.CODEBERG,
            owner = owner,
            name = repo,
            defaultBranch = branch,
            description = obj.optString("description", ""),
            stars = obj.optInt("stars_count", 0),
            licenseName = "See repository",
            releaseTag = "",
            releaseAssets = emptyList(),
            treeHighlights = emptyList(),
            readmePreview = readme,
            summary = "Scanned Codeberg $owner/$repo ($branch).",
        )
    }

    private fun scanGeneric(repoUrl: String): RepoScanResult {
        val body = fetchText(repoUrl).take(1400)
        return RepoScanResult(
            repoUrl = repoUrl,
            host = RepoHost.GENERIC_HTTPS,
            owner = "web",
            name = repoUrl.removePrefix("https://").substringBefore('/'),
            defaultBranch = "main",
            description = "HTTPS inspection complete",
            stars = 0,
            licenseName = "N/A",
            releaseTag = "",
            releaseAssets = emptyList(),
            treeHighlights = emptyList(),
            readmePreview = body,
            summary = "Fetched HTTPS source metadata.",
        )
    }

    private fun fetchText(url: String): String = runCatching {
        val req = Request.Builder().url(url).build()
        httpClient.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
        }
    }.getOrDefault("")

    private fun isInterestingPath(path: String): Boolean {
        val lower = path.lowercase()
        return lower.endsWith(".gguf") || lower.endsWith(".apk") || lower.endsWith(".kt") ||
            lower.endsWith(".py") || lower.endsWith("build.gradle.kts") ||
            lower == "readme.md" || lower == "package.json" || lower == "requirements.txt"
    }

    private fun classifyAsset(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".apk") -> "APK"
            lower.endsWith(".aab") -> "AAB"
            lower.endsWith(".gguf") -> "GGUF Model"
            lower.endsWith(".zip") || lower.endsWith(".tar.gz") -> "Archive"
            else -> "Binary"
        }
    }

    internal data class ParsedRepo(val host: RepoHost, val owner: String, val repo: String)

    internal fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim().removeSuffix(".git").trimEnd('/')
        return if (trimmed.startsWith("https://", ignoreCase = true)) trimmed
        else if (trimmed.startsWith("http://", ignoreCase = true)) "https://${trimmed.removePrefix("http://")}"
        else "https://$trimmed"
    }

    internal fun parseRepoCoordinates(url: String): ParsedRepo {
        val clean = url.removePrefix("https://").removePrefix("http://")
        val segments = clean.split('/').filter { it.isNotBlank() }
        val hostStr = segments.firstOrNull()?.lowercase().orEmpty()
        val owner = segments.getOrNull(1).orEmpty()
        val repo = segments.getOrNull(2).orEmpty()
        val host = when {
            hostStr.contains("github.com") && owner.isNotBlank() && repo.isNotBlank() -> RepoHost.GITHUB
            hostStr.contains("gitlab.com") && owner.isNotBlank() && repo.isNotBlank() -> RepoHost.GITLAB
            hostStr.contains("codeberg.org") && owner.isNotBlank() && repo.isNotBlank() -> RepoHost.CODEBERG
            else -> RepoHost.GENERIC_HTTPS
        }
        return ParsedRepo(host, owner, repo)
    }
}
