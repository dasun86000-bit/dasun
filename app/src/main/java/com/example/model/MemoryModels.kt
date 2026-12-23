package com.example.model

enum class PressureLevel {
    SMOOTH,
    MODERATE,
    TIGHT
}

enum class ThemeMode(val storageKey: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.storageKey == key } ?: SYSTEM
    }
}

enum class RamProfile(
    val storageKey: String,
    val defaultThresholdPercent: Int,
    val pollIntervalMs: Long,
    val trimCooldownMs: Long,
    val swapThrashPercent: Int
) {
    FOUR_GB(
        storageKey = "4gb",
        defaultThresholdPercent = 70,
        pollIntervalMs = 20_000L,
        trimCooldownMs = 150_000L,
        swapThrashPercent = 50
    ),
    BALANCED(
        storageKey = "balanced",
        defaultThresholdPercent = 78,
        pollIntervalMs = 30_000L,
        trimCooldownMs = 240_000L,
        swapThrashPercent = 65
    ),
    CUSTOM(
        storageKey = "custom",
        defaultThresholdPercent = 75,
        pollIntervalMs = 25_000L,
        trimCooldownMs = 180_000L,
        swapThrashPercent = 55
    );

    companion object {
        fun fromKey(key: String?): RamProfile =
            entries.firstOrNull { it.storageKey == key } ?: FOUR_GB
    }
}

enum class AppFilter {
    ALL,
    RECENT,
    PROTECTED
}

data class SystemAccessStatus(
    val notificationsGranted: Boolean = false,
    val usageAccessGranted: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val launcherIconVisible: Boolean = true
)

data class DisplayRefreshInfo(
    val currentHz: Float = 60f,
    val maxSupportedHz: Float = 60f
) {
    val supports90Hz: Boolean
        get() = maxSupportedHz >= 85f

    val isHighRefreshActive: Boolean
        get() = currentHz >= 85f

    val canUpgradeRefresh: Boolean
        get() = supports90Hz && !isHighRefreshActive
}

data class SmoothnessScore(
    val score: Int = 100,
    val gradeLabel: String = "Smooth",
    val swapWarning: Boolean = false,
    val storageLow: Boolean = false,
    val thermalWarm: Boolean = false
)

data class MemorySnapshot(
    val totalBytes: Long = 0L,
    val availableBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val thresholdBytes: Long = 0L,
    val isLowMemory: Boolean = false,
    val activeBytes: Long = 0L,
    val cachedBytes: Long = 0L,
    val buffersBytes: Long = 0L,
    val swapTotalBytes: Long = 0L,
    val swapUsedBytes: Long = 0L,
    val pressurePercent: Int = 0,
    val pressureLevel: PressureLevel = PressureLevel.SMOOTH,
    val timestampMs: Long = 0L,
    val hasKernelBreakdown: Boolean = false
) {
    val swapUsedPercent: Int
        get() = if (swapTotalBytes > 0L) {
            ((swapUsedBytes.toDouble() / swapTotalBytes.toDouble()) * 100.0)
                .toInt()
                .coerceIn(0, 100)
        } else 0
}

data class SystemHealthSnapshot(
    val batteryPercent: Int = 0,
    val batteryTempC: Float = 0f,
    val isCharging: Boolean = false,
    val storageTotalBytes: Long = 0L,
    val storageFreeBytes: Long = 0L,
    val cpuCores: Int = 1,
    val displayRefresh: DisplayRefreshInfo = DisplayRefreshInfo()
) {
    val storageUsedFraction: Float
        get() = if (storageTotalBytes > 0L) {
            ((storageTotalBytes - storageFreeBytes).toFloat() / storageTotalBytes.toFloat())
                .coerceIn(0f, 1f)
        } else 0f

    val storageFreePercent: Int
        get() = if (storageTotalBytes > 0L) {
            ((storageFreeBytes.toDouble() / storageTotalBytes.toDouble()) * 100.0)
                .toInt()
                .coerceIn(0, 100)
        } else 0
}

data class AnimationScales(
    val windowScale: Float = 1.0f,
    val transitionScale: Float = 1.0f,
    val animatorScale: Float = 1.0f
) {
    val isOptimized: Boolean
        get() = windowScale <= 0.5f && transitionScale <= 0.5f && animatorScale <= 0.5f
}

data class DeviceProfile(
    val manufacturer: String = "",
    val model: String = "",
    val androidRelease: String = "",
    val sdkInt: Int = 0,
    val hardware: String = "",
    val totalRamBytes: Long = 0L,
    val totalStorageBytes: Long = 0L,
    val cpuCores: Int = 1
) {
    val isFourGbClass: Boolean
        get() = totalRamBytes in 1L..5_200_000_000L

    val isLeBestL2: Boolean
        get() {
            val mfr = manufacturer.lowercase()
            val mod = model.lowercase()
            val hw = hardware.lowercase()
            return (mfr.contains("lebest") && mod.contains("l2")) ||
                hw.contains("ums9230") || hw.contains("t606")
        }
}

data class ManagedApp(
    val packageName: String,
    val label: String,
    val lastTimeUsedMs: Long = 0L,
    val foregroundTimeMs: Long = 0L,
    val isProtected: Boolean = false
)

data class OptimizationRecord(
    val timestampMs: Long,
    val beforeAvailBytes: Long,
    val afterAvailBytes: Long,
    val reclaimedBytes: Long,
    val trimmedCount: Int,
    val protectedCount: Int,
    val pressureBeforePercent: Int,
    val isAutoTrim: Boolean = false
)

data class UserPreferences(
    val protectedPackages: Set<String> = emptySet(),
    val alertThresholdPercent: Int = RamProfile.FOUR_GB.defaultThresholdPercent,
    val hapticsEnabled: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val ramProfile: RamProfile = RamProfile.FOUR_GB,
    val serviceEnabled: Boolean = false,
    val autoTrimEnabled: Boolean = true,
    val trimOnScreenOff: Boolean = true,
    val hideLauncherIcon: Boolean = false,
    val totalAutoTrims: Int = 0,
    val lastAutoTrimMs: Long = 0L,
    val history: List<OptimizationRecord> = emptyList()
)
