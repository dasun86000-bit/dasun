package com.example.data

import android.Manifest
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.provider.Settings
import android.util.LruCache
import android.view.Display
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.model.AnimationScales
import com.example.model.DeviceProfile
import com.example.model.DisplayRefreshInfo
import com.example.model.ManagedApp
import com.example.model.MemorySnapshot
import com.example.model.OptimizationRecord
import com.example.model.PressureLevel
import com.example.model.SmoothnessScore
import com.example.model.SystemAccessStatus
import com.example.model.SystemHealthSnapshot
import com.example.util.LauncherIconHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

class MemoryMonitorRepository(private val context: Context) {

    private val activityManager =
        context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val packageManager = context.packageManager

    // Featherweight icon cache tuned specifically for 4 GB LeBest L2 (max 48 scaled icons)
    private val iconCache = LruCache<String, Bitmap>(48)

    fun readMemorySnapshot(alertThresholdPercent: Int = 70): MemorySnapshot {
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)

        val total = memInfo.totalMem.coerceAtLeast(1L)
        val avail = memInfo.availMem.coerceIn(0L, total)
        val used = (total - avail).coerceAtLeast(0L)

        val procStats = readProcMemInfo()
        val hasKernel = procStats.activeBytes > 0L || procStats.cachedBytes > 0L

        val cached = if (hasKernel) {
            procStats.cachedBytes.coerceIn(0L, used)
        } else {
            (used * 0.28f).toLong().coerceAtLeast(0L)
        }
        val buffers = if (hasKernel) {
            procStats.buffersBytes.coerceIn(0L, (used - cached).coerceAtLeast(0L))
        } else 0L
        val active = if (hasKernel) {
            procStats.activeBytes.takeIf { it > 0L }?.coerceIn(0L, used)
                ?: (used - cached - buffers).coerceAtLeast(0L)
        } else {
            (used - cached).coerceAtLeast(0L)
        }

        val swapTotal = procStats.swapTotalBytes.coerceAtLeast(0L)
        val swapUsed = (swapTotal - procStats.swapFreeBytes).coerceIn(0L, swapTotal)

        // Weighted pressure like iOS/macOS: reclaimable cache counts less than active memory
        val effectiveUsed = if (hasKernel) {
            (used - (cached * 0.55f).toLong()).coerceIn(0L, total)
        } else {
            used
        }
        val pressurePercent = ((effectiveUsed.toDouble() / total.toDouble()) * 100.0)
            .toInt()
            .coerceIn(0, 100)

        val pressureLevel = when {
            memInfo.lowMemory || pressurePercent >= alertThresholdPercent -> PressureLevel.TIGHT
            pressurePercent >= (alertThresholdPercent - 16).coerceAtLeast(48) -> PressureLevel.MODERATE
            else -> PressureLevel.SMOOTH
        }

        return MemorySnapshot(
            totalBytes = total,
            availableBytes = avail,
            usedBytes = used,
            thresholdBytes = memInfo.threshold,
            isLowMemory = memInfo.lowMemory,
            activeBytes = active,
            cachedBytes = cached,
            buffersBytes = buffers,
            swapTotalBytes = swapTotal,
            swapUsedBytes = swapUsed,
            pressurePercent = pressurePercent,
            pressureLevel = pressureLevel,
            timestampMs = System.currentTimeMillis(),
            hasKernelBreakdown = hasKernel
        )
    }

    fun readDisplayRefreshInfo(): DisplayRefreshInfo {
        return try {
            val dm = context.getSystemService(DisplayManager::class.java)
            val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
                ?: return DisplayRefreshInfo()
            val currentHz = display.refreshRate.coerceAtLeast(30f)
            val maxHz = display.supportedModes
                ?.maxOfOrNull { it.refreshRate }
                ?.coerceAtLeast(currentHz)
                ?: currentHz
            DisplayRefreshInfo(
                currentHz = currentHz,
                maxSupportedHz = maxHz
            )
        } catch (_: Exception) {
            DisplayRefreshInfo()
        }
    }

    fun readSystemHealth(): SystemHealthSnapshot {
        val batteryIntent = try {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Exception) {
            null
        }
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (level >= 0 && scale > 0) (level * 100 / scale) else 0
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val (storageTotal, storageFree) = readStorageStats()
        return SystemHealthSnapshot(
            batteryPercent = batteryPct,
            batteryTempC = tempTenths / 10f,
            isCharging = charging,
            storageTotalBytes = storageTotal,
            storageFreeBytes = storageFree,
            cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
            displayRefresh = readDisplayRefreshInfo()
        )
    }

    /**
     * Composite LeBest L2 Smoothness Score (0-100) derived strictly from real live signals:
     * - RAM pressure headroom (45 pts)
     * - Virtual RAM / swap thrashing headroom (15 pts)
     * - Internal eMMC storage headroom (15 pts)
     * - Battery thermal headroom for Unisoc T606 (15 pts)
     * - 90Hz display & 0.5x animation scale responsiveness (10 pts)
     */
    fun computeSmoothnessScore(
        mem: MemorySnapshot,
        health: SystemHealthSnapshot,
        scales: AnimationScales
    ): SmoothnessScore {
        // RAM (0-45)
        val ramScore = ((100 - mem.pressurePercent).coerceIn(0, 100) / 100f * 45f)
        val lowMemPenalty = if (mem.isLowMemory) 15f else 0f

        // Swap thrash on eMMC (0-15)
        val swapWarning = mem.swapTotalBytes > 0L &&
            (mem.swapUsedPercent >= 45 || mem.swapUsedBytes >= 750L * 1024L * 1024L)
        val swapScore = if (mem.swapTotalBytes > 0L) {
            ((100 - mem.swapUsedPercent).coerceIn(0, 100) / 100f * 15f)
        } else 15f

        // Storage headroom (0-15): <15% free or <8GB severely slows eMMC writes
        val storageLow = health.storageTotalBytes > 0L &&
            (health.storageFreePercent < 15 || health.storageFreeBytes < 8L * 1024L * 1024L * 1024L)
        val storageScore = when {
            health.storageTotalBytes <= 0L -> 15f
            health.storageFreePercent >= 25 -> 15f
            health.storageFreePercent >= 15 -> 11f
            health.storageFreePercent >= 8 -> 6f
            else -> 2f
        }

        // Thermal (0-15): Unisoc T606 starts throttling near 40C+
        val thermalWarm = health.batteryTempC >= 39f
        val thermalScore = when {
            health.batteryTempC <= 0f -> 15f
            health.batteryTempC < 35f -> 15f
            health.batteryTempC < 39f -> 12f
            health.batteryTempC < 42f -> 7f
            else -> 3f
        }

        // Motion & Refresh (0-10)
        val animPts = when {
            scales.isOptimized -> 5f
            scales.windowScale < 1f || scales.transitionScale < 1f -> 3f
            else -> 1f
        }
        val hzPts = when {
            !health.displayRefresh.supports90Hz -> 5f
            health.displayRefresh.isHighRefreshActive -> 5f
            else -> 1f
        }

        val total = (ramScore - lowMemPenalty + swapScore + storageScore + thermalScore + animPts + hzPts)
            .roundToInt()
            .coerceIn(0, 100)

        val grade = when {
            total >= 80 -> "iPhone-Smooth"
            total >= 62 -> "Balanced"
            total >= 42 -> "Heavy Load"
            else -> "Needs Trim"
        }

        return SmoothnessScore(
            score = total,
            gradeLabel = grade,
            swapWarning = swapWarning,
            storageLow = storageLow,
            thermalWarm = thermalWarm
        )
    }

    fun readSystemAccessStatus(): SystemAccessStatus {
        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

        val batteryUnrestricted = try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.isIgnoringBatteryOptimizations(context.packageName)
        } catch (_: Exception) {
            false
        }

        val iconVisible = try {
            LauncherIconHelper.isLauncherIconVisible(context)
        } catch (_: Exception) {
            true
        }

        return SystemAccessStatus(
            notificationsGranted = notifGranted,
            usageAccessGranted = hasUsageAccess(),
            batteryUnrestricted = batteryUnrestricted,
            launcherIconVisible = iconVisible
        )
    }

    fun readAnimationScales(): AnimationScales {
        val resolver = context.contentResolver
        return AnimationScales(
            windowScale = safeReadGlobalFloat(resolver, Settings.Global.WINDOW_ANIMATION_SCALE, 1f),
            transitionScale = safeReadGlobalFloat(resolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f),
            animatorScale = safeReadGlobalFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        )
    }

    fun readDeviceProfile(): DeviceProfile {
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        val (storageTotal, _) = readStorageStats()
        val mfr = Build.MANUFACTURER.orEmpty().replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
        }
        return DeviceProfile(
            manufacturer = mfr,
            model = Build.MODEL.orEmpty(),
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            hardware = Build.HARDWARE.orEmpty().uppercase(Locale.US),
            totalRamBytes = memInfo.totalMem,
            totalStorageBytes = storageTotal,
            cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        )
    }

    fun hasUsageAccess(): Boolean {
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }
    }

    suspend fun loadInstalledApps(protectedPackages: Set<String>): List<ManagedApp> =
        withContext(Dispatchers.IO) {
            val usageMap = if (hasUsageAccess()) readRecentUsageMap() else emptyMap()
            val launchables = queryLaunchableApps()
            val selfPkg = context.packageName

            val seen = HashSet<String>()
            val result = mutableListOf<ManagedApp>()
            for (info in launchables) {
                val pkg = info.activityInfo?.packageName ?: continue
                if (pkg == selfPkg || !seen.add(pkg)) continue
                val label = try {
                    info.loadLabel(packageManager)?.toString()?.trim().orEmpty().ifEmpty { pkg }
                } catch (_: Exception) {
                    pkg
                }
                val usage = usageMap[pkg]
                result.add(
                    ManagedApp(
                        packageName = pkg,
                        label = label,
                        lastTimeUsedMs = usage?.lastTimeUsed ?: 0L,
                        foregroundTimeMs = usage?.totalTimeInForeground ?: 0L,
                        isProtected = protectedPackages.contains(pkg)
                    )
                )
            }
            result.sortedWith(
                compareByDescending<ManagedApp> { it.isProtected }
                    .thenByDescending { it.lastTimeUsedMs }
                    .thenBy { it.label.lowercase(Locale.getDefault()) }
            )
        }

    fun loadAppIconBitmap(packageName: String): Bitmap? {
        iconCache.get(packageName)?.let { return it }
        return try {
            val drawable = packageManager.getApplicationIcon(packageName)
            val bitmap = drawableToBoundedBitmap(drawable, MAX_ICON_PX)
            iconCache.put(packageName, bitmap)
            bitmap
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Trims idle background processes safely without killing:
     * - SmoothRAM itself
     * - The user's default Home Launcher (prevents home screen redraw lag on LeBest L2!)
     * - The currently active foreground app (when Usage Access is granted)
     * - User-protected "Keep Warm" apps
     */
    suspend fun optimizeMemory(
        protectedPackages: Set<String>,
        alertThresholdPercent: Int,
        isAutoTrim: Boolean = false
    ): OptimizationRecord = withContext(Dispatchers.IO) {
        val beforeSnap = readMemorySnapshot(alertThresholdPercent)
        val selfPkg = context.packageName
        val homeLauncherPkgs = queryHomeLauncherPackages()
        val activeForegroundPkg = if (hasUsageAccess()) findMostRecentForegroundPackage() else null

        val candidatePackages = queryLaunchableApps()
            .mapNotNull { it.activityInfo?.packageName }
            .distinct()
            .filter { it != selfPkg }

        var trimmedCount = 0
        var protectedCount = 0

        for (pkg in candidatePackages) {
            val isCriticalKeep = protectedPackages.contains(pkg) ||
                homeLauncherPkgs.contains(pkg) ||
                (activeForegroundPkg != null && pkg == activeForegroundPkg)

            if (isCriticalKeep) {
                if (protectedPackages.contains(pkg)) protectedCount++
                continue
            }

            try {
                activityManager.killBackgroundProcesses(pkg)
                trimmedCount++
            } catch (_: SecurityException) {
                // Skip restricted OEM/system packages
            } catch (_: Exception) {
                // Defensive against Unisoc/OEM quirks
            }
        }

        // Clear only our own temporary cache directory
        try {
            clearDirContents(context.cacheDir)
        } catch (_: Exception) {
            // Non-fatal
        }

        if (!isAutoTrim) {
            System.gc()
            delay(420L)
        } else {
            delay(250L)
        }

        val afterSnap = readMemorySnapshot(alertThresholdPercent)
        val reclaimed = (afterSnap.availableBytes - beforeSnap.availableBytes).coerceAtLeast(0L)

        OptimizationRecord(
            timestampMs = System.currentTimeMillis(),
            beforeAvailBytes = beforeSnap.availableBytes,
            afterAvailBytes = afterSnap.availableBytes,
            reclaimedBytes = reclaimed,
            trimmedCount = trimmedCount,
            protectedCount = protectedCount,
            pressureBeforePercent = beforeSnap.pressurePercent,
            isAutoTrim = isAutoTrim
        )
    }

    private fun queryHomeLauncherPackages(): Set<String> {
        return try {
            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
            }
            val homes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(
                    homeIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            homes.mapNotNull { it.activityInfo?.packageName }.toSet()
        } catch (_: Exception) {
            emptySet()
        }
    }

    private fun findMostRecentForegroundPackage(): String? {
        return try {
            val usageManager =
                context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val now = System.currentTimeMillis()
            val stats = usageManager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                now - 60_000L,
                now
            ) ?: return null
            val recent = stats
                .filter { it.packageName != context.packageName && (now - it.lastTimeUsed) <= 10_000L }
                .maxByOrNull { it.lastTimeUsed }
            recent?.packageName
        } catch (_: Exception) {
            null
        }
    }

    private fun queryLaunchableApps(): List<ResolveInfo> {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(intent, 0)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun readRecentUsageMap(): Map<String, android.app.usage.UsageStats> {
        return try {
            val usageManager =
                context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val cal = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, -1)
            }
            val now = System.currentTimeMillis()
            val stats = usageManager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                cal.timeInMillis,
                now
            ) ?: return emptyMap()
            val map = HashMap<String, android.app.usage.UsageStats>()
            for (s in stats) {
                val existing = map[s.packageName]
                if (existing == null || s.lastTimeUsed > existing.lastTimeUsed) {
                    map[s.packageName] = s
                }
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun readStorageStats(): Pair<Long, Long> {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            stat.totalBytes to stat.availableBytes
        } catch (_: Exception) {
            0L to 0L
        }
    }

    private fun safeReadGlobalFloat(
        resolver: android.content.ContentResolver,
        name: String,
        defaultValue: Float
    ): Float = try {
        Settings.Global.getFloat(resolver, name, defaultValue)
    } catch (_: Exception) {
        defaultValue
    }

    private data class ProcMemStats(
        val activeBytes: Long = 0L,
        val cachedBytes: Long = 0L,
        val buffersBytes: Long = 0L,
        val swapTotalBytes: Long = 0L,
        val swapFreeBytes: Long = 0L
    )

    private fun readProcMemInfo(): ProcMemStats {
        val file = File("/proc/meminfo")
        if (!file.canRead()) return ProcMemStats()
        return try {
            var active = 0L
            var cached = 0L
            var buffers = 0L
            var swapTotal = 0L
            var swapFree = 0L
            file.forEachLine { line ->
                val parts = line.split(Regex("\\s+"))
                if (parts.size >= 2) {
                    val kb = parts[1].toLongOrNull() ?: 0L
                    when (parts[0]) {
                        "Active:" -> active = kb * 1024L
                        "Cached:" -> cached = kb * 1024L
                        "Buffers:" -> buffers = kb * 1024L
                        "SwapTotal:" -> swapTotal = kb * 1024L
                        "SwapFree:" -> swapFree = kb * 1024L
                    }
                }
            }
            ProcMemStats(active, cached, buffers, swapTotal, swapFree)
        } catch (_: Exception) {
            ProcMemStats()
        }
    }

    private fun drawableToBoundedBitmap(drawable: Drawable, maxPx: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            val src = drawable.bitmap
            return if (src.width > maxPx || src.height > maxPx) {
                Bitmap.createScaledBitmap(src, maxPx, maxPx, true)
            } else {
                src
            }
        }
        val bitmap = Bitmap.createBitmap(maxPx, maxPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }

    private fun clearDirContents(dir: File?) {
        if (dir == null || !dir.isDirectory) return
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                clearDirContents(child)
                child.delete()
            } else {
                child.delete()
            }
        }
    }

    companion object {
        // Ultra-light icon footprint for 4 GB Unisoc T606 RAM budget
        private const val MAX_ICON_PX = 88
    }
}
