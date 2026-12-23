package com.example.domain.remote

import com.example.BuildConfig
import com.example.domain.scanner.TargetPlatform
import com.example.domain.scanner.UniversalRepoScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class GitHubUpdateInfo(
    val latestTag: String,
    val downloadUrl: String,
    val assetName: String,
    val sizeBytes: Long,
    val repoUrl: String,
    val updateRequired: Boolean,
    val message: String,
)

/**
 * Checks a GitHub repository (both Releases and nested APK files in the repo tree)
 * for newer versions than the currently installed Freefall build.
 */
class GitHubUpdateChecker(
    private val scanner: UniversalRepoScanner,
    private val installedVersionNameProvider: () -> String = { BuildConfig.VERSION_NAME },
) {
    suspend fun checkForUpdate(repoUrlOrSlug: String): Result<GitHubUpdateInfo?> = withContext(Dispatchers.IO) {
        if (repoUrlOrSlug.isBlank()) return@withContext Result.success(null)
        val scan = scanner.scanRepository(repoUrlOrSlug).getOrElse { return@withContext Result.failure(it) }
        val apkCandidates = scan.packages.filter { it.platform == TargetPlatform.ANDROID && it.isDirectlyInstallable }
        val bestApk = apkCandidates.firstOrNull { it.buildTypeHint == "release" } ?: apkCandidates.firstOrNull()
        val latestTag = scan.latestReleaseTag ?: return@withContext Result.success(null)
        val currentVersion = installedVersionNameProvider()

        if (!isNewerVersion(latestTag, currentVersion)) {
            return@withContext Result.success(null)
        }

        Result.success(
            GitHubUpdateInfo(
                latestTag = latestTag,
                downloadUrl = bestApk?.downloadUrl ?: "${scan.repo.originalUrl}/releases/latest",
                assetName = bestApk?.fileName ?: "Latest release on GitHub",
                sizeBytes = bestApk?.sizeBytes ?: 0L,
                repoUrl = scan.repo.originalUrl,
                updateRequired = true,
                message = "A newer release ($latestTag) of TRB Flow is available! Update now to get the latest offline AI fixes and cursor improvements.",
            )
        )
    }

    companion object {
        const val DEFAULT_GITHUB_UPDATE_REPO = "https://github.com/hackoilll000/TRB-Flow"

        /** Compares version strings like "v1.2.3" vs "1.2.0" cleanly. */
        fun isNewerVersion(candidateTag: String, currentVersion: String): Boolean {
            val a = parseNumericParts(candidateTag)
            val b = parseNumericParts(currentVersion)
            if (a.isEmpty() || b.isEmpty()) return false
            val maxLen = maxOf(a.size, b.size)
            for (i in 0 until maxLen) {
                val av = a.getOrElse(i) { 0 }
                val bv = b.getOrElse(i) { 0 }
                if (av > bv) return true
                if (av < bv) return false
            }
            return false
        }

        private fun parseNumericParts(raw: String): List<Int> =
            Regex("""\d+""").findAll(raw).mapNotNull { it.value.toIntOrNull() }.toList()
    }
}
