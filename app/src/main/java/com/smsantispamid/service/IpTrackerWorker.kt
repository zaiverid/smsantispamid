package com.smsantispamid.service

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.smsantispamid.data.AppDatabase
import com.smsantispamid.data.SettingsPreferences
import com.smsantispamid.masking.DnsResolver
import com.smsantispamid.masking.GeoIpLookup
import com.smsantispamid.masking.MaskingDetector
import com.smsantispamid.masking.UrlExtractor
import com.smsantispamid.model.IpLookupResult
import com.smsantispamid.model.IpStatus
import com.smsantispamid.model.TrackerLog
import java.util.concurrent.TimeUnit

/**
 * WorkManager PeriodicWorker for Background IP Tracker.
 *
 * Scans stored SMS containing URLs every 6h / 12h / 24h (configurable):
 * - Extracts URLs locally if not yet indexed.
 * - Resolves domain -> IP via encrypted DoH (only domain sent) or offline cache.
 * - Enriches IP using bundled MaxMind GeoLite2-City.mmdb.
 * - Re-evaluates MaskingDetector and notifies if suspicious VPS/foreign hosting IPs are discovered.
 */
class IpTrackerWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val db = AppDatabase.getInstance(applicationContext)
        val prefs = SettingsPreferences(applicationContext)
        val settings = prefs.getSnapshot()

        if (!settings.ipTrackerEnabled) {
            return Result.success()
        }

        return try {
            val geoIp = GeoIpLookup(applicationContext)
            val dnsResolver = DnsResolver(applicationContext, db.ipLookupDao(), geoIp)
            val detector = MaskingDetector(applicationContext)
            val notifier = SpamNotificationHelper(applicationContext)

            val allMessages = db.smsDao().getAllMessagesOnce()
            var suspiciousFindings = 0

            for (msg in allMessages) {
                var urls = db.urlDao().getBySmsId(msg.id)
                if (urls.isEmpty()) {
                    urls = UrlExtractor.extract(msg.id, msg.body)
                    if (urls.isNotEmpty()) {
                        db.urlDao().insertAll(urls)
                    }
                }
                if (urls.isEmpty()) continue

                val ipMap = LinkedHashMap<String, IpLookupResult>()
                for (u in urls) {
                    val res = dnsResolver.resolveDomain(u.domain, settings.dnsResolverMode)
                    if (res != null) {
                        ipMap[u.domain] = res
                        val region = listOf(res.city, res.country)
                            .filter { it.isNotBlank() }
                            .joinToString(", ")
                        db.trackerLogDao().insert(
                            TrackerLog(
                                smsId = msg.id,
                                sender = msg.sender,
                                domain = res.domain,
                                ipAddress = res.ipAddress,
                                region = region.ifBlank { res.country },
                                isp = res.isp,
                                status = res.status,
                                lookupMode = res.source
                            )
                        )
                        if (res.status == IpStatus.SUSPICIOUS) {
                            suspiciousFindings++
                        }
                    }
                }

                val analysis = detector.analyze(
                    smsId = msg.id,
                    sender = msg.sender,
                    body = msg.body,
                    urls = urls,
                    ipResults = ipMap
                )
                db.maskingDao().insert(analysis)
                if (analysis.isMaskingSuspected && !msg.hasMaskingRisk) {
                    db.smsDao().update(
                        msg.copy(
                            hasMaskingRisk = true,
                            maskingScore = analysis.maskingScore
                        )
                    )
                }
            }

            if (suspiciousFindings > 0) {
                notifier.notifyWorkerSuspiciousDomains(suspiciousFindings)
            }
            Result.success()
        } catch (t: Throwable) {
            Log.e(TAG, "IpTrackerWorker failed: ${t.message}", t)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "IpTrackerWorker"
        private const val PERIODIC_WORK_NAME = "smsantispamid_ip_tracker_periodic"
        private const val ONETIME_WORK_NAME = "smsantispamid_ip_tracker_now"

        fun schedulePeriodic(context: Context, intervalHours: Int, enabled: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(PERIODIC_WORK_NAME)
                return
            }
            val safeHours = intervalHours.coerceAtLeast(6).toLong()
            val request = PeriodicWorkRequestBuilder<IpTrackerWorker>(safeHours, TimeUnit.HOURS)
                .build()
            wm.enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun runNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<IpTrackerWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                ONETIME_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
