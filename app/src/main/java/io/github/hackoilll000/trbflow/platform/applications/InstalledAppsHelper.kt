package io.github.hackoilll000.trbflow.platform.applications

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.net.toUri
import io.github.hackoilll000.trbflow.core.text.FuzzyMatcher

data class InstalledAppTarget(
    val label: String,
    val packageName: String,
)

class InstalledAppsHelper(private val context: Context) {

    private val wellKnownPackages = listOf(
        InstalledAppTarget("ZArchiver", "ru.zdevs.zarchiver"),
        InstalledAppTarget("ZArchiver Pro", "ru.zdevs.zarchiver.pro"),
        InstalledAppTarget("Files", "com.google.android.apps.nbu.files"),
        InstalledAppTarget("File Explorer", "com.android.documentsui"),
        InstalledAppTarget("My Files", "com.sec.android.app.myfiles"),
        InstalledAppTarget("Chrome", "com.android.chrome"),
        InstalledAppTarget("YouTube", "com.google.android.youtube"),
        InstalledAppTarget("Gallery", "com.google.android.apps.photos"),
        InstalledAppTarget("Photos", "com.google.android.apps.photos"),
        InstalledAppTarget("Settings", "com.android.settings"),
    )

    fun listLaunchableApps(): List<InstalledAppTarget> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching {
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        }.getOrDefault(emptyList())

        val discovered = resolved.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val lbl = info.loadLabel(pm).toString().trim().ifBlank { pkg }
            InstalledAppTarget(lbl, pkg)
        }

        val verifiedAliases = wellKnownPackages.filter { alias ->
            pm.getLaunchIntentForPackage(alias.packageName) != null
        }

        val combined = (discovered + verifiedAliases).distinctBy { it.packageName + "|" + it.label.lowercase() }
        return combined.sortedBy { it.label.lowercase() }
    }

    fun resolveBestMatch(query: String): InstalledAppTarget? {
        val q = query.trim()
        if (q.isEmpty()) return null
        val apps = listLaunchableApps()

        // Direct package match first
        apps.firstOrNull { it.packageName.equals(q, ignoreCase = true) }?.let { return it }

        val pm = context.packageManager
        val aliasMatches = wellKnownPackages.filter {
            FuzzyMatcher.similarityScore(it.label, q) >= 65 ||
                it.label.contains(q, ignoreCase = true) ||
                q.contains(it.label, ignoreCase = true)
        }
        for (alias in aliasMatches) {
            if (pm.getLaunchIntentForPackage(alias.packageName) != null) {
                return alias
            }
        }

        return apps.maxByOrNull { FuzzyMatcher.similarityScore(it.label, q) }
            ?.takeIf { FuzzyMatcher.similarityScore(it.label, q) >= 56 }
    }

    fun launchApp(target: InstalledAppTarget): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(target.packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun launchBestMatch(query: String): Result<InstalledAppTarget> {
        val q = query.trim().lowercase()

        // 1. Direct System Settings intents (work universally across all Android OEMs & API levels)
        resolveSettingsActionIntent(q)?.let { (label, intent) ->
            val ok = runCatching {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
            if (ok) {
                return Result.success(InstalledAppTarget(label, "com.android.settings"))
            }
        }

        // 2. Installed launcher package match
        val match = resolveBestMatch(query)
        if (match != null && launchApp(match)) {
            return Result.success(match)
        }

        // 3. Clean App-Link / Browser fallback for YouTube, Chrome, or Google
        val webFallback = when {
            q.contains("youtube") || q == "yt" -> InstalledAppTarget("YouTube", "https://www.youtube.com")
            q.contains("chrome") || q.contains("browser") || q.contains("google") -> InstalledAppTarget("Chrome / Browser", "https://www.google.com")
            else -> null
        }
        if (webFallback != null) {
            val viewOk = runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, webFallback.packageName.toUri())
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                true
            }.getOrDefault(false)
            if (viewOk) {
                return Result.success(webFallback)
            }
        }

        return Result.failure(IllegalStateException("App \"$query\" not installed or hidden."))
    }

    private fun resolveSettingsActionIntent(lowerQuery: String): Pair<String, Intent>? {
        val action = when {
            lowerQuery == "wifi settings" || lowerQuery == "wi-fi settings" || lowerQuery == "open wifi" ->
                "Wi-Fi Settings" to Intent(Settings.ACTION_WIFI_SETTINGS)
            lowerQuery == "bluetooth settings" || lowerQuery == "open bluetooth" ->
                "Bluetooth Settings" to Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            lowerQuery == "accessibility settings" || lowerQuery == "accessibility" ->
                "Accessibility Settings" to Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            lowerQuery == "app info" || lowerQuery == "app settings" ->
                "App Settings" to Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null),
                )
            lowerQuery == "settings" || lowerQuery == "system settings" || lowerQuery == "phone settings" || lowerQuery == "mobile settings" ->
                "Settings" to Intent(Settings.ACTION_SETTINGS)
            else -> null
        }
        return action
    }
}
