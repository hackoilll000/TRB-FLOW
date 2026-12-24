package io.github.hackoilll000.trbflow.domain.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class RemotePolicyState(
    val killSwitchTriggered: Boolean = false,
    val bannerMessage: String = "",
    val latestVersionCode: Int = 1,
    val latestVersionName: String = "1.0",
    val lastCheckedMs: Long = 0L,
)

class RemoteControlManager(
    private val httpClient: OkHttpClient,
    private val currentVersionCode: Int,
) {
    private val _policyState = MutableStateFlow(RemotePolicyState(latestVersionCode = currentVersionCode))
    val policyState: StateFlow<RemotePolicyState> = _policyState.asStateFlow()

    suspend fun refreshRemotePolicy(policyUrl: String): RemotePolicyState = withContext(Dispatchers.IO) {
        val clean = policyUrl.trim()
        if (clean.isBlank() || !clean.startsWith("https://", ignoreCase = true)) {
            return@withContext _policyState.value
        }
        val updated = runCatching {
            val req = Request.Builder().url(clean).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use _policyState.value
                val json = JSONObject(resp.body?.string().orEmpty())
                val minSupported = json.optInt("min_supported_version_code", currentVersionCode)
                val killed = json.optBoolean("kill_switch", false) || currentVersionCode < minSupported
                RemotePolicyState(
                    killSwitchTriggered = killed,
                    bannerMessage = json.optString("message", "").trim(),
                    latestVersionCode = json.optInt("latest_version_code", currentVersionCode),
                    latestVersionName = json.optString("latest_version_name", "1.0"),
                    lastCheckedMs = System.currentTimeMillis(),
                )
            }
        }.getOrElse { _policyState.value }

        _policyState.value = updated
        updated
    }

    fun clearKillSwitchForOffline() {
        _policyState.value = _policyState.value.copy(killSwitchTriggered = false)
    }
}
