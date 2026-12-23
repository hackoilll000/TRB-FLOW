package com.example.core.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.StatFs
import java.io.File

data class DeviceHardwareSnapshot(
    val appVersion: String,
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val apiLevel: Int,
    val supportedAbis: List<String>,
    val isArm64: Boolean,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val isLowMemory: Boolean,
    val freeStorageMb: Long,
    val totalStorageMb: Long,
    val isOnline: Boolean,
    val recommendedMaxModelGb: Double,
    val isMiuiLikely: Boolean,
)

object DeviceDiagnostics {
    fun captureSnapshot(context: Context): DeviceHardwareSnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val totalRamMb = memInfo.totalMem / (1024L * 1024L)
        val availableRamMb = memInfo.availMem / (1024L * 1024L)

        val modelsDir = File(context.filesDir, "models").apply { mkdirs() }
        val (freeStorageMb, totalStorageMb) = runCatching {
            val stat = StatFs(modelsDir.absolutePath)
            val free = (stat.availableBlocksLong * stat.blockSizeLong) / (1024L * 1024L)
            val total = (stat.blockCountLong * stat.blockSizeLong) / (1024L * 1024L)
            if (free > 0L || total > 0L) free to total
            else (modelsDir.usableSpace / (1024L * 1024L)) to (modelsDir.totalSpace / (1024L * 1024L))
        }.getOrElse {
            (modelsDir.usableSpace / (1024L * 1024L)) to (modelsDir.totalSpace / (1024L * 1024L))
        }

        val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val isArm64 = abis.any { it.contains("arm64", ignoreCase = true) }

        val versionName = runCatching {
            val pi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            pi.versionName ?: "1.0"
        }.getOrDefault("1.0")

        val isOnline = runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(false)

        // Conservative RAM budget for local GGUF models on mobile (leave room for OS + UI + context)
        val recommendedMaxGb = when {
            totalRamMb >= 10_000 -> 4.5
            totalRamMb >= 7_000 -> 3.0
            totalRamMb >= 5_000 -> 2.2 // Target 6 GB Redmi Note 9 Pro tier
            totalRamMb >= 3_500 -> 1.2
            else -> 0.7
        }

        val isMiui = Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true) ||
            Build.BRAND.equals("Redmi", ignoreCase = true) ||
            Build.BRAND.equals("POCO", ignoreCase = true)

        return DeviceHardwareSnapshot(
            appVersion = versionName,
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            androidVersion = Build.VERSION.RELEASE.orEmpty(),
            apiLevel = Build.VERSION.SDK_INT,
            supportedAbis = abis,
            isArm64 = isArm64,
            totalRamMb = totalRamMb,
            availableRamMb = availableRamMb,
            isLowMemory = memInfo.lowMemory,
            freeStorageMb = freeStorageMb,
            totalStorageMb = totalStorageMb,
            isOnline = isOnline,
            recommendedMaxModelGb = recommendedMaxGb,
            isMiuiLikely = isMiui,
        )
    }
}
