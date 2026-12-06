package com.smsantispamid.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.smsantispamid.data.SettingsPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Reschedules the Background IP Tracker periodic WorkManager job after device reboot.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val pending = goAsync()
            val appContext = context.applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val settings = SettingsPreferences(appContext).getSnapshot()
                    IpTrackerWorker.schedulePeriodic(
                        context = appContext,
                        intervalHours = settings.scanIntervalHours,
                        enabled = settings.ipTrackerEnabled
                    )
                } finally {
                    pending.finish()
                }
            }
        }
    }
}
