package io.github.hackoilll000.trbflow.core.permissions

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import io.github.hackoilll000.trbflow.core.logging.SanitizedLogger
import io.github.hackoilll000.trbflow.platform.accessibility.FreefallAccessibilityService

enum class RestrictedPermissionType(
    val displayTitle: String,
    val serviceLabel: String,
) {
    ACCESSIBILITY(
        displayTitle = "Accessibility Service",
        serviceLabel = "TRB Flow Interaction Engine",
    ),
    NOTIFICATION_LISTENER(
        displayTitle = "Notification Access",
        serviceLabel = "TRB Flow Notifications",
    ),
    SYSTEM_ALERT_WINDOW(
        displayTitle = "Display Over Other Apps",
        serviceLabel = "TRB Flow",
    ),
}

/**
 * Safe, policy-compliant helper for checking and guiding users through Android 13+ (API 33+)
 * Restricted Settings / Enhanced Confirmation Mode using only documented public Android APIs.
 *
 * Never queries private AppOps (`access_restricted_settings`) or reflection APIs.
 */
object RestrictedPermissionHelper {

    fun isAndroid13Plus(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun isPermissionEnabled(
        context: Context,
        type: RestrictedPermissionType,
    ): Boolean = when (type) {
        RestrictedPermissionType.ACCESSIBILITY -> isAccessibilityServiceEnabled(context)
        RestrictedPermissionType.NOTIFICATION_LISTENER -> isNotificationListenerEnabled(context)
        RestrictedPermissionType.SYSTEM_ALERT_WINDOW -> isOverlayPermissionGranted(context)
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val targetComponent = ComponentName(context.packageName, FreefallAccessibilityService::class.java.name)

        // Primary check: AccessibilityManager enabled services list
        val viaManager = runCatching {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                ?: return@runCatching false
            am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .any { info ->
                    val serviceInfo = info.resolveInfo?.serviceInfo ?: return@any false
                    ComponentName(serviceInfo.packageName, serviceInfo.name) == targetComponent
                }
        }.getOrDefault(false)
        if (viaManager) return true

        // Secondary check: Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES (colon-separated ComponentNames)
        return runCatching {
            val enabledRaw = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ).orEmpty()
            enabledRaw
                .split(':')
                .mapNotNull { entry -> ComponentName.unflattenFromString(entry.trim()) }
                .any { it == targetComponent }
        }.getOrDefault(false)
    }

    fun isNotificationListenerEnabled(context: Context): Boolean {
        return runCatching {
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        }.getOrDefault(false)
    }

    fun isOverlayPermissionGranted(context: Context): Boolean {
        return runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)
    }

    /**
     * Launches the target permission settings screen with safe fallbacks so OEM variations
     * never throw ActivityNotFoundException.
     */
    fun openPermissionSettings(
        context: Context,
        type: RestrictedPermissionType,
    ): Boolean {
        val intents: List<Intent> = when (type) {
            RestrictedPermissionType.ACCESSIBILITY -> listOf(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                Intent(Settings.ACTION_SETTINGS),
            )
            RestrictedPermissionType.NOTIFICATION_LISTENER -> listOf(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
                buildAppInfoIntent(context),
                Intent(Settings.ACTION_SETTINGS),
            )
            RestrictedPermissionType.SYSTEM_ALERT_WINDOW -> listOf(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri()),
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
                buildAppInfoIntent(context),
                Intent(Settings.ACTION_SETTINGS),
            )
        }
        return launchFirstResolvable(context, intents, "permission:${type.name}")
    }

    /**
     * Launches this app's App Info screen (`ACTION_APPLICATION_DETAILS_SETTINGS`) where
     * Android 13+ users tap the 3-dot menu -> "Allow restricted settings".
     */
    fun openAppInfoSettings(context: Context): Boolean {
        val intents = listOf(
            buildAppInfoIntent(context),
            Intent(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        return launchFirstResolvable(context, intents, "app_info")
    }

    private fun buildAppInfoIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        )

    private fun launchFirstResolvable(
        context: Context,
        candidates: List<Intent>,
        tag: String,
    ): Boolean {
        for (baseIntent in candidates) {
            val intent = Intent(baseIntent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val launched = runCatching {
                context.startActivity(intent)
                true
            }.onFailure { err ->
                SanitizedLogger.w("RestrictedPermHelper", "Fallback from $tag (${intent.action}): ${err.message}")
            }.getOrDefault(false)
            if (launched) return true
        }
        return false
    }
}
