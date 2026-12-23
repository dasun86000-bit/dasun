package com.example.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Safely toggles visibility of the optional .LauncherAlias home screen entry.
 * MainActivity remains exported so notifications and the Quick Settings tile
 * can always reopen SmoothRAM even when the home screen icon is hidden.
 */
object LauncherIconHelper {
    private const val LAUNCHER_ALIAS_CLASS = "com.example.LauncherAlias"

    fun isLauncherIconVisible(context: Context): Boolean {
        val component = ComponentName(context.packageName, LAUNCHER_ALIAS_CLASS)
        val state = context.packageManager.getComponentEnabledSetting(component)
        return state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT ||
            state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    }

    fun setLauncherIconVisible(context: Context, visible: Boolean) {
        val component = ComponentName(context.packageName, LAUNCHER_ALIAS_CLASS)
        val targetState = if (visible) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        context.packageManager.setComponentEnabledSetting(
            component,
            targetState,
            PackageManager.DONT_KILL_APP
        )
    }
}
