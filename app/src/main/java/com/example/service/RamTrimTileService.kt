package com.example.service

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.R
import com.example.data.MemoryMonitorRepository
import com.example.data.PreferencesRepository
import com.example.util.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Quick Settings Tile letting users run a silent RAM trim straight from the notification shade
 * — works smoothly even when the home screen launcher icon is hidden.
 */
class RamTrimTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onStartListening() {
        super.onStartListening()
        updateTileDisplay(subtitleOverride = null)
    }

    override fun onClick() {
        super.onClick()
        val tile = qsTile ?: return
        tile.state = Tile.STATE_ACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = "Trimming…"
        }
        tile.updateTile()

        tileScope.launch {
            val appCtx = applicationContext
            val prefsRepo = PreferencesRepository(appCtx)
            val memRepo = MemoryMonitorRepository(appCtx)
            val prefs = prefsRepo.getSnapshot()

            val record = memRepo.optimizeMemory(
                protectedPackages = prefs.protectedPackages,
                alertThresholdPercent = prefs.alertThresholdPercent,
                isAutoTrim = false
            )
            prefsRepo.addOptimizationRecord(record)

            val snap = memRepo.readMemorySnapshot(prefs.alertThresholdPercent)
            ServiceStateBus.publishSnapshot(snap)

            val label = if (record.reclaimedBytes > 0L) {
                "+${Formatters.formatBytes(record.reclaimedBytes)}"
            } else {
                "Smooth ${snap.pressurePercent}%"
            }
            updateTileDisplay(subtitleOverride = label)
        }
    }

    override fun onDestroy() {
        tileScope.cancel()
        super.onDestroy()
    }

    private fun updateTileDisplay(subtitleOverride: String?) {
        val tile = qsTile ?: return
        val memRepo = MemoryMonitorRepository(applicationContext)
        val snap = memRepo.readMemorySnapshot()
        tile.label = getString(R.string.tile_label)
        tile.state = if (ServiceStateBus.isServiceRunning.value) {
            Tile.STATE_ACTIVE
        } else {
            Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitleOverride ?: "${snap.pressurePercent}% used"
        }
        tile.updateTile()
    }
}
