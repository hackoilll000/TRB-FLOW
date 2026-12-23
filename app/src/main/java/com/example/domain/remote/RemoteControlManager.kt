package com.example.domain.remote

import android.content.Context
import android.content.SharedPreferences
import com.example.BuildConfig
import com.example.core.logging.SanitizedLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URI

/**
 * Remote app policy payload fetched from a static HTTPS JSON file
 * (e.g. GitHub Pages, Cloudflare Pages, or any HTTPS host).
 *
 * Designed so the publisher can remotely toggle maintenance/facility-off,
 * enforce mandatory version updates, display optional update banners,
 * or enable a future paid-access notice without changing app code.
 */
data class RemotePolicy(
    val facilityEnabled: Boolean = true,
    val minSupportedVersionCode: Int = 1,
    val latestVersionCode: Int = BuildConfig.VERSION_CODE,
    val updateUrl: String = "",
    val disabledMessage: String = "Your facility has been turned off. You cannot use this app anymore until you install the latest update.",
    val updateMessage: String = "A required update is available. Please install the latest version to continue using TRB Flow.",
    val paywallEnabled: Boolean = false,
    val paywallMessage: String = "Free beta access has ended. Please update or activate access to continue using TRB Flow.",
    val paywallUrl: String = "",
    val bannerMessage: String = "",
    val fetchedAtMs: Long = 0L,
)

enum class RemoteGateMode {
    NONE,
    FACILITY_OFF,
    FORCE_UPDATE,
    PAYWALL,
}

data class RemoteGateEvaluation(
    val mode: RemoteGateMode,
    val title: String,
    val message: String,
    val actionUrl: String,
    val actionLabel: String,
    val optionalBanner: String? = null,
)

data class RemoteControlUiState(
    val policy: RemotePolicy = RemotePolicy(),
    val evaluation: RemoteGateEvaluation = RemoteGateEvaluation(RemoteGateMode.NONE, "", "", "", ""),
    val isChecking: Boolean = false,
    val configuredUrl: String = "",
    val lastStatusText: String = "Offline mode · No remote endpoint configured",
    val bannerDismissedForVersion: Int = 0,
)

class RemoteControlManager(
    context: Context,
    private val httpClient: OkHttpClient,
    private val installedVersionCodeProvider: () -> Int = { BuildConfig.VERSION_CODE },
    private val endpointUrlProvider: () -> String = { DEFAULT_ENDPOINT_URL },
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(buildInitialState())
    val state: StateFlow<RemoteControlUiState> = _state.asStateFlow()

    private fun buildInitialState(): RemoteControlUiState {
        val url = effectiveUrl()
        val cachedJson = prefs.getString(KEY_CACHED_JSON, null)
        val cachedPolicy = cachedJson?.let { runCatching { parsePolicy(it, prefs.getLong(KEY_FETCHED_AT, 0L)) }.getOrNull() }
            ?: RemotePolicy()
        val eval = evaluate(cachedPolicy, installedVersionCodeProvider())
        val statusText = when {
            url.isBlank() && cachedJson == null -> "No remote endpoint configured (fails open offline)"
            cachedJson != null -> "Cached policy active · v${installedVersionCodeProvider()}"
            else -> "Ready to check updates"
        }
        return RemoteControlUiState(
            policy = cachedPolicy,
            evaluation = eval,
            configuredUrl = url,
            lastStatusText = statusText,
        )
    }

    fun effectiveUrl(): String {
        val override = prefs.getString(KEY_ENDPOINT_OVERRIDE, "").orEmpty().trim()
        val provided = endpointUrlProvider().trim()
        val candidate = override.ifBlank { provided }
        return if (isSafeHttpsUrl(candidate)) candidate else ""
    }

    fun setEndpointOverride(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isNotEmpty() && !isSafeHttpsUrl(trimmed)) {
            return false
        }
        prefs.edit().putString(KEY_ENDPOINT_OVERRIDE, trimmed).apply()
        val active = effectiveUrl()
        _state.value = _state.value.copy(
            configuredUrl = active,
            lastStatusText = if (active.isBlank()) "Remote endpoint cleared (fails open offline)" else "Endpoint saved · Tap Check Now",
        )
        return true
    }

    fun dismissOptionalBanner() {
        _state.value = _state.value.copy(
            bannerDismissedForVersion = _state.value.policy.latestVersionCode,
        )
    }

    /**
     * Fetches the remote HTTPS JSON policy if an endpoint is configured.
     * Never throws; keeps the cached policy when offline so offline AI remains usable
     * while preserving any previously fetched kill-switch / force-update lock.
     */
    suspend fun refreshPolicy(): Result<RemotePolicy> = withContext(Dispatchers.IO) {
        val url = effectiveUrl()
        if (url.isBlank()) {
            _state.value = _state.value.copy(
                isChecking = false,
                configuredUrl = "",
                lastStatusText = "No remote endpoint configured (app works offline)",
            )
            return@withContext Result.success(_state.value.policy)
        }

        _state.value = _state.value.copy(isChecking = true, configuredUrl = url)
        try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache")
                .get()
                .build()

            val bodyText = httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("HTTP ${resp.code} while checking remote policy.")
                }
                val raw = resp.body?.string().orEmpty()
                if (raw.isBlank() || raw.length > MAX_POLICY_BYTES) {
                    throw IllegalStateException("Remote policy payload is empty or too large.")
                }
                raw
            }

            val now = System.currentTimeMillis()
            val policy = parsePolicy(bodyText, now)
            prefs.edit()
                .putString(KEY_CACHED_JSON, bodyText)
                .putLong(KEY_FETCHED_AT, now)
                .apply()

            val eval = evaluate(policy, installedVersionCodeProvider())
            _state.value = _state.value.copy(
                policy = policy,
                evaluation = eval,
                isChecking = false,
                lastStatusText = when (eval.mode) {
                    RemoteGateMode.NONE -> "Up to date · v${installedVersionCodeProvider()}"
                    RemoteGateMode.FACILITY_OFF -> "Facility paused remotely"
                    RemoteGateMode.FORCE_UPDATE -> "Update required (min v${policy.minSupportedVersionCode})"
                    RemoteGateMode.PAYWALL -> "Paid access gate active"
                },
            )
            Result.success(policy)
        } catch (e: Exception) {
            SanitizedLogger.w("RemotePolicy", "Check failed (keeping cached state): ${e.message}")
            _state.value = _state.value.copy(
                isChecking = false,
                lastStatusText = "Could not reach update server · Using cached policy",
            )
            Result.failure(e)
        }
    }

    /** Clears locally cached policy (useful for diagnostics/testing when resetting endpoint). */
    fun clearCache() {
        prefs.edit().remove(KEY_CACHED_JSON).remove(KEY_FETCHED_AT).apply()
        val fresh = RemotePolicy()
        _state.value = _state.value.copy(
            policy = fresh,
            evaluation = evaluate(fresh, installedVersionCodeProvider()),
            lastStatusText = "Cache cleared",
        )
    }

    companion object {
        private const val PREFS_NAME = "freefall_remote_policy"
        private const val KEY_CACHED_JSON = "cached_policy_json"
        private const val KEY_FETCHED_AT = "cached_policy_fetched_at"
        private const val KEY_ENDPOINT_OVERRIDE = "remote_endpoint_override"
        private const val MAX_POLICY_BYTES = 64 * 1024

        /**
         * Set this to your hosted HTTPS JSON URL (see remote_config.example.json in project root)
         * before shipping a public APK build. Leave blank to keep pure offline default behavior.
         */
        const val DEFAULT_ENDPOINT_URL: String = ""

        fun parsePolicy(jsonText: String, fetchedAtMs: Long = 0L): RemotePolicy {
            val obj = JSONObject(jsonText)
            val defaultDisabled = "Your facility has been turned off. You cannot use this app anymore until you install the latest update."
            val defaultUpdate = "A required update is available. Please install the latest version to continue using TRB Flow."
            val defaultPaywall = "Free beta access has ended. Please update or activate access to continue using TRB Flow."
            return RemotePolicy(
                facilityEnabled = obj.optBoolean("facilityEnabled", true),
                minSupportedVersionCode = obj.optInt("minSupportedVersionCode", 1).coerceAtLeast(1),
                latestVersionCode = obj.optInt("latestVersionCode", 1).coerceAtLeast(1),
                updateUrl = obj.optString("updateUrl", "").trim().takeIf { isSafeHttpsUrl(it) }.orEmpty(),
                disabledMessage = obj.optString("disabledMessage", defaultDisabled).ifBlank { defaultDisabled },
                updateMessage = obj.optString("updateMessage", defaultUpdate).ifBlank { defaultUpdate },
                paywallEnabled = obj.optBoolean("paywallEnabled", false),
                paywallMessage = obj.optString("paywallMessage", defaultPaywall).ifBlank { defaultPaywall },
                paywallUrl = obj.optString("paywallUrl", "").trim().takeIf { isSafeHttpsUrl(it) }.orEmpty(),
                bannerMessage = obj.optString("bannerMessage", "").trim(),
                fetchedAtMs = fetchedAtMs,
            )
        }

        fun evaluate(policy: RemotePolicy, installedVersionCode: Int): RemoteGateEvaluation {
            return when {
                !policy.facilityEnabled -> RemoteGateEvaluation(
                    mode = RemoteGateMode.FACILITY_OFF,
                    title = "Facility Turned Off",
                    message = policy.disabledMessage,
                    actionUrl = policy.updateUrl,
                    actionLabel = if (policy.updateUrl.isNotBlank()) "Download Update" else "Check Again",
                )
                installedVersionCode < policy.minSupportedVersionCode -> RemoteGateEvaluation(
                    mode = RemoteGateMode.FORCE_UPDATE,
                    title = "Update Required",
                    message = policy.updateMessage,
                    actionUrl = policy.updateUrl,
                    actionLabel = "Download New Version",
                )
                policy.paywallEnabled -> RemoteGateEvaluation(
                    mode = RemoteGateMode.PAYWALL,
                    title = "Access Required",
                    message = policy.paywallMessage,
                    actionUrl = policy.paywallUrl.ifBlank { policy.updateUrl },
                    actionLabel = "Continue to Access",
                )
                else -> {
                    val banner = when {
                        policy.bannerMessage.isNotBlank() -> policy.bannerMessage
                        policy.latestVersionCode > installedVersionCode && policy.updateUrl.isNotBlank() ->
                            "Update v${policy.latestVersionCode} is available. Tap to download."
                        else -> null
                    }
                    RemoteGateEvaluation(
                        mode = RemoteGateMode.NONE,
                        title = "",
                        message = "",
                        actionUrl = policy.updateUrl,
                        actionLabel = "",
                        optionalBanner = banner,
                    )
                }
            }
        }

        /** Only permits strict HTTPS URLs to prevent unsafe redirect/intent schemes. */
        fun isSafeHttpsUrl(raw: String): Boolean {
            if (raw.isBlank()) return false
            return runCatching {
                val uri = URI(raw)
                uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
            }.getOrDefault(false)
        }
    }
}
