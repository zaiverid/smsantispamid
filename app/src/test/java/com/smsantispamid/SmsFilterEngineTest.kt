package com.smsantispamid

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.smsantispamid.ai.SpamClassifier
import com.smsantispamid.data.AppDatabase
import com.smsantispamid.data.SettingsPreferences
import com.smsantispamid.masking.GeoIpLookup
import com.smsantispamid.masking.MaskingDetector
import com.smsantispamid.masking.UrlExtractor
import com.smsantispamid.model.IpLookupResult
import com.smsantispamid.model.IpStatus
import com.smsantispamid.model.RuleType
import com.smsantispamid.model.SpamRule
import com.smsantispamid.sms.RuleEngine
import com.smsantispamid.sms.SmsRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SmsFilterEngineTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `app name and all 5 language resources resolve properly`() {
        assertEquals("SMSANTISPAMID", context.getString(R.string.app_name))

        val idCtx = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag("in")) }
        )
        assertEquals("Blokir SMS spam. Tenang tanpa gangguan.", idCtx.getString(R.string.tagline))

        val ruCtx = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag("ru")) }
        )
        assertEquals("Блокируйте спам-СМС. Спокойствие без помех.", ruCtx.getString(R.string.tagline))

        val msCtx = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag("ms")) }
        )
        assertEquals("Sekat SMS spam. Tenang tanpa gangguan.", msCtx.getString(R.string.tagline))

        val arCtx = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag("ar")) }
        )
        assertEquals("الوارد", arCtx.getString(R.string.tab_inbox))
    }

    @Test
    fun `rule engine normalizes local and international prefixes`() {
        val engine = RuleEngine()
        val rules = listOf(
            SpamRule(id = 1, type = RuleType.NUMBER, pattern = "+62811000111"),
            SpamRule(id = 2, type = RuleType.PREFIX, pattern = "+62812*"),
            SpamRule(id = 3, type = RuleType.KEYWORD, pattern = "promo"),
            SpamRule(id = 4, type = RuleType.REGEX, pattern = """^WIN\s+\d+""")
        )

        assertTrue(engine.evaluate("0811000111", "Hello", rules).matched)
        assertTrue(engine.evaluate("081299887766", "Hello", rules).matched)
        assertTrue(engine.evaluate("Unknown", "Special PROMO today!", rules).matched)
        assertTrue(engine.evaluate("999", "WIN 500000 now", rules).matched)
        assertFalse(engine.evaluate("BCA", "Transaksi berhasil Rp 50.000", rules).matched)
    }

    @Test
    fun `url extractor catches raw IPv4 URLs and shorteners while ignoring decimals`() {
        val urls = UrlExtractor.extract(
            smsId = 1L,
            body = "Saldo Rp 50.000 terpotong. Cek http://104.248.144.22/bca atau bit.ly/cek-akun"
        )
        assertEquals(2, urls.size)
        assertEquals("104.248.144.22", urls[0].domain)
        assertTrue(UrlExtractor.isValidIpv4(urls[0].domain))
        assertEquals("bit.ly", urls[1].domain)
        assertTrue(urls[1].isShortener)
    }

    @Test
    fun `offline GeoIP mmdb reader resolves bundled VPS and official bank CIDRs`() {
        val geoIp = GeoIpLookup(context)

        val vpsRecord = geoIp.lookup("104.248.144.22")
        assertEquals("SG", vpsRecord.country)
        assertEquals("Singapore", vpsRecord.city)
        assertEquals(IpStatus.SUSPICIOUS, vpsRecord.status)

        val bcaRecord = geoIp.lookup("203.130.195.10")
        assertEquals("ID", bcaRecord.country)
        assertEquals(IpStatus.OFFICIAL, bcaRecord.status)
    }

    @Test
    fun `masking detector catches raw IP URL punycode and bank spoofing with reasons`() {
        val detector = MaskingDetector(context)
        val urls = UrlExtractor.extract(
            10L,
            "Info BRI: perubahan tarif, verifikasi di http://104.248.144.22/bri dan https://xn--br-dma.xyz/pin"
        )
        val ipResults = mapOf(
            "104.248.144.22" to IpLookupResult(
                domain = "104.248.144.22",
                ipAddress = "104.248.144.22",
                country = "SG",
                city = "Singapore",
                isp = "DigitalOcean LLC (VPS)",
                asn = "AS14061",
                status = IpStatus.SUSPICIOUS,
                source = "Direct IP + GeoLite2 (Offline)"
            )
        )

        val analysis = detector.analyze(
            smsId = 10L,
            sender = "+6285711223344",
            body = "Info BRI: perubahan tarif, verifikasi di http://104.248.144.22/bri dan https://xn--br-dma.xyz/pin",
            urls = urls,
            ipResults = ipResults
        )

        assertTrue(analysis.isMaskingSuspected)
        assertTrue(analysis.maskingScore >= 80)
        assertTrue(analysis.reasonsSerialized.contains("104.248.144.22"))
        assertTrue(analysis.reasonsSerialized.contains("xn--br-dma.xyz"))
    }

    @Test
    fun `otp extractor extracts safe OTP codes and skips normal text`() {
        assertEquals("482910", SmsRepository.extractSafeOtpCode("Kode OTP BCA Anda adalah 482910. Rahasiakan!"))
        assertEquals("7391", SmsRepository.extractSafeOtpCode("Your verification PIN: 7391 expires in 5 min"))
        assertNull(SmsRepository.extractSafeOtpCode("Halo, nanti sore jadi ketemu jam 5?"))
    }

    @Test
    fun `json rules backup and restore round trip works`() = runBlocking {
        val db = AppDatabase.getInstance(context)
        val prefs = SettingsPreferences(context)
        val repo = SmsRepository(context, db, prefs)

        val sampleBackup = """
            {
              "app": "SMSANTISPAMID",
              "rules": [
                {"type": "KEYWORD", "pattern": "pinjol ilegal", "note": "Test restore", "enabled": true}
              ],
              "whitelist": [
                {"type": "DOMAIN", "value": "bankbsi.co.id", "label": "BSI"}
              ]
            }
        """.trimIndent()

        val result = repo.restoreRulesFromJson(sampleBackup)
        assertTrue(result.isSuccess)
        val exported = repo.backupRulesToJson()
        assertTrue(exported.contains("pinjol ilegal"))
        assertTrue(exported.contains("bankbsi.co.id"))
    }

    @Test
    fun `spam classifier scores spam higher than normal contact message`() {
        val classifier = SpamClassifier(context)
        try {
            val spamRes = classifier.classify(
                sender = "+6281299887766",
                body = "SELAMAT! Anda MENANG undian promo Rp 50 juta! Klaim di bit.ly/menang",
                timestampMs = 1700000000000L,
                recentCountFromSender = 3,
                isKnownContact = false,
                hasUrl = true,
                hasShortenerUrl = true,
                hasBankImpersonation = false
            )
            val safeRes = classifier.classify(
                sender = "+628111222333",
                body = "Halo, nanti sore jadi ketemu jam 5?",
                timestampMs = 1700040000000L,
                recentCountFromSender = 1,
                isKnownContact = true,
                hasUrl = false,
                hasShortenerUrl = false,
                hasBankImpersonation = false
            )
            assertTrue("Expected spam score >= 70, was ${spamRes.score}", spamRes.score >= 70)
            assertTrue("Expected safe score < 30, was ${safeRes.score}", safeRes.score < 30)
        } finally {
            classifier.close()
        }
    }
}
