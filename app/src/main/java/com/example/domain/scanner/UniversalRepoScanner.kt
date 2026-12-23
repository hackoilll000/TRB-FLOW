package com.example.domain.scanner

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.util.Locale

enum class RepoHost(val label: String) {
    GITHUB("GitHub"),
    GITLAB("GitLab"),
    CODEBERG("Codeberg"),
}

enum class TargetPlatform(val label: String) {
    ANDROID("Android"),
    WINDOWS("Windows"),
    LINUX("Linux"),
    MACOS("macOS"),
    ARCHIVE("Archive"),
}

enum class PackageSourceKind(val label: String) {
    RELEASE("Release"),
    REPO_TREE("Repo Tree"),
}

data class ParsedRepoRef(
    val host: RepoHost,
    val baseApiHost: String,
    val owner: String,
    val repo: String,
    val originalUrl: String,
) {
    val slug: String get() = "$owner/$repo"
}

data class DiscoveredPackage(
    val fileName: String,
    val path: String,
    val branchOrTag: String,
    val sizeBytes: Long,
    val downloadUrl: String,
    val platform: TargetPlatform,
    val sourceKind: PackageSourceKind,
    val formatLabel: String,
    val archHint: String,
    val buildTypeHint: String,
    val isDirectlyInstallable: Boolean,
    val sha256Hint: String? = null,
)

data class RepoScanResult(
    val repo: ParsedRepoRef,
    val defaultBranch: String,
    val description: String,
    val stars: Int,
    val licenseName: String,
    val packages: List<DiscoveredPackage>,
    val truncatedTree: Boolean = false,
    val latestReleaseTag: String? = null,
    val rateLimitRemaining: Int? = null,
    val scannedAtMs: Long = System.currentTimeMillis(),
)

/**
 * Real multi-platform repository scanner discovering installable software packages
 * across GitHub, GitLab, and Codeberg — inspecting BOTH official Releases AND full
 * recursive repository file trees (finding APKs inside nested build/output folders).
 */
class UniversalRepoScanner(
    private val httpClient: OkHttpClient,
    private val githubTokenProvider: () -> String? = { null },
) {

    suspend fun scanRepository(rawUrl: String): Result<RepoScanResult> = withContext(Dispatchers.IO) {
        val parsed = parseRepoUrl(rawUrl)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Enter a valid GitHub, GitLab, or Codeberg repository URL.")
            )
        try {
            val result = when (parsed.host) {
                RepoHost.GITHUB -> scanGitHub(parsed)
                RepoHost.GITLAB -> scanGitLab(parsed)
                RepoHost.CODEBERG -> scanForgejo(parsed)
            }
            Result.success(result)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun scanGitHub(ref: ParsedRepoRef): RepoScanResult {
        val apiBase = "https://api.github.com/repos/${ref.owner}/${ref.repo}"
        val (metaBody, rateRem) = executeGet(apiBase, includeGitHubAuth = true)
        val meta = JSONObject(metaBody)
        val defaultBranch = meta.optString("default_branch", "main").ifBlank { "main" }
        val description = meta.optString("description", "").takeUnless { it == "null" }.orEmpty()
        val stars = meta.optInt("stargazers_count", 0)
        val licenseName = meta.optJSONObject("license")?.optString("spdx_id", "")?.takeUnless { it == "null" }.orEmpty()

        val found = mutableListOf<DiscoveredPackage>()
        var latestTag: String? = null

        // 1. Scan GitHub Releases
        runCatching {
            val (relBody, _) = executeGet("$apiBase/releases?per_page=10", includeGitHubAuth = true)
            val releases = JSONArray(relBody)
            for (i in 0 until releases.length()) {
                val rel = releases.getJSONObject(i)
                val tag = rel.optString("tag_name", "").ifBlank { "release" }
                if (latestTag == null && !rel.optBoolean("draft", false)) {
                    latestTag = tag
                }
                val assets = rel.optJSONArray("assets") ?: continue
                for (j in 0 until assets.length()) {
                    val asset = assets.getJSONObject(j)
                    val name = asset.optString("name", "")
                    val url = asset.optString("browser_download_url", "")
                    val size = asset.optLong("size", 0L)
                    if (name.isBlank() || url.isBlank()) continue
                    val pkg = classifyPackage(
                        fileName = name,
                        path = name,
                        branchOrTag = tag,
                        sizeBytes = size,
                        downloadUrl = url,
                        sourceKind = PackageSourceKind.RELEASE,
                    ) ?: continue
                    found.add(pkg)
                }
            }
        }

        // 2. Scan full recursive repository tree (catches APKs in root or nested folders!)
        var truncated = false
        val encodedBranch = URLEncoder.encode(defaultBranch, "UTF-8")
        val (treeBody, treeRate) = executeGet("$apiBase/git/trees/$encodedBranch?recursive=1", includeGitHubAuth = true)
        val treeJson = JSONObject(treeBody)
        truncated = treeJson.optBoolean("truncated", false)
        val tree = treeJson.optJSONArray("tree") ?: JSONArray()
        for (i in 0 until tree.length()) {
            val node = tree.getJSONObject(i)
            if (node.optString("type") != "blob") continue
            val path = node.optString("path", "")
            if (path.isBlank()) continue
            val name = path.substringAfterLast('/')
            val size = node.optLong("size", 0L)
            val rawUrl = "https://raw.githubusercontent.com/${ref.owner}/${ref.repo}/$defaultBranch/${encodePathSegments(path)}"
            val pkg = classifyPackage(
                fileName = name,
                path = path,
                branchOrTag = defaultBranch,
                sizeBytes = size,
                downloadUrl = rawUrl,
                sourceKind = PackageSourceKind.REPO_TREE,
            ) ?: continue
            found.add(pkg)
        }

        return RepoScanResult(
            repo = ref,
            defaultBranch = defaultBranch,
            description = description,
            stars = stars,
            licenseName = licenseName,
            packages = found.distinctBy { it.downloadUrl }
                .sortedWith(compareBy<DiscoveredPackage> { it.platform.ordinal }.thenBy { it.sourceKind.ordinal }.thenByDescending { it.sizeBytes }),
            truncatedTree = truncated,
            latestReleaseTag = latestTag,
            rateLimitRemaining = treeRate ?: rateRem,
        )
    }

    private fun scanGitLab(ref: ParsedRepoRef): RepoScanResult {
        val encodedId = URLEncoder.encode("${ref.owner}/${ref.repo}", "UTF-8")
        val apiBase = "https://gitlab.com/api/v4/projects/$encodedId"
        val (metaBody, _) = executeGet(apiBase, includeGitHubAuth = false)
        val meta = JSONObject(metaBody)
        val defaultBranch = meta.optString("default_branch", "main").ifBlank { "main" }
        val description = meta.optString("description", "").takeUnless { it == "null" }.orEmpty()
        val stars = meta.optInt("star_count", 0)

        val found = mutableListOf<DiscoveredPackage>()
        val (treeBody, _) = executeGet("$apiBase/repository/tree?recursive=true&per_page=100", includeGitHubAuth = false)
        val tree = JSONArray(treeBody)
        for (i in 0 until tree.length()) {
            val node = tree.getJSONObject(i)
            if (node.optString("type") != "blob") continue
            val path = node.optString("path", "")
            val name = node.optString("name", path.substringAfterLast('/'))
            val rawUrl = "https://gitlab.com/${ref.owner}/${ref.repo}/-/raw/$defaultBranch/${encodePathSegments(path)}"
            val pkg = classifyPackage(
                fileName = name,
                path = path,
                branchOrTag = defaultBranch,
                sizeBytes = 0L,
                downloadUrl = rawUrl,
                sourceKind = PackageSourceKind.REPO_TREE,
            ) ?: continue
            found.add(pkg)
        }

        return RepoScanResult(
            repo = ref,
            defaultBranch = defaultBranch,
            description = description,
            stars = stars,
            licenseName = "",
            packages = found.distinctBy { it.downloadUrl },
            truncatedTree = tree.length() >= 100,
        )
    }

    private fun scanForgejo(ref: ParsedRepoRef): RepoScanResult {
        val apiBase = "https://codeberg.org/api/v1/repos/${ref.owner}/${ref.repo}"
        val (metaBody, _) = executeGet(apiBase, includeGitHubAuth = false)
        val meta = JSONObject(metaBody)
        val defaultBranch = meta.optString("default_branch", "main").ifBlank { "main" }
        val description = meta.optString("description", "")
        val stars = meta.optInt("stars_count", 0)

        val found = mutableListOf<DiscoveredPackage>()
        runCatching {
            val (relBody, _) = executeGet("$apiBase/releases?limit=10", includeGitHubAuth = false)
            val releases = JSONArray(relBody)
            for (i in 0 until releases.length()) {
                val rel = releases.getJSONObject(i)
                val tag = rel.optString("tag_name", "release")
                val assets = rel.optJSONArray("assets") ?: continue
                for (j in 0 until assets.length()) {
                    val asset = assets.getJSONObject(j)
                    val name = asset.optString("name", "")
                    val url = asset.optString("browser_download_url", "")
                    val size = asset.optLong("size", 0L)
                    val pkg = classifyPackage(name, name, tag, size, url, PackageSourceKind.RELEASE) ?: continue
                    found.add(pkg)
                }
            }
        }
        val (treeBody, _) = executeGet("$apiBase/git/trees/$defaultBranch?recursive=1", includeGitHubAuth = false)
        val tree = JSONObject(treeBody).optJSONArray("tree") ?: JSONArray()
        for (i in 0 until tree.length()) {
            val node = tree.getJSONObject(i)
            if (node.optString("type") != "blob") continue
            val path = node.optString("path", "")
            val name = path.substringAfterLast('/')
            val size = node.optLong("size", 0L)
            val rawUrl = "https://codeberg.org/${ref.owner}/${ref.repo}/raw/branch/$defaultBranch/${encodePathSegments(path)}"
            val pkg = classifyPackage(name, path, defaultBranch, size, rawUrl, PackageSourceKind.REPO_TREE) ?: continue
            found.add(pkg)
        }

        return RepoScanResult(
            repo = ref,
            defaultBranch = defaultBranch,
            description = description,
            stars = stars,
            licenseName = "",
            packages = found.distinctBy { it.downloadUrl },
        )
    }

    private fun executeGet(url: String, includeGitHubAuth: Boolean): Pair<String, Int?> {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "Freefall-Android-UniversalScanner/1.0")
        if (includeGitHubAuth) {
            val token = githubTokenProvider()?.trim().orEmpty()
            if (token.isNotEmpty()) {
                builder.header("Authorization", "Bearer $token")
            }
        }
        httpClient.newCall(builder.build()).execute().use { resp ->
            val rem = resp.header("X-RateLimit-Remaining")?.toIntOrNull()
            if (resp.code == 403 && rem == 0) {
                throw IllegalStateException("GitHub API rate limit reached. Try again later or add an optional GitHub token in Privacy & Keys.")
            }
            if (resp.code == 404) {
                throw IllegalStateException("Repository or branch not found (HTTP 404). Make sure the repository is public.")
            }
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code}: ${resp.message.ifBlank { "Request failed" }}")
            }
            val body = resp.body?.string().orEmpty()
            return body to rem
        }
    }

    companion object {
        fun parseRepoUrl(rawInput: String): ParsedRepoRef? {
            val trimmed = rawInput.trim().removeSuffix("/").removeSuffix(".git")
            if (trimmed.isBlank()) return null

            // Allow shorthand owner/repo as GitHub
            if (!trimmed.contains("://") && trimmed.matches(Regex("""^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$"""))) {
                val parts = trimmed.split("/")
                return ParsedRepoRef(
                    host = RepoHost.GITHUB,
                    baseApiHost = "api.github.com",
                    owner = parts[0],
                    repo = parts[1],
                    originalUrl = "https://github.com/${parts[0]}/${parts[1]}",
                )
            }

            return runCatching {
                val normalized = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                    trimmed
                } else {
                    "https://$trimmed"
                }
                val uri = URI(normalized)
                val hostStr = uri.host?.lowercase(Locale.ROOT) ?: return null
                val segments = uri.path.split('/').filter { it.isNotBlank() }
                if (segments.size < 2) return null
                val owner = segments[0]
                val repo = segments[1]
                when {
                    hostStr == "github.com" || hostStr == "www.github.com" ->
                        ParsedRepoRef(RepoHost.GITHUB, "api.github.com", owner, repo, "https://github.com/$owner/$repo")
                    hostStr == "gitlab.com" || hostStr == "www.gitlab.com" ->
                        ParsedRepoRef(RepoHost.GITLAB, "gitlab.com", owner, repo, "https://gitlab.com/$owner/$repo")
                    hostStr == "codeberg.org" || hostStr == "www.codeberg.org" ->
                        ParsedRepoRef(RepoHost.CODEBERG, "codeberg.org", owner, repo, "https://codeberg.org/$owner/$repo")
                    else -> null
                }
            }.getOrNull()
        }

        fun classifyPackage(
            fileName: String,
            path: String,
            branchOrTag: String,
            sizeBytes: Long,
            downloadUrl: String,
            sourceKind: PackageSourceKind,
        ): DiscoveredPackage? {
            val lower = fileName.lowercase(Locale.ROOT)
            val (platform, format, installable) = when {
                lower.endsWith(".apk") -> Triple(TargetPlatform.ANDROID, "APK", true)
                lower.endsWith(".apks") -> Triple(TargetPlatform.ANDROID, "APKS Bundle", false)
                lower.endsWith(".xapk") -> Triple(TargetPlatform.ANDROID, "XAPK Bundle", false)
                lower.endsWith(".aab") -> Triple(TargetPlatform.ANDROID, "AAB (Build Artifact)", false)
                lower.endsWith(".exe") -> Triple(TargetPlatform.WINDOWS, "EXE", true)
                lower.endsWith(".msi") -> Triple(TargetPlatform.WINDOWS, "MSI", true)
                lower.endsWith(".msix") -> Triple(TargetPlatform.WINDOWS, "MSIX", true)
                lower.endsWith(".appx") -> Triple(TargetPlatform.WINDOWS, "APPX", true)
                lower.endsWith(".appimage") -> Triple(TargetPlatform.LINUX, "AppImage", true)
                lower.endsWith(".deb") -> Triple(TargetPlatform.LINUX, "DEB", true)
                lower.endsWith(".rpm") -> Triple(TargetPlatform.LINUX, "RPM", true)
                lower.endsWith(".flatpak") -> Triple(TargetPlatform.LINUX, "Flatpak", true)
                lower.endsWith(".snap") -> Triple(TargetPlatform.LINUX, "Snap", true)
                lower.endsWith(".dmg") -> Triple(TargetPlatform.MACOS, "DMG", true)
                lower.endsWith(".pkg") -> Triple(TargetPlatform.MACOS, "PKG", true)
                lower.endsWith(".zip") && sourceKind == PackageSourceKind.RELEASE -> Triple(TargetPlatform.ARCHIVE, "ZIP Archive", false)
                else -> return null
            }

            val archHint = when {
                lower.contains("arm64") || lower.contains("aarch64") -> "arm64-v8a"
                lower.contains("armeabi") || lower.contains("armv7") -> "armeabi-v7a"
                lower.contains("x86_64") || lower.contains("amd64") || lower.contains("x64") -> "x86_64"
                lower.contains("x86") -> "x86"
                lower.contains("universal") -> "universal"
                else -> "universal / unknown"
            }
            val buildTypeHint = when {
                lower.contains("debug") -> "debug"
                lower.contains("release") -> "release"
                lower.contains("beta") -> "beta"
                lower.contains("alpha") -> "alpha"
                lower.contains("nightly") -> "nightly"
                else -> "standard"
            }

            return DiscoveredPackage(
                fileName = fileName,
                path = path,
                branchOrTag = branchOrTag,
                sizeBytes = sizeBytes,
                downloadUrl = downloadUrl,
                platform = platform,
                sourceKind = sourceKind,
                formatLabel = format,
                archHint = archHint,
                buildTypeHint = buildTypeHint,
                isDirectlyInstallable = installable,
            )
        }

        private fun encodePathSegments(path: String): String =
            path.split('/').joinToString("/") { seg ->
                URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
            }
    }
}
