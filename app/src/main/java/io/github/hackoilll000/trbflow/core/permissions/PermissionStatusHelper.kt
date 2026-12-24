package io.github.hackoilll000.trbflow.core.permissions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import io.github.hackoilll000.trbflow.platform.accessibility.FreefallAccessibilityService
import io.github.hackoilll000.trbflow.platform.screen_capture.ScreenCaptureService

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

        val overlay = RestrictedPermissionHelper.isOverlayPermissionGranted(context)
        val axEnabled = RestrictedPermissionHelper.isAccessibilityServiceEnabled(context)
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
}
