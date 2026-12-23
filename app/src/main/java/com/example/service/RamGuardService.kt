package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.MemoryMonitorRepository
import com.example.data.PreferencesRepository
import com.example.model.MemorySnapshot
import com.example.model.PressureLevel
import com.example.util.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Adaptive RAM Guard foreground service tuned for LeBest L2 (Unisoc T606 / 4 GB RAM / Android 14).
 * - Silent ongoing notification with live pressure, "Trim Now", and "Stop" actions
 * - Pauses polling when screen turns OFF and performs one gentle sleep-safe trim if needed
 * - Thermal + swap-thrash aware: trims earlier when eMMC virtual RAM swap builds up or battery warms
 * - Low-battery backoff: slows polling to 60s when battery < 15% and not charging
 */
class RamGuardService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var memoryRepo: MemoryMonitorRepository
    private lateinit var prefsRepo: PreferencesRepository
    private lateinit var notificationManager: NotificationManager

    private var monitorJob: Job? = null
    @Volatile
    private var lastAutoTrimTimeMs: Long = 0L
    @Volatile
    private var isScreenInteractive: Boolean = true
    private var screenReceiverRegistered: Boolean = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    stopMonitorLoop()
                    handleScreenOffTrim()
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenInteractive = true
                    startMonitorLoop()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        memoryRepo = MemoryMonitorRepository(applicationContext)
        prefsRepo = PreferencesRepository(applicationContext)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        isScreenInteractive = pm.isInteractive

        createNotificationChannel()
        registerScreenReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                serviceScope.launch {
                    try {
                        prefsRepo.setServiceEnabled(false)
                    } finally {
                        stopSelfCleanly()
                    }
                }
                return START_NOT_STICKY
            }

            ACTION_TRIM_NOW -> {
                ensureForeground()
                serviceScope.launch {
                    runTrimAndUpdateNotification(isAutoTrim = false)
                }
                return START_STICKY
            }

            else -> {
                ensureForeground()
                ServiceStateBus.setServiceRunning(true)
                if (isScreenInteractive) {
                    startMonitorLoop()
                }
                return START_STICKY
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopMonitorLoop()
        unregisterScreenReceiverSafely()
        ServiceStateBus.setServiceRunning(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureForeground() {
        val snap = memoryRepo.readMemorySnapshot()
        ServiceStateBus.publishSnapshot(snap)
        val notification = buildNotification(snap, note = null)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            // Gracefully handle strict OEM foreground restrictions
        }
    }

    private fun startMonitorLoop() {
        if (monitorJob?.isActive == true) return
        monitorJob = serviceScope.launch {
            while (isActive && isScreenInteractive) {
                val prefs = prefsRepo.getSnapshot()
                if (!prefs.serviceEnabled) {
                    stopSelfCleanly()
                    break
                }

                val snap = memoryRepo.readMemorySnapshot(prefs.alertThresholdPercent)
                val health = memoryRepo.readSystemHealth()
                ServiceStateBus.publishSnapshot(snap)

                val swapThrashing = snap.swapTotalBytes > 0L &&
                    snap.swapUsedPercent >= prefs.ramProfile.swapThrashPercent
                val thermalWarm = health.batteryTempC >= 39f
                val lowBatteryIdle = health.batteryPercent in 1..15 && !health.isCharging

                val statusNote = when {
                    swapThrashing -> "Virtual RAM heavy (${snap.swapUsedPercent}%) • ${Formatters.formatBytes(snap.availableBytes)} free"
                    thermalWarm -> "Warm (${health.batteryTempC}°C) • ${Formatters.formatBytes(snap.availableBytes)} free"
                    else -> null
                }
                updateNotification(snap, note = statusNote)

                val now = System.currentTimeMillis()
                val effectiveCooldown = if (snap.isLowMemory || thermalWarm) {
                    (prefs.ramProfile.trimCooldownMs * 0.8f).toLong().coerceAtLeast(120_000L)
                } else {
                    prefs.ramProfile.trimCooldownMs
                }
                val cooldownElapsed = (now - lastAutoTrimTimeMs) >= effectiveCooldown
                val needsTrim = snap.isLowMemory ||
                    snap.pressurePercent >= prefs.alertThresholdPercent ||
                    (swapThrashing && snap.pressurePercent >= (prefs.alertThresholdPercent - 8).coerceAtLeast(58))

                if (prefs.autoTrimEnabled && !lowBatteryIdle && needsTrim && cooldownElapsed) {
                    lastAutoTrimTimeMs = now
                    runTrimAndUpdateNotification(isAutoTrim = true)
                }

                val nextDelayMs = when {
                    lowBatteryIdle -> LOW_BATTERY_POLL_MS
                    snap.pressurePercent >= (prefs.alertThresholdPercent - 6) || thermalWarm || swapThrashing ->
                        (prefs.ramProfile.pollIntervalMs * 0.75f).toLong().coerceAtLeast(15_000L)
                    else -> prefs.ramProfile.pollIntervalMs
                }
                delay(nextDelayMs)
            }
        }
    }

    private fun stopMonitorLoop() {
        monitorJob?.cancel()
        monitorJob = null
    }

    private fun handleScreenOffTrim() {
        serviceScope.launch {
            val prefs = prefsRepo.getSnapshot()
            if (!prefs.serviceEnabled || !prefs.trimOnScreenOff) return@launch
            val snap = memoryRepo.readMemorySnapshot(prefs.alertThresholdPercent)
            val now = System.currentTimeMillis()
            val cooldownElapsed = (now - lastAutoTrimTimeMs) >= prefs.ramProfile.trimCooldownMs
            val swapThrashing = snap.swapTotalBytes > 0L &&
                snap.swapUsedPercent >= prefs.ramProfile.swapThrashPercent
            if ((snap.isLowMemory || swapThrashing || snap.pressurePercent >= (prefs.alertThresholdPercent - 6).coerceAtLeast(58)) && cooldownElapsed) {
                lastAutoTrimTimeMs = now
                runTrimAndUpdateNotification(isAutoTrim = true)
            }
        }
    }

    private suspend fun runTrimAndUpdateNotification(isAutoTrim: Boolean) {
        val prefs = prefsRepo.getSnapshot()
        val record = memoryRepo.optimizeMemory(
            protectedPackages = prefs.protectedPackages,
            alertThresholdPercent = prefs.alertThresholdPercent,
            isAutoTrim = isAutoTrim
        )
        prefsRepo.addOptimizationRecord(record)

        val afterSnap = memoryRepo.readMemorySnapshot(prefs.alertThresholdPercent)
        ServiceStateBus.publishSnapshot(afterSnap)

        val note = if (record.reclaimedBytes > 0L) {
            "Reclaimed ${Formatters.formatBytes(record.reclaimedBytes)} (${record.trimmedCount} trimmed)"
        } else {
            "Already smooth (${record.trimmedCount} checked)"
        }
        updateNotification(afterSnap, note = note)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
                setSound(null, null)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(snapshot: MemorySnapshot, note: String?) {
        try {
            notificationManager.notify(NOTIFICATION_ID, buildNotification(snapshot, note))
        } catch (_: SecurityException) {
            // Notifications permission revoked
        }
    }

    private fun buildNotification(snapshot: MemorySnapshot, note: String?): Notification {
        val statusWord = when (snapshot.pressureLevel) {
            PressureLevel.SMOOTH -> getString(R.string.pressure_smooth)
            PressureLevel.MODERATE -> getString(R.string.pressure_moderate)
            PressureLevel.TIGHT -> getString(R.string.pressure_tight)
        }

        val title = "RAM $statusWord • ${snapshot.pressurePercent}%"
        val body = note ?: "${Formatters.formatBytes(snapshot.availableBytes)} free of ${Formatters.formatBytes(snapshot.totalBytes)}"

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            REQ_OPEN,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val trimIntent = Intent(this, RamGuardService::class.java).apply { action = ACTION_TRIM_NOW }
        val trimPending = PendingIntent.getService(
            this,
            REQ_TRIM,
            trimIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, RamGuardService::class.java).apply { action = ACTION_STOP }
        val stopPending = PendingIntent.getService(
            this,
            REQ_STOP,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_ram)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, getString(R.string.notif_action_trim), trimPending)
            .addAction(0, getString(R.string.notif_action_stop), stopPending)
            .build()
    }

    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        screenReceiverRegistered = true
    }

    private fun unregisterScreenReceiverSafely() {
        if (!screenReceiverRegistered) return
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
            // Already unregistered
        }
        screenReceiverRegistered = false
    }

    private fun stopSelfCleanly() {
        stopMonitorLoop()
        ServiceStateBus.setServiceRunning(false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        private const val CHANNEL_ID = "smoothram_guard_channel"
        private const val NOTIFICATION_ID = 4021
        private const val REQ_OPEN = 100
        private const val REQ_TRIM = 101
        private const val REQ_STOP = 102
        private const val LOW_BATTERY_POLL_MS = 60_000L

        const val ACTION_START = "com.aistudio.smoothram.ACTION_START"
        const val ACTION_STOP = "com.aistudio.smoothram.ACTION_STOP"
        const val ACTION_TRIM_NOW = "com.aistudio.smoothram.ACTION_TRIM_NOW"

        fun start(context: Context) {
            val intent = Intent(context, RamGuardService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, RamGuardService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
                context.stopService(Intent(context, RamGuardService::class.java))
            }
        }

        fun triggerTrimNow(context: Context) {
            val intent = Intent(context, RamGuardService::class.java).apply {
                action = ACTION_TRIM_NOW
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
