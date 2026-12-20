package com.n3xllm.app.inference.local

import android.app.ActivityManager
import android.content.Context

data class DeviceMemoryInfo(
    val totalRamBytes: Long,
    val availableRamBytes: Long,
    val isLowMemory: Boolean
) {
    val totalRamGb: Double get() = totalRamBytes / (1024.0 * 1024.0 * 1024.0)
    val availableRamGb: Double get() = availableRamBytes / (1024.0 * 1024.0 * 1024.0)

    fun recommendedContextLength(requestedCtx: Int, modelSizeBytes: Long): Int {
        // Reserve room for Android OS + app heap (~1.2 GB)
        val headroom = availableRamBytes - (1_200L * 1024L * 1024L)
        if (modelSizeBytes > 0 && headroom < modelSizeBytes) {
            return requestedCtx.coerceAtMost(2048)
        }
        return when {
            totalRamBytes < 4L * 1024L * 1024L * 1024L -> requestedCtx.coerceAtMost(2048)
            totalRamBytes < 6L * 1024L * 1024L * 1024L -> requestedCtx.coerceAtMost(4096)
            else -> requestedCtx
        }
    }

    fun checkModelFitWarning(modelSizeBytes: Long): String? {
        if (modelSizeBytes <= 0L) return null
        val estimatedRequired = (modelSizeBytes * 1.25).toLong()
        return when {
            isLowMemory -> "Device is low on memory. Loading this model may crash the app."
            estimatedRequired > availableRamBytes -> {
                "Low available RAM (%.1f GB free). This model may need ~%.1f GB. Close background apps or lower context length."
                    .format(availableRamGb, estimatedRequired / (1024.0 * 1024.0 * 1024.0))
            }
            else -> null
        }
    }
}

object DeviceMemoryHelper {
    fun getMemoryInfo(context: Context): DeviceMemoryInfo {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val info = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(info)
        return DeviceMemoryInfo(
            totalRamBytes = info.totalMem,
            availableRamBytes = info.availMem,
            isLowMemory = info.lowMemory
        )
    }
}
