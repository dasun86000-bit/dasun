package com.example.service

import com.example.model.MemorySnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-local reactive bridge keeping the persistent RamGuardService,
 * Quick Settings Tile, and Compose UI synchronized without extra broadcast overhead.
 */
object ServiceStateBus {
    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

    private val _latestSnapshot = MutableStateFlow<MemorySnapshot?>(null)
    val latestSnapshot: StateFlow<MemorySnapshot?> = _latestSnapshot.asStateFlow()

    fun setServiceRunning(running: Boolean) {
        _isServiceRunning.value = running
    }

    fun publishSnapshot(snapshot: MemorySnapshot) {
        _latestSnapshot.value = snapshot
    }
}
