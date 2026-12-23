package com.example.platform.applications

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.example.core.text.FuzzyMatcher

data class LaunchableApp(
    val label: String,
    val packageName: String,
)

object InstalledAppsHelper {
    fun listLaunchableApps(context: Context): List<LaunchableApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val matches = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        return matches.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
            LaunchableApp(label = label, packageName = pkg)
        }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
    }

    private val appAliases: Map<String, String> = mapOf(
        "सेटिंग" to "Settings",
        "सेटिंग्स" to "Settings",
        "setting" to "Settings",
        "settings" to "Settings",
        "कैमरा" to "Camera",
        "cam" to "Camera",
        "camera" to "Camera",
        "यूट्यूब" to "YouTube",
        "yt" to "YouTube",
        "utube" to "YouTube",
        "yootube" to "YouTube",
        "youtube" to "YouTube",
        "क्रोम" to "Chrome",
        "ब्राउज़र" to "Chrome",
        "chrome" to "Chrome",
        "google chrome" to "Chrome",
        "krome" to "Chrome",
        "browser" to "Chrome",
        "व्हाट्सएप" to "WhatsApp",
        "wa" to "WhatsApp",
        "whatsup" to "WhatsApp",
        "watsap" to "WhatsApp",
        "whatsapp" to "WhatsApp",
        "कैलकुलेटर" to "Calculator",
        "calc" to "Calculator",
        "calculator" to "Calculator",
        "गैलरी" to "Gallery",
        "फ़ोटो" to "Photos",
        "फोटो" to "Photos",
        "gallery" to "Gallery",
        "photos" to "Photos",
        "google photos" to "Photos",
        "मैसेज" to "Messages",
        "msg" to "Messages",
        "sms" to "Messages",
        "messages" to "Messages",
        "फोन" to "Phone",
        "फ़ोन" to "Phone",
        "dialer" to "Phone",
        "phone" to "Phone",
        "क्लॉक" to "Clock",
        "अलार्म" to "Clock",
        "clock" to "Clock",
        "मैप्स" to "Maps",
        "maps" to "Maps",
        "google maps" to "Maps",
        "प्ले स्टोर" to "Play Store",
        "playstore" to "Play Store",
        "play store" to "Play Store",
        "google play" to "Play Store",
        "gmail" to "Gmail",
        "जीमेल" to "Gmail",
        "mail" to "Gmail",
        "इंस्टाग्राम" to "Instagram",
        "instagram" to "Instagram",
        "insta" to "Instagram",
        "ig" to "Instagram",
        "टेलीग्राम" to "Telegram",
        "telegram" to "Telegram",
        "tg" to "Telegram",
        "फाइल" to "Files",
        "फ़ाइल" to "Files",
        "files" to "Files",
        "file manager" to "Files",
        "my files" to "Files",
        "नोट्स" to "Notes",
        "notes" to "Notes",
        "keep" to "Notes",
        "facebook" to "Facebook",
        "fb" to "Facebook",
        "spotify" to "Spotify",
        "calendar" to "Calendar",
        "contacts" to "Contacts",
    )

    private val canonicalFamilyTerms: Map<String, List<String>> = mapOf(
        "Chrome" to listOf("Chrome", "Google Chrome", "Browser", "Samsung Internet", "Brave", "Firefox"),
        "Gallery" to listOf("Gallery", "Photos", "Google Photos", "Album", "Pictures"),
        "Photos" to listOf("Photos", "Google Photos", "Gallery", "Album"),
        "Files" to listOf("Files", "Files by Google", "My Files", "File Manager"),
        "Notes" to listOf("Notes", "Keep Notes", "Google Keep", "Samsung Notes", "Notepad"),
        "Phone" to listOf("Phone", "Dialer", "Contacts"),
        "Messages" to listOf("Messages", "Messaging", "SMS"),
        "Play Store" to listOf("Play Store", "Google Play Store", "Google Play"),
    )

    private val settingsSubPanels: List<Pair<List<String>, Pair<String, String>>> = listOf(
        listOf("wi-fi", "wifi", "वाई-फाई", "वाईफाई") to (android.provider.Settings.ACTION_WIFI_SETTINGS to "Wi-Fi Settings"),
        listOf("bluetooth", "ब्लूटूथ") to (android.provider.Settings.ACTION_BLUETOOTH_SETTINGS to "Bluetooth Settings"),
        listOf("display", "brightness", "डिस्प्ले", "ब्राइटनेस") to (android.provider.Settings.ACTION_DISPLAY_SETTINGS to "Display Settings"),
        listOf("sound", "volume", "audio", "साउंड", "आवाज", "वॉल्यूम") to (android.provider.Settings.ACTION_SOUND_SETTINGS to "Sound Settings"),
        listOf("battery", "बैटरी") to (android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS to "Battery Settings"),
        listOf("airplane", "flight mode", "फ्लाइट मोड", "एयरप्लेन") to (android.provider.Settings.ACTION_AIRPLANE_MODE_SETTINGS to "Airplane Mode Settings"),
        listOf("mobile data", "data usage", "network", "नेटवर्क", "मोबाइल डेटा") to (android.provider.Settings.ACTION_DATA_ROAMING_SETTINGS to "Network Settings"),
        listOf("hotspot", "tethering", "हॉटस्पॉट") to (android.provider.Settings.ACTION_WIRELESS_SETTINGS to "Wireless Settings"),
        listOf("storage", "स्टोरेज") to (android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS to "Storage Settings"),
        listOf("location", "gps", "लोकेशन") to (android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS to "Location Settings"),
        listOf("accessibility", "एक्सेसिबिलिटी") to (android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS to "Accessibility Settings"),
        listOf("apps", "application", "ऐप्स") to (android.provider.Settings.ACTION_APPLICATION_SETTINGS to "Apps Settings"),
        listOf("security", "सिक्योरिटी", "लॉक") to (android.provider.Settings.ACTION_SECURITY_SETTINGS to "Security Settings"),
        listOf("notification", "नोटिफिकेशन") to (android.provider.Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS to "Notification Settings"),
    )

    fun isSettingsSubPanel(query: String): Boolean = matchSettingsSubPanel(query) != null

    private fun matchSettingsSubPanel(query: String): Pair<String, String>? {
        val lower = query.trim().lowercase()
        if (lower.isEmpty()) return null
        val direct = settingsSubPanels.firstOrNull { (keys, _) -> keys.any { lower.contains(it) } }
        if (direct != null) return direct.second

        val words = lower.split(Regex("""\s+""")).filter { it.length >= 4 }
        var bestScore = 71
        var bestPanel: Pair<String, String>? = null
        for ((keys, panel) in settingsSubPanels) {
            for (key in keys) {
                for (w in words) {
                    val s = FuzzyMatcher.similarityScore(w, key)
                    if (s > bestScore) {
                        bestScore = s
                        bestPanel = panel
                    }
                }
            }
        }
        return bestPanel
    }

    /**
     * Resolves canonical app target (including typo fixes like "chorme" -> "Chrome",
     * "yootube" -> "YouTube", "galery" -> "Gallery").
     */
    fun resolveCanonicalAppName(query: String): String {
        val raw = query.trim().trim('"', '\'', '“', '”')
        if (raw.isEmpty()) return ""
        val lower = raw.lowercase()
        appAliases[lower]?.let { return it }

        // Fuzzy match against all known alias keys (handles transpositions like chorme -> chrome = 85)
        var bestCanonical: String? = null
        var bestScore = 67
        for ((aliasKey, canonical) in appAliases) {
            val score = FuzzyMatcher.similarityScore(lower, aliasKey)
            if (score > bestScore) {
                bestScore = score
                bestCanonical = canonical
            }
        }
        return bestCanonical ?: raw
    }

    /**
     * Returns normalized candidate labels (canonical name + device family names + reverse aliases + raw query)
     * for visual home-screen/app-drawer cursor matching and package lookup.
     */
    fun resolveAppSearchTerms(query: String): List<String> {
        val raw = query.trim().trim('"', '\'', '“', '”')
        if (raw.isEmpty()) return emptyList()
        val canonical = resolveCanonicalAppName(raw)
        return buildList {
            add(canonical)
            canonicalFamilyTerms[canonical]?.forEach { add(it) }
            add(raw)
            appAliases.entries
                .filter { it.value.equals(canonical, ignoreCase = true) }
                .forEach { if (it.key.length >= 2) add(it.key) }
        }.distinctBy { it.lowercase() }
    }

    /**
     * Pure fuzzy app selector across installed launcher apps (handles typos on both stock and 3rd-party apps).
     */
    fun findBestMatchingApp(apps: List<LaunchableApp>, query: String): LaunchableApp? {
        val terms = resolveAppSearchTerms(query)
        if (terms.isEmpty() || apps.isEmpty()) return null

        var bestApp: LaunchableApp? = null
        var bestScore = 59
        for (app in apps) {
            val pkgTail = app.packageName.substringAfterLast('.')
            for ((idx, term) in terms.withIndex()) {
                val termBonus = if (idx == 0) 4 else 0
                val labelScore = FuzzyMatcher.similarityScore(term, app.label)
                val pkgScore = if (pkgTail.length >= 4) FuzzyMatcher.similarityScore(term, pkgTail) - 4 else 0
                val score = maxOf(labelScore, pkgScore) + if (maxOf(labelScore, pkgScore) >= 60) termBonus else 0
                if (score > bestScore) {
                    bestScore = score
                    bestApp = app
                }
            }
        }
        return bestApp
    }

    fun launchSettingsPanelIfMatched(context: Context, query: String): Result<String>? {
        val match = matchSettingsSubPanel(query) ?: return null
        val (action, label) = match
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            "Opened $label"
        }.recoverCatching {
            context.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "Opened Settings"
        }
    }

    fun launchAppByNameOrPackage(context: Context, query: String): Result<String> {
        val raw = query.trim().trim('"', '\'', '“', '”')
        if (raw.isEmpty()) return Result.failure(IllegalArgumentException("App name is empty."))
        val canonical = resolveCanonicalAppName(raw)

        // Direct system Settings sub-panel shortcuts work across all Android devices.
        launchSettingsPanelIfMatched(context, canonical)?.let { return it }
        launchSettingsPanelIfMatched(context, raw)?.let { return it }

        // Direct system Settings fallback works on all Android builds even if OEM labels differ.
        if (canonical.equals("settings", ignoreCase = true)) {
            val settingsIntent = Intent(android.provider.Settings.ACTION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(settingsIntent)
                "Opened Settings"
            }
        }

        val apps = listLaunchableApps(context)
        val matched = findBestMatchingApp(apps, raw)
            ?: return Result.failure(IllegalStateException("App '$raw' was not found on this device."))

        val launchIntent = context.packageManager.getLaunchIntentForPackage(matched.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return Result.failure(IllegalStateException("Cannot launch '${matched.label}'."))
        return runCatching {
            context.startActivity(launchIntent)
            "Opened ${matched.label}"
        }
    }

    /**
     * Builds an explicit fallback search intent for an app when Accessibility UI search bars are
     * missing, web-rendered, or slow to expose editable controls.
     */
    fun launchInAppSearchFallback(context: Context, targetPackage: String?, query: String): Result<String> {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return Result.failure(IllegalArgumentException("Empty search query."))
        val pkg = targetPackage?.trim().orEmpty()
        val lowerPkg = pkg.lowercase()
        val encoded = Uri.encode(cleanQuery)
        val pm = context.packageManager

        val candidates = buildList {
            when {
                lowerPkg.contains("chrome") || lowerPkg.contains("browser") || lowerPkg.contains("sbrowser") ||
                    lowerPkg.contains("brave") || lowerPkg.contains("mozilla") || lowerPkg.contains("edge") -> {
                    val searchUrl = if (cleanQuery.startsWith("http://") || cleanQuery.startsWith("https://") ||
                        (!cleanQuery.contains(' ') && cleanQuery.contains('.') && cleanQuery.length >= 4)
                    ) {
                        if (cleanQuery.startsWith("http")) cleanQuery else "https://$cleanQuery"
                    } else {
                        "https://www.google.com/search?q=$encoded"
                    }
                    add(
                        Intent(Intent.ACTION_VIEW, Uri.parse(searchUrl)).apply {
                            if (pkg.isNotEmpty()) setPackage(pkg)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                    add(
                        Intent(Intent.ACTION_WEB_SEARCH).apply {
                            putExtra(SearchManager.QUERY, cleanQuery)
                            if (pkg.isNotEmpty()) setPackage(pkg)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                }
                lowerPkg.contains("youtube") -> {
                    add(
                        Intent(Intent.ACTION_SEARCH).apply {
                            setPackage(pkg)
                            putExtra("query", cleanQuery)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                    add(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded")).apply {
                            setPackage(pkg)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                }
                lowerPkg.contains("vending") -> {
                    add(
                        Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=$encoded")).apply {
                            setPackage(pkg)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                }
                lowerPkg.contains("maps") -> {
                    add(
                        Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded")).apply {
                            setPackage(pkg)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                }
                pkg.isNotEmpty() -> {
                    add(
                        Intent(Intent.ACTION_SEARCH).apply {
                            setPackage(pkg)
                            putExtra(SearchManager.QUERY, cleanQuery)
                            putExtra("query", cleanQuery)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                }
            }
        }

        for (intent in candidates) {
            val resolved = intent.resolveActivity(pm)
            if (resolved != null) {
                return runCatching {
                    context.startActivity(intent)
                    "Searched \"$cleanQuery\""
                }
            }
        }
        return Result.failure(IllegalStateException("No in-app search handler available for $pkg."))
    }
}
