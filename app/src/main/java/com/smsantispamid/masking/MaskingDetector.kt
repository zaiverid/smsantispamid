package com.smsantispamid.masking

import android.content.Context
import com.smsantispamid.R
import com.smsantispamid.model.IpLookupResult
import com.smsantispamid.model.IpStatus
import com.smsantispamid.model.MaskingAnalysis
import com.smsantispamid.model.UrlInfo

/**
 * Enhanced explainable heuristic Anti-SMS-Masking & spoofing detector.
 *
 * Checks:
 * 1. Sender impersonating known bank/e-wallet/institution without official shortcode
 * 2. Brand lookalike / typosquatting domains (e.g. bca-verifikasi.xyz) vs official domains
 * 3. Raw IPv4 URLs (http://104.248.144.22/...)
 * 4. Punycode homograph domains (xn--...)
 * 5. High-risk phishing TLDs (.xyz, .top, .icu, .tk, .ml, .click, .vip)
 * 6. URL shorteners hiding final phishing destination
 * 7. Urgent OTP / PIN / CVV credential harvesting requests
 * 8. Resolved server IP belonging to VPS/cheap hosting via DoH + GeoLite2
 */
class MaskingDetector(private val context: Context) {

    data class BrandProfile(
        val brand: String,
        val aliases: List<String>,
        val officialDomains: List<String>,
        val officialShortcodes: List<String>
    )

    fun analyze(
        smsId: Long,
        sender: String,
        body: String,
        urls: List<UrlInfo>,
        ipResults: Map<String, IpLookupResult>
    ): MaskingAnalysis {
        val reasons = mutableListOf<String>()
        var score = 0

        val lowerSender = sender.lowercase()
        val lowerBody = body.lowercase()

        // 1. Identify claimed brand in sender, body, or URL domain
        val claimedProfile = BRAND_PROFILES.firstOrNull { profile ->
            profile.aliases.any { alias ->
                lowerSender.contains(alias) ||
                    lowerBody.contains(alias) ||
                    urls.any { it.domain.contains(alias) }
            }
        }

        if (claimedProfile != null) {
            val isOfficialSender = claimedProfile.officialShortcodes.any { sc ->
                sender.equals(sc, ignoreCase = true)
            }
            if (!isOfficialSender && (looksLikeRegularPhoneNumber(sender) || lowerSender.contains("info") || lowerSender.contains("sec"))) {
                score += 35
                reasons.add(
                    context.getString(
                        R.string.reason_impersonates_brand,
                        claimedProfile.brand,
                        sender
                    )
                )
            }

            // 2. Check if URLs point away from official brand domain
            val primaryOfficial = claimedProfile.officialDomains.first()
            for (url in urls) {
                val matchesOfficial = claimedProfile.officialDomains.any { official ->
                    url.domain == official || url.domain.endsWith(".$official")
                }
                if (!matchesOfficial) {
                    score += 30
                    reasons.add(
                        context.getString(
                            R.string.reason_unofficial_domain,
                            url.domain,
                            primaryOfficial
                        )
                    )
                    break
                }
            }
        }

        // 3. Raw IPv4 URL check
        val rawIpUrl = urls.firstOrNull { UrlExtractor.isValidIpv4(it.domain) }
        if (rawIpUrl != null) {
            score += 35
            reasons.add(context.getString(R.string.reason_raw_ip_url, rawIpUrl.domain))
        }

        // 4. Punycode homograph domain check
        val punyUrl = urls.firstOrNull { it.domain.contains("xn--") }
        if (punyUrl != null) {
            score += 30
            reasons.add(context.getString(R.string.reason_punycode_homograph, punyUrl.domain))
        }

        // 5. High-risk TLD combined with credential or brand signals
        val highRiskTldUrl = urls.firstOrNull { u ->
            val tld = u.domain.substringAfterLast('.', "")
            tld in HIGH_RISK_TLDS
        }
        val hasCredentialPrompt = OTP_CREDENTIAL_KEYWORDS.any { lowerBody.contains(it) }
        if (highRiskTldUrl != null && (claimedProfile != null || hasCredentialPrompt)) {
            score += 20
            reasons.add(context.getString(R.string.reason_high_risk_tld, highRiskTldUrl.domain))
        }

        // 6. URL shorteners
        val shortenerUrl = urls.firstOrNull { it.isShortener }
        if (shortenerUrl != null) {
            score += 20
            reasons.add(context.getString(R.string.reason_url_shortener, shortenerUrl.domain))
        }

        // 7. Sensitive OTP / PIN / credential harvesting
        if (hasCredentialPrompt && (urls.isNotEmpty() || claimedProfile != null)) {
            score += 25
            reasons.add(context.getString(R.string.reason_requests_otp_pin))
        }

        // 8. Resolved IP + GeoIP risk
        val primaryUrl = urls.firstOrNull()
        val ipInfo = primaryUrl?.let { ipResults[it.domain] }
        if (ipInfo != null && ipInfo.status == IpStatus.SUSPICIOUS) {
            score += 25
            val regionText = listOf(ipInfo.city, ipInfo.country).filter { it.isNotBlank() }.joinToString(", ")
            reasons.add(
                context.getString(
                    R.string.reason_suspicious_vps_ip,
                    ipInfo.ipAddress,
                    regionText.ifBlank { ipInfo.country },
                    ipInfo.isp
                )
            )
        }

        val finalScore = score.coerceIn(0, 100)
        val suspected = finalScore >= MASKING_ALERT_THRESHOLD

        return MaskingAnalysis(
            smsId = smsId,
            sender = sender,
            claimedBrand = claimedProfile?.brand,
            maskingScore = finalScore,
            isMaskingSuspected = suspected,
            reasonsSerialized = reasons.distinct().joinToString("\n"),
            primaryDomain = primaryUrl?.domain,
            resolvedIp = ipInfo?.ipAddress,
            resolvedRegion = ipInfo?.let {
                listOf(it.city, it.country).filter { part -> part.isNotBlank() }.joinToString(", ")
            },
            resolvedIsp = ipInfo?.isp
        )
    }

    private fun looksLikeRegularPhoneNumber(sender: String): Boolean {
        val digits = sender.filter { it.isDigit() }
        return digits.length >= 9 || sender.startsWith("+") || sender.startsWith("08")
    }

    companion object {
        const val MASKING_ALERT_THRESHOLD = 50

        private val HIGH_RISK_TLDS = setOf(
            "xyz", "top", "icu", "tk", "ml", "ga", "cf", "gq", "click", "buzz", "vip", "club"
        )

        private val OTP_CREDENTIAL_KEYWORDS = listOf(
            "otp", "pin", "cvv", "password", "verifikasi", "verify", "blokir", "suspended",
            "kode rahasia", "tarif", "perubahan tarif", "подтвердите", "пин", "код", "sahkan", "الرمز"
        )

        val BRAND_PROFILES = listOf(
            BrandProfile(
                brand = "BCA",
                aliases = listOf("bca", "m-bca", "klikbca", "mybca"),
                officialDomains = listOf("bca.co.id", "klikbca.com"),
                officialShortcodes = listOf("BCA", "69888")
            ),
            BrandProfile(
                brand = "BRI",
                aliases = listOf("bri", "brimo", "bank bri"),
                officialDomains = listOf("bri.co.id"),
                officialShortcodes = listOf("BRI", "BANKBRI", "3300")
            ),
            BrandProfile(
                brand = "MANDIRI",
                aliases = listOf("mandiri", "livin"),
                officialDomains = listOf("bankmandiri.co.id"),
                officialShortcodes = listOf("MANDIRI", "BANKMANDIRI", "3355")
            ),
            BrandProfile(
                brand = "BNI",
                aliases = listOf("bni", "bni46", "wondr"),
                officialDomains = listOf("bni.co.id"),
                officialShortcodes = listOf("BNI", "3346")
            ),
            BrandProfile(
                brand = "BSI",
                aliases = listOf("bsi", "bank syariah", "byond"),
                officialDomains = listOf("bankbsi.co.id"),
                officialShortcodes = listOf("BSI", "BANKBSI")
            ),
            BrandProfile(
                brand = "CIMB",
                aliases = listOf("cimb", "octo"),
                officialDomains = listOf("cimbniaga.co.id", "cimbclicks.com.my"),
                officialShortcodes = listOf("CIMB", "CIMBNIAGA")
            ),
            BrandProfile(
                brand = "OVO",
                aliases = listOf("ovo"),
                officialDomains = listOf("ovo.id"),
                officialShortcodes = listOf("OVO")
            ),
            BrandProfile(
                brand = "DANA",
                aliases = listOf("dana"),
                officialDomains = listOf("dana.id"),
                officialShortcodes = listOf("DANA")
            ),
            BrandProfile(
                brand = "GOPAY",
                aliases = listOf("gopay", "gojek"),
                officialDomains = listOf("gopay.co.id", "gojek.com"),
                officialShortcodes = listOf("GOPAY", "GOJEK")
            ),
            BrandProfile(
                brand = "SHOPEEPAY",
                aliases = listOf("shopeepay", "shopee"),
                officialDomains = listOf("shopee.co.id", "shopeepay.co.id"),
                officialShortcodes = listOf("SHOPEE", "SHOPEEPAY")
            ),
            BrandProfile(
                brand = "DJP",
                aliases = listOf("pajak", "djp", "coretax"),
                officialDomains = listOf("pajak.go.id"),
                officialShortcodes = listOf("DJP", "PAJAK")
            ),
            BrandProfile(
                brand = "MAYBANK",
                aliases = listOf("maybank", "mae"),
                officialDomains = listOf("maybank2u.com.my", "maybank.co.id"),
                officialShortcodes = listOf("MAYBANK", "66628")
            ),
            BrandProfile(
                brand = "SBERBANK",
                aliases = listOf("sber", "sberbank", "сбер", "сбербанк"),
                officialDomains = listOf("sberbank.ru"),
                officialShortcodes = listOf("900", "SBERBANK")
            ),
            BrandProfile(
                brand = "TINKOFF",
                aliases = listOf("tinkoff", "t-bank", "тинькофф", "т-банк"),
                officialDomains = listOf("tinkoff.ru", "tbank.ru"),
                officialShortcodes = listOf("TINKOFF", "TBANK")
            )
        )

        fun isOfficialBankDomain(domain: String): Boolean {
            val clean = domain.lowercase().removePrefix("www.")
            return BRAND_PROFILES.any { profile ->
                profile.officialDomains.any { off ->
                    clean == off || clean.endsWith(".$off")
                }
            }
        }
    }
}
