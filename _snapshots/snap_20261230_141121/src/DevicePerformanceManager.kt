package com.arczi.osiris

import android.app.ActivityManager
import android.content.Context
import android.os.Build

enum class PerformanceMode(val label: String) {
    AUTO("Automatyczny (wykrywa sprzęt)"),
    ECO("Oszczędny (słabsze Sticki)"),
    PERFORMANCE("Wydajny (4K Max / Cube)"),
    CUSTOM("Niestandardowy")
}

enum class BufferProfile(val label: String, val minBufferMs: Int, val maxBufferMs: Int) {
    LOW("Niski (szybkie przełączanie)", 1500, 5000),
    MEDIUM("Średni", 3000, 15000),
    HIGH("Wysoki (słabszy internet)", 5000, 30000)
}

data class DeviceCheckResult(
    val totalRamGb: Float,
    val cpuCores: Int,
    val androidVersion: Int,
    val isLowRamDevice: Boolean,
    val isFireTv: Boolean,
    val deviceModel: String,
    val recommendedMode: PerformanceMode,
    val verdictTitle: String,
    val verdictDetails: String
)

data class EffectivePerformanceConfig(
    val maxMultiviewWindows: Int,
    val maxMultiviewHeightPx: Int,
    val allow4K: Boolean,
    val allowAfr: Boolean,
    val allowDeinterlace: Boolean,
    val allowHeavyAnimations: Boolean,
    val forceSoftwareDecoder: Boolean,
    val bufferProfile: BufferProfile
)

class DevicePerformanceManager(private val context: Context) {

    private val prefs = context.getSharedPreferences("osiris_performance_prefs", Context.MODE_PRIVATE)

    fun getSelectedMode(): PerformanceMode {
        val name = prefs.getString("perf_mode", PerformanceMode.AUTO.name)
        return try { PerformanceMode.valueOf(name ?: PerformanceMode.AUTO.name) } catch (_: Exception) { PerformanceMode.AUTO }
    }
    fun setSelectedMode(mode: PerformanceMode) = prefs.edit().putString("perf_mode", mode.name).apply()

    fun setCustomMaxMultiviewWindows(count: Int) = prefs.edit().putInt("custom_mv_windows", count.coerceIn(1, 4)).apply()
    fun getCustomMaxMultiviewWindows(): Int = prefs.getInt("custom_mv_windows", 2)

    fun setCustomMaxMultiviewHeight(heightPx: Int) {
        val safe = when { heightPx >= 1080 -> 1080; heightPx >= 720 -> 720; else -> 480 }
        prefs.edit().putInt("custom_mv_height", safe).apply()
    }
    fun getCustomMaxMultiviewHeight(): Int = prefs.getInt("custom_mv_height", 720)

    fun setCustomAllow4K(allow: Boolean) = prefs.edit().putBoolean("custom_allow_4k", allow).apply()
    fun getCustomAllow4K(): Boolean = prefs.getBoolean("custom_allow_4k", true)

    fun setCustomAllowAfr(allow: Boolean) = prefs.edit().putBoolean("custom_allow_afr", allow).apply()
    fun getCustomAllowAfr(): Boolean = prefs.getBoolean("custom_allow_afr", true)

    fun setCustomAllowDeinterlace(allow: Boolean) = prefs.edit().putBoolean("custom_allow_deint", allow).apply()
    fun getCustomAllowDeinterlace(): Boolean = prefs.getBoolean("custom_allow_deint", true)

    fun setCustomForceSoftwareDecoder(force: Boolean) = prefs.edit().putBoolean("custom_force_sw", force).apply()
    fun getCustomForceSoftwareDecoder(): Boolean = prefs.getBoolean("custom_force_sw", false)

    fun setCustomAllowHeavyAnimations(allow: Boolean) = prefs.edit().putBoolean("custom_heavy_anim", allow).apply()
    fun getCustomAllowHeavyAnimations(): Boolean = prefs.getBoolean("custom_heavy_anim", true)

    fun setCustomBufferProfile(profile: BufferProfile) = prefs.edit().putString("custom_buffer", profile.name).apply()
    fun getCustomBufferProfile(): BufferProfile {
        val name = prefs.getString("custom_buffer", BufferProfile.MEDIUM.name)
        return try { BufferProfile.valueOf(name ?: BufferProfile.MEDIUM.name) } catch (_: Exception) { BufferProfile.MEDIUM }
    }

    fun runDeviceCheck(forceRefresh: Boolean = false): DeviceCheckResult {
        if (!forceRefresh) loadCachedCheck()?.let { return it }
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val totalRamGb = (memInfo.totalMem.toDouble() / (1024.0 * 1024.0 * 1024.0)).toFloat()
        val cpuCores = Runtime.getRuntime().availableProcessors()
        val isLowRam = am.isLowRamDevice
        val isFireTv = Build.MANUFACTURER.equals("Amazon", ignoreCase = true)
        val model = Build.MODEL ?: "unknown"
        val modelLower = model.lowercase()

        val (mode, title, details) = when {
            isLowRam || totalRamGb < 1.8f -> Triple(PerformanceMode.ECO, "Bardzo słaby sprzęt (${"%.1f".format(totalRamGb)} GB)", "Zalecamy tryb Oszczędny.")
            isFireTv && (modelLower.contains("aftka") || modelLower.contains("max") || totalRamGb >= 2.8f) -> Triple(PerformanceMode.PERFORMANCE, "Mocny Fire TV (${"%.1f".format(totalRamGb)} GB)", "Pełne możliwości (4K, Multiview 2x2, AFR).")
            totalRamGb < 2.3f -> Triple(PerformanceMode.ECO, "Słabszy / średni sprzęt (${"%.1f".format(totalRamGb)} GB)", "Tryb Oszczędny da najlepszą stabilność.")
            else -> Triple(PerformanceMode.AUTO, "Dobry sprzęt (${"%.1f".format(totalRamGb)} GB, $cpuCores rdzeni)", "Tryb Automatyczny będzie optymalny.")
        }

        val result = DeviceCheckResult(totalRamGb, cpuCores, Build.VERSION.SDK_INT, isLowRam, isFireTv, model, mode, title, details)
        prefs.edit()
            .putFloat("cached_ram", totalRamGb)
            .putInt("cached_cores", cpuCores)
            .putBoolean("cached_lowram", isLowRam)
            .putBoolean("cached_firetv", isFireTv)
            .putString("cached_model", model)
            .putString("cached_mode", mode.name)
            .putString("cached_title", title)
            .putString("cached_details", details)
            .apply()
        return result
    }

    private fun loadCachedCheck(): DeviceCheckResult? {
        if (!prefs.contains("cached_ram")) return null
        return try {
            DeviceCheckResult(
                prefs.getFloat("cached_ram", 0f),
                prefs.getInt("cached_cores", 4),
                Build.VERSION.SDK_INT,
                prefs.getBoolean("cached_lowram", false),
                prefs.getBoolean("cached_firetv", false),
                prefs.getString("cached_model", "") ?: "",
                runCatching { PerformanceMode.valueOf(prefs.getString("cached_mode", PerformanceMode.AUTO.name) ?: PerformanceMode.AUTO.name) }.getOrDefault(PerformanceMode.AUTO),
                prefs.getString("cached_title", "") ?: "",
                prefs.getString("cached_details", "") ?: ""
            )
        } catch (_: Exception) { null }
    }

    fun resolveEffectiveConfig(): EffectivePerformanceConfig {
        val mode = getSelectedMode()
        val effectiveMode = if (mode == PerformanceMode.AUTO) runDeviceCheck().recommendedMode else mode
        return when (effectiveMode) {
            PerformanceMode.ECO -> EffectivePerformanceConfig(2, 720, false, false, false, false, false, BufferProfile.LOW)
            PerformanceMode.PERFORMANCE -> EffectivePerformanceConfig(4, 1080, true, true, true, true, false, BufferProfile.MEDIUM)
            PerformanceMode.CUSTOM -> EffectivePerformanceConfig(getCustomMaxMultiviewWindows(), getCustomMaxMultiviewHeight(), getCustomAllow4K(), getCustomAllowAfr(), getCustomAllowDeinterlace(), getCustomAllowHeavyAnimations(), getCustomForceSoftwareDecoder(), getCustomBufferProfile())
            else -> EffectivePerformanceConfig(2, 720, true, true, false, true, false, BufferProfile.MEDIUM)
        }
    }
}