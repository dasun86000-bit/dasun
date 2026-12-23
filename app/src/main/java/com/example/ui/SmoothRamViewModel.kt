package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.MemoryMonitorRepository
import com.example.data.PreferencesRepository
import com.example.model.AnimationScales
import com.example.model.AppFilter
import com.example.model.DeviceProfile
import com.example.model.ManagedApp
import com.example.model.MemorySnapshot
import com.example.model.OptimizationRecord
import com.example.model.RamProfile
import com.example.model.SmoothnessScore
import com.example.model.SystemAccessStatus
import com.example.model.SystemHealthSnapshot
import com.example.model.ThemeMode
import com.example.model.UserPreferences
import com.example.service.RamGuardService
import com.example.service.ServiceStateBus
import com.example.util.LauncherIconHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class SmoothRamUiState(
    val memory: MemorySnapshot = MemorySnapshot(),
    val pressureHistory: List<Int> = emptyList(),
    val health: SystemHealthSnapshot = SystemHealthSnapshot(),
    val animationScales: AnimationScales = AnimationScales(),
    val deviceProfile: DeviceProfile = DeviceProfile(),
    val preferences: UserPreferences = UserPreferences(),
    val accessStatus: SystemAccessStatus = SystemAccessStatus(),
    val smoothnessScore: SmoothnessScore = SmoothnessScore(),
    val isServiceRunning: Boolean = false,
    val apps: List<ManagedApp> = emptyList(),
    val isLoadingApps: Boolean = false,
    val searchQuery: String = "",
    val appFilter: AppFilter = AppFilter.ALL,
    val isOptimizing: Boolean = false,
    val lastResultDialog: OptimizationRecord? = null,
    val hapticPulseTrigger: Int = 0
) {
    val hasUsageAccess: Boolean
        get() = accessStatus.usageAccessGranted

    val filteredApps: List<ManagedApp>
        get() {
            val byFilter = when (appFilter) {
                AppFilter.ALL -> apps
                AppFilter.RECENT -> apps.filter { it.lastTimeUsedMs > 0L }.ifEmpty { apps }
                AppFilter.PROTECTED -> apps.filter { it.isProtected }
            }
            val q = searchQuery.trim().lowercase()
            return if (q.isEmpty()) byFilter else byFilter.filter {
                it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }
}

class SmoothRamViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val memoryRepo = MemoryMonitorRepository(appContext)
    private val prefsRepo = PreferencesRepository(appContext)

    private val _uiState = MutableStateFlow(SmoothRamUiState())
    val uiState: StateFlow<SmoothRamUiState> = _uiState.asStateFlow()

    private var pollingJob: Job? = null

    init {
        val initialProfile = memoryRepo.readDeviceProfile()
        val initialHealth = memoryRepo.readSystemHealth()
        val initialScales = memoryRepo.readAnimationScales()
        val initialMem = memoryRepo.readMemorySnapshot()
        val initialAccess = memoryRepo.readSystemAccessStatus()
        val initialScore = memoryRepo.computeSmoothnessScore(initialMem, initialHealth, initialScales)

        _uiState.update {
            it.copy(
                deviceProfile = initialProfile,
                health = initialHealth,
                animationScales = initialScales,
                memory = initialMem,
                pressureHistory = List(6) { initialMem.pressurePercent },
                accessStatus = initialAccess,
                smoothnessScore = initialScore,
                isServiceRunning = ServiceStateBus.isServiceRunning.value
            )
        }

        viewModelScope.launch {
            ServiceStateBus.isServiceRunning.collect { running ->
                _uiState.update { it.copy(isServiceRunning = running) }
            }
        }

        viewModelScope.launch {
            ServiceStateBus.latestSnapshot.collect { snap ->
                if (snap != null) {
                    _uiState.update { state ->
                        if (snap.timestampMs > state.memory.timestampMs) {
                            state.copy(
                                memory = snap,
                                smoothnessScore = memoryRepo.computeSmoothnessScore(
                                    snap, state.health, state.animationScales
                                ),
                                pressureHistory = (state.pressureHistory + snap.pressurePercent)
                                    .takeLast(MAX_SPARKLINE_POINTS)
                            )
                        } else state
                    }
                }
            }
        }

        viewModelScope.launch {
            prefsRepo.preferences.collect { prefs ->
                val prevProtected = _uiState.value.preferences.protectedPackages
                _uiState.update { state ->
                    val updatedApps = state.apps.map { app ->
                        app.copy(isProtected = prefs.protectedPackages.contains(app.packageName))
                    }.sortedWith(
                        compareByDescending<ManagedApp> { it.isProtected }
                            .thenByDescending { it.lastTimeUsedMs }
                            .thenBy { it.label.lowercase() }
                    )
                    state.copy(preferences = prefs, apps = updatedApps)
                }
                if (prevProtected != prefs.protectedPackages && _uiState.value.apps.isEmpty()) {
                    refreshApps()
                }
            }
        }

        refreshApps()
        startPolling()
    }

    fun startPolling() {
        if (pollingJob?.isActive == true) return
        pollingJob = viewModelScope.launch {
            var tick = 0
            while (isActive) {
                val threshold = _uiState.value.preferences.alertThresholdPercent
                val mem = memoryRepo.readMemorySnapshot(threshold)
                val nextHealth = if (tick % 3 == 0) memoryRepo.readSystemHealth() else _uiState.value.health
                _uiState.update { state ->
                    val nextHistory = (state.pressureHistory + mem.pressurePercent)
                        .takeLast(MAX_SPARKLINE_POINTS)
                    state.copy(
                        memory = mem,
                        pressureHistory = nextHistory,
                        health = nextHealth,
                        smoothnessScore = memoryRepo.computeSmoothnessScore(
                            mem, nextHealth, state.animationScales
                        )
                    )
                }
                tick++
                delay(if (_uiState.value.isServiceRunning) SERVICE_UI_POLL_MS else POLL_INTERVAL_MS)
            }
        }
    }

    fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    fun onResumeRefresh() {
        val threshold = _uiState.value.preferences.alertThresholdPercent
        val access = memoryRepo.readSystemAccessStatus()
        val scales = memoryRepo.readAnimationScales()
        val health = memoryRepo.readSystemHealth()
        val mem = memoryRepo.readMemorySnapshot(threshold)
        _uiState.update {
            it.copy(
                accessStatus = access,
                animationScales = scales,
                health = health,
                memory = mem,
                smoothnessScore = memoryRepo.computeSmoothnessScore(mem, health, scales),
                isServiceRunning = ServiceStateBus.isServiceRunning.value
            )
        }
        refreshApps()
        startPolling()
    }

    fun refreshNow() {
        val threshold = _uiState.value.preferences.alertThresholdPercent
        val mem = memoryRepo.readMemorySnapshot(threshold)
        val health = memoryRepo.readSystemHealth()
        val scales = memoryRepo.readAnimationScales()
        val access = memoryRepo.readSystemAccessStatus()
        _uiState.update { state ->
            state.copy(
                memory = mem,
                health = health,
                animationScales = scales,
                accessStatus = access,
                smoothnessScore = memoryRepo.computeSmoothnessScore(mem, health, scales),
                pressureHistory = (state.pressureHistory + mem.pressurePercent).takeLast(MAX_SPARKLINE_POINTS)
            )
        }
    }

    fun refreshApps() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingApps = it.apps.isEmpty()) }
            val loaded = memoryRepo.loadInstalledApps(_uiState.value.preferences.protectedPackages)
            _uiState.update {
                it.copy(
                    apps = loaded,
                    isLoadingApps = false,
                    accessStatus = memoryRepo.readSystemAccessStatus()
                )
            }
        }
    }

    fun startBackgroundService() {
        viewModelScope.launch {
            prefsRepo.setServiceEnabled(true)
            RamGuardService.start(appContext)
            _uiState.update {
                it.copy(
                    isServiceRunning = true,
                    accessStatus = memoryRepo.readSystemAccessStatus()
                )
            }
        }
    }

    fun stopBackgroundService() {
        viewModelScope.launch {
            prefsRepo.setServiceEnabled(false)
            RamGuardService.stop(appContext)
            _uiState.update { it.copy(isServiceRunning = false) }
        }
    }

    fun optimizeNow() {
        if (_uiState.value.isOptimizing) return
        viewModelScope.launch {
            _uiState.update { it.copy(isOptimizing = true) }
            val state = _uiState.value
            val record = memoryRepo.optimizeMemory(
                protectedPackages = state.preferences.protectedPackages,
                alertThresholdPercent = state.preferences.alertThresholdPercent,
                isAutoTrim = false
            )
            prefsRepo.addOptimizationRecord(record)
            val afterMem = memoryRepo.readMemorySnapshot(state.preferences.alertThresholdPercent)
            val afterHealth = memoryRepo.readSystemHealth()
            ServiceStateBus.publishSnapshot(afterMem)
            _uiState.update { current ->
                current.copy(
                    isOptimizing = false,
                    memory = afterMem,
                    health = afterHealth,
                    pressureHistory = (current.pressureHistory + afterMem.pressurePercent)
                        .takeLast(MAX_SPARKLINE_POINTS),
                    lastResultDialog = record,
                    hapticPulseTrigger = if (current.preferences.hapticsEnabled) {
                        current.hapticPulseTrigger + 1
                    } else current.hapticPulseTrigger
                )
            }
        }
    }

    fun dismissResultDialog() {
        _uiState.update { it.copy(lastResultDialog = null) }
    }

    fun toggleProtectedApp(packageName: String) {
        viewModelScope.launch {
            prefsRepo.toggleProtectedPackage(packageName)
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setAppFilter(filter: AppFilter) {
        _uiState.update { it.copy(appFilter = filter) }
    }

    fun setRamProfile(profile: RamProfile) {
        viewModelScope.launch {
            prefsRepo.setRamProfile(profile)
        }
    }

    fun setAlertThreshold(percent: Int) {
        viewModelScope.launch {
            prefsRepo.setAlertThreshold(percent)
        }
    }

    fun setAutoTrimEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAutoTrimEnabled(enabled)
        }
    }

    fun setTrimOnScreenOff(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setTrimOnScreenOff(enabled)
        }
    }

    fun setLauncherIconHidden(hidden: Boolean) {
        viewModelScope.launch {
            LauncherIconHelper.setLauncherIconVisible(appContext, visible = !hidden)
            prefsRepo.setHideLauncherIcon(hidden)
            _uiState.update { it.copy(accessStatus = memoryRepo.readSystemAccessStatus()) }
        }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setHapticsEnabled(enabled)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            prefsRepo.setThemeMode(mode)
        }
    }

    fun loadAppIcon(packageName: String): Bitmap? = memoryRepo.loadAppIconBitmap(packageName)

    override fun onCleared() {
        stopPolling()
        super.onCleared()
    }

    companion object {
        private const val POLL_INTERVAL_MS = 1600L
        private const val SERVICE_UI_POLL_MS = 2200L
        private const val MAX_SPARKLINE_POINTS = 28
    }
}
