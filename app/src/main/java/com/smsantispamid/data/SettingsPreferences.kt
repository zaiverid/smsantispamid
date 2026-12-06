package com.smsantispamid.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "smsantispamid_prefs")

enum class SpamNotificationMode {
    OFF,
    SILENT,
    NORMAL
}

enum class DnsResolverMode {
    CLOUDFLARE,
    GOOGLE,
    OFFLINE
}

data class AppSettings(
    val onboardingCompleted: Boolean = false,
    val spamThreshold: Int = 70,
    val autoDeleteDays: Int = 30,
    val notificationMode: SpamNotificationMode = SpamNotificationMode.SILENT,
    val blockAllUnknown: Boolean = false,
    val ipTrackerEnabled: Boolean = true,
    val scanIntervalHours: Int = 6,
    val dnsResolverMode: DnsResolverMode = DnsResolverMode.CLOUDFLARE,
    val languageTag: String = ""
)

class SettingsPreferences(private val context: Context) {

    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val SPAM_THRESHOLD = intPreferencesKey("spam_threshold")
        val AUTO_DELETE_DAYS = intPreferencesKey("auto_delete_days")
        val NOTIFICATION_MODE = stringPreferencesKey("notification_mode")
        val BLOCK_ALL_UNKNOWN = booleanPreferencesKey("block_all_unknown")
        val IP_TRACKER_ENABLED = booleanPreferencesKey("ip_tracker_enabled")
        val SCAN_INTERVAL_HOURS = intPreferencesKey("scan_interval_hours")
        val DNS_RESOLVER_MODE = stringPreferencesKey("dns_resolver_mode")
        val LANGUAGE_TAG = stringPreferencesKey("language_tag")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            spamThreshold = prefs[Keys.SPAM_THRESHOLD] ?: 70,
            autoDeleteDays = prefs[Keys.AUTO_DELETE_DAYS] ?: 30,
            notificationMode = prefs[Keys.NOTIFICATION_MODE]?.let {
                runCatching { SpamNotificationMode.valueOf(it) }.getOrNull()
            } ?: SpamNotificationMode.SILENT,
            blockAllUnknown = prefs[Keys.BLOCK_ALL_UNKNOWN] ?: false,
            ipTrackerEnabled = prefs[Keys.IP_TRACKER_ENABLED] ?: true,
            scanIntervalHours = prefs[Keys.SCAN_INTERVAL_HOURS] ?: 6,
            dnsResolverMode = prefs[Keys.DNS_RESOLVER_MODE]?.let {
                runCatching { DnsResolverMode.valueOf(it) }.getOrNull()
            } ?: DnsResolverMode.CLOUDFLARE,
            languageTag = prefs[Keys.LANGUAGE_TAG] ?: ""
        )
    }

    suspend fun getSnapshot(): AppSettings = settingsFlow.first()

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setSpamThreshold(threshold: Int) {
        context.dataStore.edit { it[Keys.SPAM_THRESHOLD] = threshold.coerceIn(0, 100) }
    }

    suspend fun setAutoDeleteDays(days: Int) {
        context.dataStore.edit { it[Keys.AUTO_DELETE_DAYS] = days }
    }

    suspend fun setNotificationMode(mode: SpamNotificationMode) {
        context.dataStore.edit { it[Keys.NOTIFICATION_MODE] = mode.name }
    }

    suspend fun setBlockAllUnknown(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BLOCK_ALL_UNKNOWN] = enabled }
    }

    suspend fun setIpTrackerEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.IP_TRACKER_ENABLED] = enabled }
    }

    suspend fun setScanIntervalHours(hours: Int) {
        context.dataStore.edit { it[Keys.SCAN_INTERVAL_HOURS] = hours }
    }

    suspend fun setDnsResolverMode(mode: DnsResolverMode) {
        context.dataStore.edit { it[Keys.DNS_RESOLVER_MODE] = mode.name }
    }

    suspend fun setLanguageTag(tag: String) {
        context.dataStore.edit { it[Keys.LANGUAGE_TAG] = tag }
    }
}
