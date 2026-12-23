package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Automatically resumes the background RAM Guard service after phone reboot or app update
 * whenever the user has enabled the background guard.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = PreferencesRepository(context.applicationContext).getSnapshot()
                if (prefs.serviceEnabled) {
                    RamGuardService.start(context.applicationContext)
                }
            } catch (_: Exception) {
                // Avoid crash if OEM restricts background start on cold boot
            } finally {
                pendingResult.finish()
            }
        }
    }
}
