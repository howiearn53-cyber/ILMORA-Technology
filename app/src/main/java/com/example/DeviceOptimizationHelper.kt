package com.example

import android.app.ActivityManager
import android.content.Context
import org.json.JSONObject

object DeviceOptimizationHelper {

  data class DeviceProfile(
    val tier: String,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val isLowRamDevice: Boolean,
    val cpuCores: Int,
    val fontScale: Float,
    val densityDpi: Int,
  )

  fun detectProfile(context: Context): DeviceProfile {
    val am = runCatching { context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager }.getOrNull()
    val memInfo = ActivityManager.MemoryInfo()
    val hasMemInfo = am != null && runCatching { am.getMemoryInfo(memInfo) }.isSuccess
    val totalRamMb = if (hasMemInfo) (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(512L) else 4096L
    val availableRamMb = if (hasMemInfo) (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(128L) else 1536L
    val isLowRam = am?.isLowRamDevice == true
    val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    val cfg = context.resources.configuration
    val metrics = context.resources.displayMetrics

    val recommendedTier =
      when {
        isLowRam || totalRamMb <= 3072L || cpuCores <= 4 -> "performance"
        totalRamMb >= 6144L && cpuCores >= 6 -> "high_quality"
        else -> "balanced"
      }

    return DeviceProfile(
      tier = recommendedTier,
      totalRamMb = totalRamMb,
      availableRamMb = availableRamMb,
      isLowRamDevice = isLowRam,
      cpuCores = cpuCores,
      fontScale = cfg.fontScale.coerceIn(0.8f, 1.6f),
      densityDpi = metrics.densityDpi,
    )
  }

  fun toJsonString(context: Context): String {
    val profile = detectProfile(context)
    return JSONObject()
      .put("tier", profile.tier)
      .put("totalRamMb", profile.totalRamMb)
      .put("availableRamMb", profile.availableRamMb)
      .put("isLowRamDevice", profile.isLowRamDevice)
      .put("cpuCores", profile.cpuCores)
      .put("fontScale", profile.fontScale.toDouble())
      .put("densityDpi", profile.densityDpi)
      .toString()
  }
}
