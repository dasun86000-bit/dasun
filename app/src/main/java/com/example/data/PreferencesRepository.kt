package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.OptimizationRecord
import com.example.model.RamProfile
import com.example.model.ThemeMode
import com.example.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.smoothRamDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "smoothram_prefs"
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val PROTECTED_PACKAGES = stringSetPreferencesKey("protected_packages")
        val ALERT_THRESHOLD = intPreferencesKey("alert_threshold_percent")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val RAM_PROFILE = stringPreferencesKey("ram_profile")
        val SERVICE_ENABLED = booleanPreferencesKey("service_enabled")
        val AUTO_TRIM_ENABLED = booleanPreferencesKey("auto_trim_enabled")
        val TRIM_ON_SCREEN_OFF = booleanPreferencesKey("trim_on_screen_off")
        val HIDE_LAUNCHER_ICON = booleanPreferencesKey("hide_launcher_icon")
        val TOTAL_AUTO_TRIMS = intPreferencesKey("total_auto_trims")
        val LAST_AUTO_TRIM_MS = longPreferencesKey("last_auto_trim_ms")
        val HISTORY_LOG = stringPreferencesKey("optimization_history_log")
    }

    val preferences: Flow<UserPreferences> = context.smoothRamDataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences()) else throw e
        }
        .map { prefs -> mapPrefs(prefs) }

    suspend fun getSnapshot(): UserPreferences = preferences.first()

    suspend fun toggleProtectedPackage(packageName: String) {
        context.smoothRamDataStore.edit { prefs ->
            val current = prefs[Keys.PROTECTED_PACKAGES]?.toMutableSet() ?: mutableSetOf()
            if (!current.add(packageName)) {
                current.remove(packageName)
            }
            prefs[Keys.PROTECTED_PACKAGES] = current
        }
    }

    suspend fun setAlertThreshold(percent: Int) {
        context.smoothRamDataStore.edit { prefs ->
            prefs[Keys.ALERT_THRESHOLD] = percent.coerceIn(65, 95)
            prefs[Keys.RAM_PROFILE] = RamProfile.CUSTOM.storageKey
        }
    }

    suspend fun setRamProfile(profile: RamProfile) {
        context.smoothRamDataStore.edit { prefs ->
            prefs[Keys.RAM_PROFILE] = profile.storageKey
            if (profile != RamProfile.CUSTOM) {
                prefs[Keys.ALERT_THRESHOLD] = profile.defaultThresholdPercent
            }
        }
    }

    suspend fun setServiceEnabled(enabled: Boolean) {
        context.smoothRamDataStore.edit { prefs ->
            prefs[Keys.SERVICE_ENABLED] = enabled
        }
    }

    suspend fun setAutoTrimEnabled(enabled: Boolean) {
        context.smoothRamDataStore.edit { prefs ->
            prefs[Keys.AUTO_TRIM_ENABLED] = enabled
        }
    }

    suspend fun setTrimOnScreenOff(enabled: Boolean) {
        context.smoothRamDataStore.edit { prefs ->
            prefs[Keys.TRIM_ON_SCREEN_OFF] = enabled
        }
    }

    suspend fun setHideLauncherIcon(hidden: Boolean) {
        context.smoothRamDataStore.edit { prefs ->
            prefs[Keys.HIDE_LAUNCHER_ICON] = hidden
        }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.smoothRamDataStore.edit { prefs ->
            prefs[Keys.HAPTICS_ENABLED] = enabled
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.smoothRamDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.storageKey
        }
    }

    suspend fun addOptimizationRecord(record: OptimizationRecord) {
        context.smoothRamDataStore.edit { prefs ->
            val existing = decodeHistory(prefs[Keys.HISTORY_LOG])
            val updated = (listOf(record) + existing).take(MAX_HISTORY_ITEMS)
            prefs[Keys.HISTORY_LOG] = encodeHistory(updated)
            if (record.isAutoTrim) {
                prefs[Keys.TOTAL_AUTO_TRIMS] = (prefs[Keys.TOTAL_AUTO_TRIMS] ?: 0) + 1
                prefs[Keys.LAST_AUTO_TRIM_MS] = record.timestampMs
            }
        }
    }

    private fun mapPrefs(prefs: Preferences): UserPreferences {
        val profile = RamProfile.fromKey(prefs[Keys.RAM_PROFILE])
        return UserPreferences(
            protectedPackages = prefs[Keys.PROTECTED_PACKAGES] ?: emptySet(),
            alertThresholdPercent = (prefs[Keys.ALERT_THRESHOLD] ?: profile.defaultThresholdPercent)
                .coerceIn(65, 95),
            hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
            themeMode = ThemeMode.fromKey(prefs[Keys.THEME_MODE]),
            ramProfile = profile,
            serviceEnabled = prefs[Keys.SERVICE_ENABLED] ?: false,
            autoTrimEnabled = prefs[Keys.AUTO_TRIM_ENABLED] ?: true,
            trimOnScreenOff = prefs[Keys.TRIM_ON_SCREEN_OFF] ?: true,
            hideLauncherIcon = prefs[Keys.HIDE_LAUNCHER_ICON] ?: false,
            totalAutoTrims = prefs[Keys.TOTAL_AUTO_TRIMS] ?: 0,
            lastAutoTrimMs = prefs[Keys.LAST_AUTO_TRIM_MS] ?: 0L,
            history = decodeHistory(prefs[Keys.HISTORY_LOG])
        )
    }

    private fun encodeHistory(items: List<OptimizationRecord>): String =
        items.joinToString(separator = ";") { r ->
            listOf(
                r.timestampMs,
                r.beforeAvailBytes,
                r.afterAvailBytes,
                r.reclaimedBytes,
                r.trimmedCount,
                r.protectedCount,
                r.pressureBeforePercent,
                if (r.isAutoTrim) 1 else 0
            ).joinToString(separator = ",")
        }

    private fun decodeHistory(raw: String?): List<OptimizationRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(";").mapNotNull { entry ->
            val parts = entry.split(",")
            if (parts.size < 7) return@mapNotNull null
            try {
                OptimizationRecord(
                    timestampMs = parts[0].toLong(),
                    beforeAvailBytes = parts[1].toLong(),
                    afterAvailBytes = parts[2].toLong(),
                    reclaimedBytes = parts[3].toLong(),
                    trimmedCount = parts[4].toInt(),
                    protectedCount = parts[5].toInt(),
                    pressureBeforePercent = parts[6].toInt(),
                    isAutoTrim = parts.getOrNull(7) == "1"
                )
            } catch (_: NumberFormatException) {
                null
            }
        }
    }

    companion object {
        private const val MAX_HISTORY_ITEMS = 16
    }
}
