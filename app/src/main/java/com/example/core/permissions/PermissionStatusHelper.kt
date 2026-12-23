package com.example.core.permissions

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import com.example.platform.accessibility.FreefallAccessibilityService
import com.example.platform.screen_capture.ScreenCaptureService

data class PermissionSnapshot(
    val microphoneGranted: Boolean,
    val notificationsGranted: Boolean,
    val overlayGranted: Boolean,
    val accessibilityEnabled: Boolean,
    val accessibilityConnected: Boolean,
    val screenCaptureActive: Boolean,
    val networkConnected: Boolean = true,
    val batteryUnrestricted: Boolean = false,
) {
    val readinessCount: Int
        get() = listOf(microphoneGranted, notificationsGranted, accessibilityEnabled).count { it }
}

object PermissionStatusHelper {
    fun inspect(context: Context): PermissionSnapshot {
        val mic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val overlay = Settings.canDrawOverlays(context)
        val axEnabled = isAccessibilityServiceEnabled(context)
        val axConnected = FreefallAccessibilityService.isConnected.value
        val captureActive = ScreenCaptureService.isCapturing.value

        val online = runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(false)

        val batteryUnrestricted = runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.isIgnoringBatteryOptimizations(context.packageName)
        }.getOrDefault(false)

        return PermissionSnapshot(
            microphoneGranted = mic,
            notificationsGranted = notif,
            overlayGranted = overlay,
            accessibilityEnabled = axEnabled,
            accessibilityConnected = axConnected,
            screenCaptureActive = captureActive,
            networkConnected = online,
            batteryUnrestricted = batteryUnrestricted,
        )
    }

    private fun isAccessibilityServiceEnabled(context: Context): Boolean {
        return runCatching {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
            val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            val targetPackage = context.packageName
            val targetClass = FreefallAccessibilityService::class.java.name
            enabledServices.any {
                it.resolveInfo.serviceInfo.packageName == targetPackage &&
                    it.resolveInfo.serviceInfo.name == targetClass
            }
        }.getOrDefault(false)
    }
}
