package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.RamProfile
import com.example.model.ThemeMode
import com.example.ui.SmoothRamUiState
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.SmoothRamThemeTokens
import com.example.util.Formatters
import com.example.util.SystemIntents
import kotlin.math.roundToInt

private const val ADB_L2_COMMAND =
    "adb shell settings put global window_animation_scale 0.5 && " +
        "adb shell settings put global transition_animation_scale 0.5 && " +
        "adb shell settings put global animator_duration_scale 0.5 && " +
        "adb shell settings put system peak_refresh_rate 90.0 && " +
        "adb shell settings put system min_refresh_rate 90.0"

@Composable
fun TuneScreen(
    state: SmoothRamUiState,
    onRamProfileChange: (RamProfile) -> Unit,
    onThresholdChange: (Int) -> Unit,
    onAutoTrimChange: (Boolean) -> Unit,
    onScreenOffTrimChange: (Boolean) -> Unit,
    onHideIconChange: (Boolean) -> Unit,
    onToggleServiceClick: () -> Unit,
    onRequestNotifications: () -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val semantic = SmoothRamThemeTokens.semantic
    val scales = state.animationScales
    val profile = state.deviceProfile
    val access = state.accessStatus
    var showHideIconDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(
                start = 18.dp,
                end = 18.dp,
                top = 12.dp,
                bottom = 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.tune_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = stringResource(R.string.l2_badge_active),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.tune_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Live LeBest L2 Smooth Checklist
            item {
                Text(
                    text = stringResource(R.string.section_l2_checklist),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
            item {
                val refresh = state.health.displayRefresh
                val refreshOk = !refresh.supports90Hz || refresh.isHighRefreshActive
                val refreshSub = when {
                    refresh.isHighRefreshActive -> stringResource(R.string.chk_refresh_ok, refresh.currentHz)
                    refresh.supports90Hz -> stringResource(R.string.chk_refresh_action, refresh.currentHz)
                    else -> stringResource(R.string.chk_refresh_na, refresh.currentHz)
                }
                val animOk = scales.isOptimized
                val swapOk = !state.smoothnessScore.swapWarning
                val storageOk = !state.smoothnessScore.storageLow
                val guardOk = state.isServiceRunning
                val batteryOk = access.batteryUnrestricted

                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantic.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                        ChecklistRow(
                            title = stringResource(R.string.chk_refresh_title),
                            subtitle = refreshSub,
                            passed = refreshOk,
                            onClick = { SystemIntents.openDisplaySettings(context) },
                            testTag = "chk_refresh"
                        )
                        HorizontalDivider(color = semantic.border, modifier = Modifier.padding(start = 56.dp, end = 16.dp))
                        ChecklistRow(
                            title = stringResource(R.string.chk_anim_title),
                            subtitle = if (animOk) {
                                stringResource(R.string.chk_anim_ok)
                            } else {
                                stringResource(R.string.chk_anim_action, Formatters.formatAnimationScale(scales.windowScale))
                            },
                            passed = animOk,
                            onClick = { SystemIntents.openDeveloperOptions(context) },
                            testTag = "chk_anim"
                        )
                        HorizontalDivider(color = semantic.border, modifier = Modifier.padding(start = 56.dp, end = 16.dp))
                        ChecklistRow(
                            title = stringResource(R.string.chk_swap_title),
                            subtitle = if (swapOk) {
                                stringResource(R.string.chk_swap_ok, state.memory.swapUsedPercent)
                            } else {
                                stringResource(R.string.chk_swap_action, state.memory.swapUsedPercent)
                            },
                            passed = swapOk,
                            onClick = { SystemIntents.openManageAllApps(context) },
                            testTag = "chk_swap"
                        )
                        HorizontalDivider(color = semantic.border, modifier = Modifier.padding(start = 56.dp, end = 16.dp))
                        ChecklistRow(
                            title = stringResource(R.string.chk_storage_title),
                            subtitle = if (storageOk) {
                                stringResource(
                                    R.string.chk_storage_ok,
                                    Formatters.formatCompactGb(state.health.storageFreeBytes),
                                    state.health.storageFreePercent
                                )
                            } else {
                                stringResource(
                                    R.string.chk_storage_action,
                                    Formatters.formatCompactGb(state.health.storageFreeBytes)
                                )
                            },
                            passed = storageOk,
                            onClick = { SystemIntents.openStorageSettings(context) },
                            testTag = "chk_storage"
                        )
                        HorizontalDivider(color = semantic.border, modifier = Modifier.padding(start = 56.dp, end = 16.dp))
                        ChecklistRow(
                            title = stringResource(R.string.chk_guard_title),
                            subtitle = stringResource(if (guardOk) R.string.chk_guard_ok else R.string.chk_guard_action),
                            passed = guardOk,
                            onClick = onToggleServiceClick,
                            testTag = "chk_guard"
                        )
                        HorizontalDivider(color = semantic.border, modifier = Modifier.padding(start = 56.dp, end = 16.dp))
                        ChecklistRow(
                            title = stringResource(R.string.chk_battery_title),
                            subtitle = stringResource(if (batteryOk) R.string.chk_battery_ok else R.string.chk_battery_action),
                            passed = batteryOk,
                            onClick = { SystemIntents.requestIgnoreBatteryOptimizations(context) },
                            testTag = "chk_battery"
                        )
                    }
                }
            }

            // 4 GB RAM Tuning Profile
            item {
                Text(
                    text = stringResource(R.string.section_profile),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantic.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        val ramProfiles = listOf(
                            RamProfile.FOUR_GB to stringResource(R.string.profile_four_gb),
                            RamProfile.BALANCED to stringResource(R.string.profile_balanced),
                            RamProfile.CUSTOM to stringResource(R.string.profile_custom)
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            ramProfiles.forEachIndexed { idx, (ramProfile, label) ->
                                SegmentedButton(
                                    selected = state.preferences.ramProfile == ramProfile,
                                    onClick = { onRamProfileChange(ramProfile) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = idx,
                                        count = ramProfiles.size
                                    ),
                                    modifier = Modifier.testTag("profile_${ramProfile.storageKey}")
                                ) {
                                    Text(label, maxLines = 1)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        val descRes = when (state.preferences.ramProfile) {
                            RamProfile.FOUR_GB -> R.string.profile_four_gb_desc
                            RamProfile.BALANCED -> R.string.profile_balanced_desc
                            RamProfile.CUSTOM -> R.string.profile_custom_desc
                        }
                        Text(
                            text = stringResource(descRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.guard_threshold_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${state.preferences.alertThresholdPercent}%",
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = state.preferences.alertThresholdPercent.toFloat(),
                            onValueChange = { onThresholdChange(it.roundToInt()) },
                            valueRange = 65f..95f,
                            steps = 5,
                            modifier = Modifier.testTag("threshold_slider")
                        )
                    }
                }
            }

            // Background Service & Stealth Mode
            item {
                Text(
                    text = stringResource(R.string.section_stealth),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantic.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        ToggleRow(
                            title = stringResource(R.string.guard_auto_trim_title),
                            subtitle = stringResource(R.string.guard_auto_trim_body),
                            checked = state.preferences.autoTrimEnabled,
                            onCheckedChange = onAutoTrimChange,
                            testTag = "auto_trim_switch"
                        )
                        HorizontalDivider(color = semantic.border, modifier = Modifier.padding(vertical = 10.dp))
                        ToggleRow(
                            title = stringResource(R.string.guard_screen_off_title),
                            subtitle = stringResource(R.string.guard_screen_off_body),
                            checked = state.preferences.trimOnScreenOff,
                            onCheckedChange = onScreenOffTrimChange,
                            testTag = "screen_off_trim_switch"
                        )
                        HorizontalDivider(color = semantic.border, modifier = Modifier.padding(vertical = 10.dp))
                        ToggleRow(
                            icon = Icons.Rounded.VisibilityOff,
                            title = stringResource(R.string.guard_hide_icon_title),
                            subtitle = stringResource(R.string.guard_hide_icon_body),
                            checked = !access.launcherIconVisible,
                            onCheckedChange = { shouldHide ->
                                if (shouldHide) {
                                    showHideIconDialog = true
                                } else {
                                    onHideIconChange(false)
                                }
                            },
                            testTag = "hide_icon_switch"
                        )
                    }
                }
            }

            // System Access Hub (honest official permissions)
            item {
                Text(
                    text = stringResource(R.string.section_access),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantic.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                        AccessRow(
                            icon = Icons.Rounded.Notifications,
                            title = stringResource(R.string.access_notifications_title),
                            subtitle = stringResource(R.string.access_notifications_body),
                            granted = access.notificationsGranted,
                            onClick = onRequestNotifications,
                            testTag = "access_notifications"
                        )
                        HorizontalDivider(color = semantic.border, modifier = Modifier.padding(start = 66.dp, end = 16.dp))
                        AccessRow(
                            icon = Icons.Rounded.BatterySaver,
                            title = stringResource(R.string.access_battery_title),
                            subtitle = stringResource(R.string.access_battery_body),
                            granted = access.batteryUnrestricted,
                            onClick = { SystemIntents.requestIgnoreBatteryOptimizations(context) },
                            testTag = "access_battery"
                        )
                        HorizontalDivider(color = semantic.border, modifier = Modifier.padding(start = 66.dp, end = 16.dp))
                        AccessRow(
                            icon = Icons.Rounded.Insights,
                            title = stringResource(R.string.access_usage_title),
                            subtitle = stringResource(R.string.access_usage_body),
                            granted = access.usageAccessGranted,
                            onClick = { SystemIntents.openUsageAccessSettings(context) },
                            testTag = "access_usage"
                        )
                        HorizontalDivider(color = semantic.border, modifier = Modifier.padding(start = 66.dp, end = 16.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = semantic.textTertiary,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.access_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Live Animation Scales Card
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantic.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (scales.isOptimized) semantic.smoothContainer else MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (scales.isOptimized) Icons.Rounded.CheckCircle else Icons.Rounded.Speed,
                                        contentDescription = null,
                                        tint = if (scales.isOptimized) semantic.smooth else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.section_animations),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ScaleBadge(
                                label = stringResource(R.string.anim_window),
                                value = Formatters.formatAnimationScale(scales.windowScale),
                                isSnappy = scales.windowScale <= 0.5f,
                                modifier = Modifier.weight(1f)
                            )
                            ScaleBadge(
                                label = stringResource(R.string.anim_transition),
                                value = Formatters.formatAnimationScale(scales.transitionScale),
                                isSnappy = scales.transitionScale <= 0.5f,
                                modifier = Modifier.weight(1f)
                            )
                            ScaleBadge(
                                label = stringResource(R.string.anim_animator),
                                value = Formatters.formatAnimationScale(scales.animatorScale),
                                isSnappy = scales.animatorScale <= 0.5f,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = stringResource(R.string.anim_tip_title),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.anim_tip_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Button(
                            onClick = { SystemIntents.openDeveloperOptions(context) },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("open_dev_options_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeveloperMode,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.action_open_dev_options))
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        val copiedMsg = stringResource(R.string.adb_copied_toast)
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("SmoothRAM L2 ADB", ADB_L2_COMMAND))
                                Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
                            },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("copy_adb_command_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.action_copy_adb_l2))
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.adb_l2_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.textTertiary
                        )
                    }
                }
            }

            // System Shortcuts Section
            item {
                Text(
                    text = stringResource(R.string.section_shortcuts),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantic.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        ShortcutRow(
                            icon = Icons.Rounded.Storage,
                            tint = MaterialTheme.colorScheme.primary,
                            title = stringResource(R.string.shortcut_storage_title),
                            subtitle = stringResource(R.string.shortcut_storage_body),
                            onClick = { SystemIntents.openStorageSettings(context) },
                            testTag = "shortcut_storage"
                        )
                        HorizontalDivider(color = semantic.border, modifier = Modifier.padding(start = 66.dp, end = 16.dp))
                        ShortcutRow(
                            icon = Icons.Rounded.BatterySaver,
                            tint = semantic.smooth,
                            title = stringResource(R.string.shortcut_battery_title),
                            subtitle = stringResource(R.string.shortcut_battery_body),
                            onClick = { SystemIntents.openBatteryOptimizationSettings(context) },
                            testTag = "shortcut_battery"
                        )
                        HorizontalDivider(color = semantic.border, modifier = Modifier.padding(start = 66.dp, end = 16.dp))
                        ShortcutRow(
                            icon = Icons.Rounded.Tune,
                            tint = semantic.cached,
                            title = stringResource(R.string.shortcut_display_title),
                            subtitle = stringResource(R.string.shortcut_display_body),
                            onClick = { SystemIntents.openDisplaySettings(context) },
                            testTag = "shortcut_display"
                        )
                        HorizontalDivider(color = semantic.border, modifier = Modifier.padding(start = 66.dp, end = 16.dp))
                        ShortcutRow(
                            icon = Icons.Rounded.Apps,
                            tint = semantic.moderate,
                            title = stringResource(R.string.shortcut_apps_title),
                            subtitle = stringResource(R.string.shortcut_apps_body),
                            onClick = { SystemIntents.openManageAllApps(context) },
                            testTag = "shortcut_manage_apps"
                        )
                    }
                }
            }

            // Preferences (Haptics & Theme)
            item {
                Text(
                    text = stringResource(R.string.section_smart_guard),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantic.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        ToggleRow(
                            title = stringResource(R.string.guard_haptics_title),
                            subtitle = stringResource(R.string.guard_haptics_body),
                            checked = state.preferences.hapticsEnabled,
                            onCheckedChange = onHapticsChange,
                            testTag = "haptics_switch"
                        )
                        HorizontalDivider(color = semantic.border, modifier = Modifier.padding(vertical = 12.dp))
                        Text(
                            text = stringResource(R.string.guard_theme_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        val modes = listOf(
                            ThemeMode.SYSTEM to stringResource(R.string.theme_system),
                            ThemeMode.LIGHT to stringResource(R.string.theme_light),
                            ThemeMode.DARK to stringResource(R.string.theme_dark)
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            modes.forEachIndexed { idx, (mode, label) ->
                                SegmentedButton(
                                    selected = state.preferences.themeMode == mode,
                                    onClick = { onThemeModeChange(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = idx,
                                        count = modes.size
                                    ),
                                    modifier = Modifier.testTag("theme_${mode.storageKey}")
                                ) {
                                    Text(label, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            // Device Profile Card
            item {
                Text(
                    text = stringResource(R.string.section_device),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantic.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(bottom = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhoneAndroid,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "${profile.manufacturer} ${profile.model}".trim().ifEmpty { "Android Device" },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        HorizontalDivider(color = semantic.border)
                        ProfileRow(
                            label = stringResource(R.string.device_android_label),
                            value = "${profile.androidRelease} (API ${profile.sdkInt})"
                        )
                        HorizontalDivider(color = semantic.border)
                        ProfileRow(
                            label = stringResource(R.string.device_hardware_label),
                            value = profile.hardware.ifBlank { "Standard" }
                        )
                        HorizontalDivider(color = semantic.border)
                        ProfileRow(
                            label = stringResource(R.string.device_ram_label),
                            value = Formatters.formatBytes(profile.totalRamBytes)
                        )
                        HorizontalDivider(color = semantic.border)
                        ProfileRow(
                            label = stringResource(R.string.device_storage_label),
                            value = Formatters.formatCompactGb(profile.totalStorageBytes)
                        )
                        HorizontalDivider(color = semantic.border)
                        ProfileRow(
                            label = stringResource(R.string.device_cores_label),
                            value = "${profile.cpuCores} Cores"
                        )
                    }
                }
            }
        }
    }

    if (showHideIconDialog) {
        AlertDialog(
            onDismissRequest = { showHideIconDialog = false },
            title = { Text(stringResource(R.string.hide_icon_dialog_title)) },
            text = { Text(stringResource(R.string.hide_icon_dialog_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showHideIconDialog = false
                        onHideIconChange(true)
                    },
                    modifier = Modifier.testTag("confirm_hide_icon_button")
                ) {
                    Text(stringResource(R.string.hide_icon_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showHideIconDialog = false }) {
                    Text(stringResource(R.string.hide_icon_cancel))
                }
            }
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    icon: ImageVector? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(end = 12.dp)
                    .size(20.dp)
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun AccessRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val semantic = SmoothRamThemeTokens.semantic
    val tint = if (granted) semantic.smooth else semantic.moderate
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(11.dp),
            color = tint.copy(alpha = 0.14f),
            modifier = Modifier.size(38.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(50),
            color = if (granted) semantic.smoothContainer else semantic.moderateContainer
        ) {
            Text(
                text = stringResource(if (granted) R.string.access_granted else R.string.access_allow),
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun ScaleBadge(
    label: String,
    value: String,
    isSnappy: Boolean,
    modifier: Modifier = Modifier
) {
    val semantic = SmoothRamThemeTokens.semantic
    val bg = if (isSnappy) semantic.smoothContainer else semantic.moderateContainer
    val fg = if (isSnappy) semantic.smooth else semantic.moderate
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bg,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = JetBrainsMono,
                    fontWeight = FontWeight.Bold
                ),
                color = fg
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label.replace(" Scale", "").replace(" Duration", ""),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ShortcutRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    val semantic = SmoothRamThemeTokens.semantic
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(11.dp),
            color = tint.copy(alpha = 0.14f),
            modifier = Modifier.size(38.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = semantic.textTertiary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun ChecklistRow(
    title: String,
    subtitle: String,
    passed: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val semantic = SmoothRamThemeTokens.semantic
    val tint = if (passed) semantic.smooth else semantic.moderate
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (passed) Icons.Rounded.CheckCircle else Icons.Rounded.Speed,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = semantic.textTertiary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ProfileRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
