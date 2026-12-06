package com.smsantispamid

import android.app.Application
import com.smsantispamid.ai.SpamClassifier
import com.smsantispamid.data.AppDatabase
import com.smsantispamid.data.SettingsPreferences
import com.smsantispamid.service.IpTrackerWorker
import com.smsantispamid.utils.DummyDataSeeder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SmsAntiSpamApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val settingsPreferences: SettingsPreferences by lazy { SettingsPreferences(this) }
    val spamClassifier: SpamClassifier by lazy { SpamClassifier(this) }

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            DummyDataSeeder.seedDefaultsIfEmpty(this@SmsAntiSpamApp, database)
            val settings = settingsPreferences.getSnapshot()
            IpTrackerWorker.schedulePeriodic(
                context = this@SmsAntiSpamApp,
                intervalHours = settings.scanIntervalHours,
                enabled = settings.ipTrackerEnabled
            )
        }
    }
}
