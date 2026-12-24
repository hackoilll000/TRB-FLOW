package io.github.hackoilll000.trbflow.domain.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class AppUpdateInfo(
    val hasUpdate: Boolean = false,
    val currentVersion: String = "1.0",
    val latestVersion: String = "1.0",
    val releaseTitle: String = "",
    val releaseNotes: String = "",
    val releaseUrl: String = REPO_URL,
    val apkDownloadUrl: String = "",
    val checkedAtMs: Long = 0L,
    val error: String? = null,
) {
    companion object {
        const val REPO_OWNER = "hackoilll000"
        const val REPO_NAME = "TRB-FLOW"
        const val REPO_URL = "https://github.com/hackoilll000/TRB-FLOW"
    }
}

class GitHubUpdateChecker(
    private val httpClient: OkHttpClient,
    private val currentVersionName: String,
) {
    private val _updateState = MutableStateFlow(AppUpdateInfo(currentVersion = currentVersionName))
    val updateState: StateFlow<AppUpdateInfo> = _updateState.asStateFlow()

    suspend fun checkForUpdates(): AppUpdateInfo = withContext(Dispatchers.IO) {
        val url = "https://api.github.com/repos/${AppUpdateInfo.REPO_OWNER}/${AppUpdateInfo.REPO_NAME}/releases/latest"
        val result = runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@use AppUpdateInfo(
                        hasUpdate = false,
                        currentVersion = currentVersionName,
                        latestVersion = currentVersionName,
                        checkedAtMs = System.currentTimeMillis(),
                        error = if (resp.code == 404) "No GitHub releases published yet." else "HTTP ${resp.code}",
                    )
                }
                val json = JSONObject(resp.body?.string().orEmpty())
                parseReleaseJson(json)
            }
        }.getOrElse { err ->
            AppUpdateInfo(
                hasUpdate = false,
                currentVersion = currentVersionName,
                latestVersion = currentVersionName,
                checkedAtMs = System.currentTimeMillis(),
                error = err.message ?: "Offline",
            )
        }
        _updateState.value = result
        result
    }

    internal fun parseReleaseJson(json: JSONObject): AppUpdateInfo {
        val tag = json.optString("tag_name", currentVersionName).removePrefix("v").trim()
        val htmlUrl = json.optString("html_url", AppUpdateInfo.REPO_URL)
        val title = json.optString("name", "TRB Flow $tag")
        val body = json.optString("body", "").take(600)
        var apkUrl = ""
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val dl = asset.optString("browser_download_url", "")
                if (dl.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = dl
                    break
                }
            }
        }
        return AppUpdateInfo(
            hasUpdate = compareSemVer(tag, currentVersionName) > 0,
            currentVersion = currentVersionName,
            latestVersion = tag.ifBlank { currentVersionName },
            releaseTitle = title,
            releaseNotes = body,
            releaseUrl = htmlUrl,
            apkDownloadUrl = apkUrl,
            checkedAtMs = System.currentTimeMillis(),
        )
    }

    companion object {
        fun compareSemVer(a: String, b: String): Int {
            val partsA = a.removePrefix("v").split('.').mapNotNull { it.takeWhile(Char::isDigit).toIntOrNull() }
            val partsB = b.removePrefix("v").split('.').mapNotNull { it.takeWhile(Char::isDigit).toIntOrNull() }
            val maxLen = maxOf(partsA.size, partsB.size)
            for (i in 0 until maxLen) {
                val va = partsA.getOrElse(i) { 0 }
                val vb = partsB.getOrElse(i) { 0 }
                if (va != vb) return va.compareTo(vb)
            }
            return 0
        }
    }
}
