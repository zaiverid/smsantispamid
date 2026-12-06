package com.smsantispamid.utils

import android.content.Context
import com.smsantispamid.R
import com.smsantispamid.data.AppDatabase
import com.smsantispamid.model.IpLookupResult
import com.smsantispamid.model.IpStatus
import com.smsantispamid.model.MaskingAnalysis
import com.smsantispamid.model.RuleType
import com.smsantispamid.model.SmsMessage
import com.smsantispamid.model.SpamLog
import com.smsantispamid.model.SpamRule
import com.smsantispamid.model.TrackerLog
import com.smsantispamid.model.UrlInfo
import com.smsantispamid.model.WhitelistEntry
import com.smsantispamid.model.WhitelistType

/**
 * Seeds default localized blocking rules, official bank domains, and optional dummy test data
 * so reviewers/users can immediately test Inbox, Spam Log, and Anti-Masking Detail UI offline.
 */
object DummyDataSeeder {

    suspend fun seedDefaultsIfEmpty(context: Context, db: AppDatabase) {
        if (db.ruleDao().count() == 0) {
            val defaultKeywords = listOf(
                context.getString(R.string.default_rule_promo),
                context.getString(R.string.default_rule_lottery),
                context.getString(R.string.default_rule_win),
                context.getString(R.string.default_rule_fake_otp)
            )
            defaultKeywords.distinct().forEach { keyword ->
                db.ruleDao().insert(
                    SpamRule(
                        type = RuleType.KEYWORD,
                        pattern = keyword,
                        note = "Default rule"
                    )
                )
            }
        }

        if (db.whitelistDao().count() == 0) {
            val officialBankDomains = listOf(
                "bca.co.id" to "Bank Central Asia (BCA)",
                "bri.co.id" to "Bank Rakyat Indonesia (BRI)",
                "bankmandiri.co.id" to "Bank Mandiri",
                "bni.co.id" to "Bank Negara Indonesia (BNI)",
                "ovo.id" to "OVO",
                "dana.id" to "DANA"
            )
            officialBankDomains.forEach { (domain, label) ->
                db.whitelistDao().insert(
                    WhitelistEntry(
                        value = domain,
                        type = WhitelistType.DOMAIN,
                        label = label,
                        isAutoAdded = true
                    )
                )
            }
        }
    }

    suspend fun insertSampleTestMessages(context: Context, db: AppDatabase) {
        val now = System.currentTimeMillis()

        // 1. Safe normal message (Official BCA alert)
        db.smsDao().insert(
            SmsMessage(
                sender = "BCA",
                body = "Info BCA: Transaksi QRIS Rp 45.000 berhasil pada merchant resmi. Info lengkap: https://www.bca.co.id",
                timestamp = now - 3_600_000L,
                isSpam = false,
                spamScore = 8,
                filterReason = context.getString(R.string.filter_reason_whitelist),
                hasMaskingRisk = false,
                maskingScore = 0,
                isRead = true
            )
        )

        // 2. Blocked Spam message (Promo / Undian)
        val spamId = db.smsDao().insert(
            SmsMessage(
                sender = "+6281299887766",
                body = "SELAMAT! Nomor Anda MENANG undian promo berhadiah Rp 50 Juta! Klaim segera di http://hadiah-resmi88.xyz",
                timestamp = now - 1_800_000L,
                isSpam = true,
                spamScore = 94,
                filterReason = context.getString(R.string.filter_reason_ai, 94),
                hasMaskingRisk = false,
                maskingScore = 30
            )
        )
        db.spamLogDao().insert(
            SpamLog(
                smsId = spamId,
                sender = "+6281299887766",
                body = "SELAMAT! Nomor Anda MENANG undian promo berhadiah Rp 50 Juta! Klaim segera di http://hadiah-resmi88.xyz",
                spamScore = 94,
                reason = context.getString(R.string.filter_reason_ai, 94),
                blockedAt = now - 1_800_000L
            )
        )

        // 3. SMS Masking / Bank Spoofing sample with extracted URL + offline GeoIP match
        val maskingDomain = "bca-verifikasi-akun.xyz"
        val maskingUrl = "https://$maskingDomain/otp"
        val maskingSmsId = db.smsDao().insert(
            SmsMessage(
                sender = "+6285711223344",
                body = "[BCA SECURITY] Akun m-BCA Anda terdeteksi login mencurigakan. Segera verifikasi OTP/PIN Anda di $maskingUrl agar tidak terblokir.",
                timestamp = now - 600_000L,
                isSpam = true,
                spamScore = 92,
                filterReason = context.getString(R.string.masking_detected),
                hasMaskingRisk = true,
                maskingScore = 95
            )
        )
        db.spamLogDao().insert(
            SpamLog(
                smsId = maskingSmsId,
                sender = "+6285711223344",
                body = "[BCA SECURITY] Akun m-BCA Anda terdeteksi login mencurigakan. Segera verifikasi OTP/PIN Anda di $maskingUrl agar tidak terblokir.",
                spamScore = 92,
                reason = context.getString(R.string.masking_detected),
                blockedAt = now - 600_000L
            )
        )
        db.urlDao().insertAll(
            listOf(
                UrlInfo(
                    smsId = maskingSmsId,
                    rawUrl = maskingUrl,
                    domain = maskingDomain,
                    isShortener = false
                )
            )
        )
        db.ipLookupDao().insert(
            IpLookupResult(
                domain = maskingDomain,
                ipAddress = "104.248.144.22",
                country = "SG",
                city = "Singapore",
                isp = "DigitalOcean LLC (VPS)",
                asn = "AS14061",
                status = IpStatus.SUSPICIOUS,
                source = "GeoLite2-City.mmdb (Offline)"
            )
        )
        val reasons = listOf(
            context.getString(R.string.reason_impersonates_brand, "BCA", "+6285711223344"),
            context.getString(R.string.reason_unofficial_domain, maskingDomain, "bca.co.id"),
            context.getString(R.string.reason_requests_otp_pin),
            context.getString(R.string.reason_suspicious_vps_ip, "104.248.144.22", "Singapore, SG", "DigitalOcean LLC (VPS)")
        )
        db.maskingDao().insert(
            MaskingAnalysis(
                smsId = maskingSmsId,
                sender = "+6285711223344",
                claimedBrand = "BCA",
                maskingScore = 95,
                isMaskingSuspected = true,
                reasonsSerialized = reasons.joinToString("\n"),
                primaryDomain = maskingDomain,
                resolvedIp = "104.248.144.22",
                resolvedRegion = "Singapore, SG",
                resolvedIsp = "DigitalOcean LLC (VPS)"
            )
        )
        db.trackerLogDao().insert(
            TrackerLog(
                smsId = maskingSmsId,
                sender = "+6285711223344",
                domain = maskingDomain,
                ipAddress = "104.248.144.22",
                region = "Singapore, SG",
                isp = "DigitalOcean LLC (VPS)",
                status = IpStatus.SUSPICIOUS,
                lookupMode = "GeoLite2-City.mmdb (Offline)"
            )
        )
    }
}
