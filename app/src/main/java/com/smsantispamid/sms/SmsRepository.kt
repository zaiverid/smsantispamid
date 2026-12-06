package com.smsantispamid.sms

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import android.telephony.SmsManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.smsantispamid.R
import com.smsantispamid.SmsAntiSpamApp
import com.smsantispamid.ai.SpamClassifier
import com.smsantispamid.data.AppDatabase
import com.smsantispamid.data.SettingsPreferences
import com.smsantispamid.masking.DnsResolver
import com.smsantispamid.masking.GeoIpLookup
import com.smsantispamid.masking.MaskingDetector
import com.smsantispamid.masking.UrlExtractor
import com.smsantispamid.model.IpLookupResult
import com.smsantispamid.model.RuleType
import com.smsantispamid.model.SmsMessage
import com.smsantispamid.model.SpamLog
import com.smsantispamid.model.SpamRule
import com.smsantispamid.model.TrackerLog
import com.smsantispamid.model.WhitelistEntry
import com.smsantispamid.model.WhitelistType
import com.smsantispamid.service.SpamNotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Central repository orchestrating:
 * - Incoming SMS filtering pipeline (Whitelist -> Manual Rules -> Masking -> Unknown -> Cached TFLite AI)
 * - System SMS Inbox import/sync when READ_SMS is granted
 * - Outgoing SMS + auto-whitelist
 * - CSV spam log export + JSON rule backup & restore
 */
class SmsRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val prefs: SettingsPreferences
) {
    private val ruleEngine = RuleEngine()
    private val whitelistManager = WhitelistManager(context, db.whitelistDao())
    private val geoIpLookup by lazy { GeoIpLookup(context) }
    private val dnsResolver by lazy { DnsResolver(context, db.ipLookupDao(), geoIpLookup) }
    private val maskingDetector by lazy { MaskingDetector(context) }
    private val notificationHelper by lazy { SpamNotificationHelper(context) }

    private fun getClassifier(): SpamClassifier {
        val app = context.applicationContext as? SmsAntiSpamApp
        return app?.spamClassifier ?: SpamClassifier(context)
    }

    suspend fun processIncomingSms(
        sender: String,
        body: String,
        timestampMs: Long = System.currentTimeMillis(),
        fromDeliverAction: Boolean = false,
        suppressNotifications: Boolean = false
    ): SmsMessage = withContext(Dispatchers.IO) {
        val settings = prefs.getSnapshot()

        val extractedUrls = UrlExtractor.extract(smsId = 0L, body = body)
        val hasUrl = extractedUrls.isNotEmpty()
        val hasShortener = extractedUrls.any { it.isShortener }

        val isWhitelisted = whitelistManager.isSenderWhitelisted(sender) ||
            (extractedUrls.isNotEmpty() && extractedUrls.all { whitelistManager.isDomainWhitelisted(it.domain) })

        val enabledRules = db.ruleDao().getEnabledRules()
        val ruleMatch = ruleEngine.evaluate(sender, body, enabledRules)

        val ipResultsMap = LinkedHashMap<String, IpLookupResult>()
        if (settings.ipTrackerEnabled && extractedUrls.isNotEmpty()) {
            for (url in extractedUrls) {
                val res = dnsResolver.resolveDomain(url.domain, settings.dnsResolverMode)
                if (res != null) {
                    ipResultsMap[url.domain] = res
                }
            }
        }

        val prelimMasking = maskingDetector.analyze(
            smsId = 0L,
            sender = sender,
            body = body,
            urls = extractedUrls,
            ipResults = ipResultsMap
        )

        val recentCount = db.smsDao().countRecentFromSender(
            sender = sender,
            sinceMs = timestampMs - 15 * 60 * 1000L
        )
        val isContact = whitelistManager.isInDeviceContacts(sender)
        val aiResult = getClassifier().classify(
            sender = sender,
            body = body,
            timestampMs = timestampMs,
            recentCountFromSender = recentCount + 1,
            isKnownContact = isContact || isWhitelisted,
            hasUrl = hasUrl,
            hasShortenerUrl = hasShortener,
            hasBankImpersonation = prelimMasking.isMaskingSuspected
        )

        var isSpam = false
        var filterReason = ""

        if (isWhitelisted && !prelimMasking.isMaskingSuspected) {
            isSpam = false
            filterReason = context.getString(R.string.filter_reason_whitelist)
        } else if (ruleMatch.matched && ruleMatch.rule != null) {
            isSpam = true
            filterReason = context.getString(R.string.filter_reason_rule, ruleMatch.rule.pattern)
        } else if (prelimMasking.isMaskingSuspected) {
            isSpam = true
            filterReason = context.getString(R.string.masking_detected)
        } else if (settings.blockAllUnknown && !isContact && !isWhitelisted) {
            isSpam = true
            filterReason = context.getString(R.string.filter_reason_unknown)
        } else if (aiResult.score >= settings.spamThreshold) {
            isSpam = true
            filterReason = context.getString(R.string.filter_reason_ai, aiResult.score)
        }

        val smsId = db.smsDao().insert(
            SmsMessage(
                sender = sender,
                body = body,
                timestamp = timestampMs,
                isSpam = isSpam,
                spamScore = aiResult.score,
                filterReason = filterReason,
                hasMaskingRisk = prelimMasking.isMaskingSuspected,
                maskingScore = prelimMasking.maskingScore,
                isRead = isSpam
            )
        )

        if (extractedUrls.isNotEmpty()) {
            db.urlDao().insertAll(extractedUrls.map { it.copy(smsId = smsId) })
            ipResultsMap.values.forEach { ipRes ->
                val region = listOf(ipRes.city, ipRes.country).filter { it.isNotBlank() }.joinToString(", ")
                db.trackerLogDao().insert(
                    TrackerLog(
                        smsId = smsId,
                        sender = sender,
                        domain = ipRes.domain,
                        ipAddress = ipRes.ipAddress,
                        region = region.ifBlank { ipRes.country },
                        isp = ipRes.isp,
                        status = ipRes.status,
                        lookupMode = ipRes.source
                    )
                )
            }
        }

        if (prelimMasking.isMaskingSuspected || extractedUrls.isNotEmpty()) {
            db.maskingDao().insert(prelimMasking.copy(smsId = smsId))
        }

        if (isSpam) {
            db.spamLogDao().insert(
                SpamLog(
                    smsId = smsId,
                    sender = sender,
                    body = body,
                    spamScore = aiResult.score,
                    reason = filterReason,
                    blockedAt = timestampMs
                )
            )
        } else if (fromDeliverAction && DefaultSmsHelper.isDefaultSmsApp(context)) {
            writeToSystemInbox(sender, body, timestampMs)
        }

        if (!suppressNotifications) {
            if (prelimMasking.isMaskingSuspected) {
                val domain = prelimMasking.primaryDomain ?: "-"
                val regionOrIp = prelimMasking.resolvedRegion
                    ?: prelimMasking.resolvedIp
                    ?: context.getString(R.string.status_suspicious)
                notificationHelper.notifyMaskingDetected(smsId, sender, domain, regionOrIp)
            } else if (isSpam) {
                notificationHelper.notifySpamBlocked(smsId, sender, filterReason, settings.notificationMode)
            } else {
                notificationHelper.notifyNormalSms(smsId, sender, body)
            }
        }

        if (settings.autoDeleteDays > 0) {
            val cutoff = timestampMs - settings.autoDeleteDays * 24L * 60L * 60L * 1000L
            db.spamLogDao().deleteOlderThan(cutoff)
            db.smsDao().deleteOldSpam(cutoff)
        }

        db.smsDao().getById(smsId) ?: SmsMessage(
            id = smsId,
            sender = sender,
            body = body,
            timestamp = timestampMs,
            isSpam = isSpam,
            spamScore = aiResult.score,
            filterReason = filterReason,
            hasMaskingRisk = prelimMasking.isMaskingSuspected,
            maskingScore = prelimMasking.maskingScore
        )
    }

    /**
     * Imports recent messages from the device's system SMS Inbox when READ_SMS permission is granted,
     * deduplicating by (sender, timestamp, body) and scanning them silently.
     */
    suspend fun syncSystemInbox(limit: Int = 50): Int = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return@withContext 0
        }

        val existingKeys = db.smsDao().getAllMessagesOnce()
            .map { Triple(it.sender, it.timestamp, it.body) }
            .toHashSet()

        var importedCount = 0
        try {
            val cursor = context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            )
            cursor?.use { c ->
                val addrIdx = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIdx = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIdx = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
                while (c.moveToNext() && importedCount < limit) {
                    val sender = c.getString(addrIdx)?.takeIf { it.isNotBlank() } ?: continue
                    val body = c.getString(bodyIdx) ?: continue
                    val date = c.getLong(dateIdx)
                    val key = Triple(sender, date, body)
                    if (key !in existingKeys) {
                        processIncomingSms(
                            sender = sender,
                            body = body,
                            timestampMs = date,
                            fromDeliverAction = false,
                            suppressNotifications = true
                        )
                        existingKeys.add(key)
                        importedCount++
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "System SMS inbox sync skipped: ${t.message}")
        }
        importedCount
    }

    suspend fun sendSms(recipient: String, body: String): Result<Unit> = withContext(Dispatchers.IO) {
        return@withContext try {
            val smsManager = context.getSystemService(SmsManager::class.java)
                ?: throw IllegalStateException("SmsManager unavailable")
            val parts = smsManager.divideMessage(body)
            if (parts.size > 1) {
                smsManager.sendMultipartTextMessage(recipient, null, parts, null, null)
            } else {
                smsManager.sendTextMessage(recipient, null, body, null, null)
            }
            db.smsDao().insert(
                SmsMessage(
                    sender = recipient,
                    body = body,
                    timestamp = System.currentTimeMillis(),
                    isSpam = false,
                    spamScore = 0,
                    filterReason = "",
                    isRead = true,
                    isOutgoing = true
                )
            )
            whitelistManager.autoWhitelistNumber(recipient, "Replied")
            if (DefaultSmsHelper.isDefaultSmsApp(context)) {
                writeToSystemSent(recipient, body, System.currentTimeMillis())
            }
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun restoreFromSpam(smsId: Long, whitelistSender: Boolean = false) = withContext(Dispatchers.IO) {
        val msg = db.smsDao().getById(smsId) ?: return@withContext
        db.smsDao().update(msg.copy(isSpam = false, hasMaskingRisk = false, maskingScore = 0, isRead = true))
        db.spamLogDao().markRestoredBySmsId(smsId)
        db.maskingDao().deleteBySmsId(smsId)
        if (whitelistSender) {
            whitelistManager.autoWhitelistNumber(msg.sender, "Marked safe")
        }
    }

    suspend fun markAsSpamAndBlock(smsId: Long, blockSender: Boolean = true) = withContext(Dispatchers.IO) {
        val msg = db.smsDao().getById(smsId) ?: return@withContext
        val reason = context.getString(R.string.report_spam)
        db.smsDao().update(msg.copy(isSpam = true, filterReason = reason))
        db.spamLogDao().insert(
            SpamLog(
                smsId = msg.id,
                sender = msg.sender,
                body = msg.body,
                spamScore = msg.spamScore.coerceAtLeast(85),
                reason = reason
            )
        )
        if (blockSender) {
            db.ruleDao().insert(
                SpamRule(
                    type = RuleType.NUMBER,
                    pattern = msg.sender,
                    note = "Blocked from message"
                )
            )
        }
    }

    suspend fun deletePermanently(smsId: Long) = withContext(Dispatchers.IO) {
        db.smsDao().deleteById(smsId)
        db.spamLogDao().deleteBySmsId(smsId)
        db.urlDao().deleteBySmsId(smsId)
        db.maskingDao().deleteBySmsId(smsId)
    }

    suspend fun clearAllSpamLogs() = withContext(Dispatchers.IO) {
        val activeLogs = db.spamLogDao().getActiveLogsOnce()
        activeLogs.forEach { log ->
            db.spamLogDao().deleteById(log.id)
        }
    }

    suspend fun exportSpamLogsToCsv(): String = withContext(Dispatchers.IO) {
        val logs = db.spamLogDao().getActiveLogsOnce()
        if (logs.isEmpty()) return@withContext ""
        val sb = StringBuilder()
        sb.appendLine("id,sender,spam_score,reason,blocked_at,body")
        for (log in logs) {
            sb.appendLine(
                "${log.id},${csvEscape(log.sender)},${log.spamScore},${csvEscape(log.reason)},${log.blockedAt},${csvEscape(log.body)}"
            )
        }
        sb.toString()
    }

    suspend fun backupRulesToJson(): String = withContext(Dispatchers.IO) {
        val rules = db.ruleDao().getAllOnce()
        val whitelist = db.whitelistDao().getAllOnce()
        val root = JSONObject()
        root.put("app", "SMSANTISPAMID")
        root.put("version", "1.0-beta")
        root.put("exportedAt", System.currentTimeMillis())

        val rulesArr = JSONArray()
        rules.forEach { r ->
            rulesArr.put(
                JSONObject().apply {
                    put("type", r.type.name)
                    put("pattern", r.pattern)
                    put("note", r.note)
                    put("enabled", r.isEnabled)
                }
            )
        }
        root.put("rules", rulesArr)

        val wlArr = JSONArray()
        whitelist.forEach { w ->
            wlArr.put(
                JSONObject().apply {
                    put("type", w.type.name)
                    put("value", w.value)
                    put("label", w.label)
                }
            )
        }
        root.put("whitelist", wlArr)
        root.toString(2)
    }

    suspend fun restoreRulesFromJson(rawJson: String): Result<Pair<Int, Int>> = withContext(Dispatchers.IO) {
        return@withContext try {
            val root = JSONObject(rawJson)
            val existingRules = db.ruleDao().getAllOnce().map { it.type to it.pattern.lowercase() }.toHashSet()
            val existingWl = db.whitelistDao().getAllOnce().map { it.type to it.value.lowercase() }.toHashSet()

            var addedRules = 0
            val rulesArr = root.optJSONArray("rules") ?: JSONArray()
            for (i in 0 until rulesArr.length()) {
                val obj = rulesArr.getJSONObject(i)
                val type = RuleType.valueOf(obj.getString("type"))
                val pattern = obj.getString("pattern").trim()
                if (pattern.isNotEmpty() && (type to pattern.lowercase()) !in existingRules) {
                    db.ruleDao().insert(
                        SpamRule(
                            type = type,
                            pattern = pattern,
                            note = obj.optString("note", ""),
                            isEnabled = obj.optBoolean("enabled", true)
                        )
                    )
                    existingRules.add(type to pattern.lowercase())
                    addedRules++
                }
            }

            var addedWl = 0
            val wlArr = root.optJSONArray("whitelist") ?: JSONArray()
            for (i in 0 until wlArr.length()) {
                val obj = wlArr.getJSONObject(i)
                val type = WhitelistType.valueOf(obj.getString("type"))
                val value = obj.getString("value").trim()
                if (value.isNotEmpty() && (type to value.lowercase()) !in existingWl) {
                    db.whitelistDao().insert(
                        WhitelistEntry(
                            type = type,
                            value = value,
                            label = obj.optString("label", "")
                        )
                    )
                    existingWl.add(type to value.lowercase())
                    addedWl++
                }
            }

            Result.success(addedRules to addedWl)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun csvEscape(raw: String): String {
        val cleaned = raw.replace("\"", "\"\"").replace("\n", " ").replace("\r", " ")
        return "\"$cleaned\""
    }

    private fun writeToSystemInbox(sender: String, body: String, timestampMs: Long) {
        try {
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, sender)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, timestampMs)
                put(Telephony.Sms.READ, 0)
            }
            context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to insert into system SMS inbox: ${t.message}")
        }
    }

    private fun writeToSystemSent(recipient: String, body: String, timestampMs: Long) {
        try {
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, recipient)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, timestampMs)
                put(Telephony.Sms.READ, 1)
            }
            context.contentResolver.insert(Telephony.Sms.Sent.CONTENT_URI, values)
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to insert into system SMS sent box: ${t.message}")
        }
    }

    companion object {
        private const val TAG = "SmsRepository"
        private val OTP_EXTRACT_REGEX = Regex(
            """(?i)(?:otp|kode|code|pin|token|verifikasi|verification)[^0-9]{0,20}(\d{4,8})\b|\b(\d{4,8})\b(?=[^0-9]{0,20}(?:otp|kode|code|rahasi|berlaku|valid))"""
        )

        fun extractSafeOtpCode(body: String): String? {
            val m = OTP_EXTRACT_REGEX.find(body) ?: return null
            return m.groupValues[1].ifBlank { m.groupValues[2] }.takeIf { it.isNotBlank() }
        }
    }
}
