package com.example.core.diagnostics

import android.app.ActivityManager
import android.content.Context

enum class PerformanceTier(val label: String) {
    LOW_END("Eco / Low-End"),
    BALANCED("Balanced"),
    HIGH_END("Performance / High-End"),
}

data class DevicePerformanceProfile(
    val tier: PerformanceTier,
    val totalRamMb: Int,
    val cpuCores: Int,
    val cursorTrailPoints: Int,
    val recommendedLlmThreads: Int,
    val recommendedContextTokens: Int,
    val cursorEmitIntervalMs: Long,
)

/**
 * Classifies Android devices (API 24+) into adaptive performance tiers so animations,
 * cursor overlays, and on-device AI inference remain smooth on both budget and flagship hardware.
 */
object DevicePerformanceProfileSelector {

    fun detect(context: Context): DevicePerformanceProfile {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        val ramMb = if (am != null) {
            am.getMemoryInfo(memInfo)
            (memInfo.totalMem / (1024L * 1024L)).toInt()
        } else {
            4096
        }
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val isLowRamFlag = am?.isLowRamDevice == true
        return classify(totalRamMb = ramMb, cpuCores = cores, isLowRamDevice = isLowRamFlag)
    }

    /** Pure, unit-testable device tier classifier. */
    fun classify(
        totalRamMb: Int,
        cpuCores: Int,
        isLowRamDevice: Boolean = false,
    ): DevicePerformanceProfile = when {
        isLowRamDevice || totalRamMb <= 3500 || cpuCores <= 4 -> DevicePerformanceProfile(
            tier = PerformanceTier.LOW_END,
            totalRamMb = totalRamMb,
            cpuCores = cpuCores,
            cursorTrailPoints = 10,
            recommendedLlmThreads = cpuCores.coerceIn(1, 3),
            recommendedContextTokens = 1024,
            cursorEmitIntervalMs = 24L,
        )
        totalRamMb >= 7500 && cpuCores >= 8 -> DevicePerformanceProfile(
            tier = PerformanceTier.HIGH_END,
            totalRamMb = totalRamMb,
            cpuCores = cpuCores,
            cursorTrailPoints = 24,
            recommendedLlmThreads = (cpuCores - 2).coerceIn(4, 6),
            recommendedContextTokens = 4096,
            cursorEmitIntervalMs = 12L,
        )
        else -> DevicePerformanceProfile(
            tier = PerformanceTier.BALANCED,
            totalRamMb = totalRamMb,
            cpuCores = cpuCores,
            cursorTrailPoints = 16,
            recommendedLlmThreads = (cpuCores / 2).coerceIn(2, 4),
            recommendedContextTokens = 2048,
            cursorEmitIntervalMs = 16L,
        )
    }
}
