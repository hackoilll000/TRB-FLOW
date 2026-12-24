package io.github.hackoilll000.trbflow.core.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.os.Build

enum class PerformanceTier(
    val displayName: String,
    val badge: String,
    val summary: String,
) {
    LOW_END(
        displayName = "Eco / Low-End",
        badge = "ECO",
        summary = "Low-RAM tuning: lean trail, conservative context & lightweight animations",
    ),
    BALANCED(
        displayName = "Balanced",
        badge = "BALANCED",
        summary = "Smooth 3D cursor & balanced on-device LLM threads",
    ),
    HIGH_END(
        displayName = "Performance / High-End",
        badge = "PRO",
        summary = "Full GPU/RAM tuning: max trail smoothness & fast inference",
    ),
}

data class DevicePerformanceProfile(
    val tier: PerformanceTier,
    val totalRamMb: Int,
    val cpuCores: Int,
    val androidSdk: Int,
    val recommendedThreads: Int,
    val recommendedBatchSize: Int,
    val recommendedContextLength: Int,
    val recommendedMaxModelMb: Int,
    val cursorTrailPoints: Int,
    val frameThrottleMs: Long,
    val downloadStreams: Int,
    val useSoftwareCursorLayer: Boolean,
)

object DevicePerformanceProfileSelector {

    fun detect(context: Context): DevicePerformanceProfile {
        val am = runCatching { context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager }.getOrNull()
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }
        val totalRamMb = (memInfo.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(1024)
        val isLowRamDevice = runCatching { am?.isLowRamDevice == true }.getOrDefault(false)
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        return classify(
            totalRamMb = totalRamMb,
            cpuCores = cores,
            androidSdk = Build.VERSION.SDK_INT,
            isLowRamDevice = isLowRamDevice,
        )
    }

    fun classify(
        totalRamMb: Int,
        cpuCores: Int,
        androidSdk: Int = 34,
        isLowRamDevice: Boolean = false,
    ): DevicePerformanceProfile {
        val tier = when {
            isLowRamDevice || totalRamMb <= 3_400 || cpuCores <= 4 -> PerformanceTier.LOW_END
            totalRamMb >= 7_500 && cpuCores >= 8 && androidSdk >= 30 -> PerformanceTier.HIGH_END
            else -> PerformanceTier.BALANCED
        }

        return when (tier) {
            PerformanceTier.LOW_END -> DevicePerformanceProfile(
                tier = tier,
                totalRamMb = totalRamMb,
                cpuCores = cpuCores,
                androidSdk = androidSdk,
                recommendedThreads = (cpuCores - 1).coerceIn(2, 4),
                recommendedBatchSize = 128,
                recommendedContextLength = 1024,
                recommendedMaxModelMb = 650,
                cursorTrailPoints = 8,
                frameThrottleMs = 450L,
                downloadStreams = 4,
                useSoftwareCursorLayer = androidSdk <= 27,
            )
            PerformanceTier.BALANCED -> DevicePerformanceProfile(
                tier = tier,
                totalRamMb = totalRamMb,
                cpuCores = cpuCores,
                androidSdk = androidSdk,
                recommendedThreads = (cpuCores / 2).coerceIn(4, 6),
                recommendedBatchSize = 256,
                recommendedContextLength = 2048,
                recommendedMaxModelMb = 1200,
                cursorTrailPoints = 14,
                frameThrottleMs = 240L,
                downloadStreams = 6,
                useSoftwareCursorLayer = false,
            )
            PerformanceTier.HIGH_END -> DevicePerformanceProfile(
                tier = tier,
                totalRamMb = totalRamMb,
                cpuCores = cpuCores,
                androidSdk = androidSdk,
                recommendedThreads = (cpuCores - 2).coerceIn(4, 8),
                recommendedBatchSize = 512,
                recommendedContextLength = 4096,
                recommendedMaxModelMb = 2800,
                cursorTrailPoints = 20,
                frameThrottleMs = 150L,
                downloadStreams = 8,
                useSoftwareCursorLayer = false,
            )
        }
    }
}
