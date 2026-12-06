package com.smsantispamid.ui

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.smsantispamid.R
import com.smsantispamid.SmsAntiSpamApp
import com.smsantispamid.databinding.ActivityDetailMaskingBinding
import com.smsantispamid.masking.DnsResolver
import com.smsantispamid.masking.GeoIpLookup
import com.smsantispamid.masking.MaskingDetector
import com.smsantispamid.masking.UrlExtractor
import com.smsantispamid.model.IpLookupResult
import com.smsantispamid.model.IpStatus
import com.smsantispamid.sms.SmsRepository
import com.smsantispamid.utils.FormatUtils
import kotlinx.coroutines.launch

/**
 * Detailed Anti-SMS-Masking Inspector UI:
 * - Card 1: Sender Information (number/name, timestamp, full body)
 * - Card 2: Extracted URLs with suspicious link warning
 * - Card 3: IP & GeoIP Analysis per URL (Domain -> IP, Region, ISP/ASN, Official/Suspicious/Unknown)
 * - Card 4: Explainable Detection Reasons
 * - Actions: Report Spam, Block Sender, Mark Safe
 */
class DetailMaskingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDetailMaskingBinding
    private lateinit var repository: SmsRepository
    private var smsId: Long = -1L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDetailMaskingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }

        smsId = intent.getLongExtra(EXTRA_SMS_ID, -1L)
        if (smsId <= 0L) {
            finish()
            return
        }

        val app = application as SmsAntiSpamApp
        repository = SmsRepository(this, app.database, app.settingsPreferences)

        loadDetails(app)

        binding.btnReportMasking.setOnClickListener {
            lifecycleScope.launch {
                repository.markAsSpamAndBlock(smsId, blockSender = true)
                Toast.makeText(this@DetailMaskingActivity, R.string.report_recorded, Toast.LENGTH_SHORT).show()
                finish()
            }
        }

        binding.btnBlockSender.setOnClickListener {
            lifecycleScope.launch {
                repository.markAsSpamAndBlock(smsId, blockSender = true)
                Toast.makeText(this@DetailMaskingActivity, R.string.blocked_toast, Toast.LENGTH_SHORT).show()
                finish()
            }
        }

        binding.btnMarkSafe.setOnClickListener {
            lifecycleScope.launch {
                repository.restoreFromSpam(smsId, whitelistSender = true)
                Toast.makeText(this@DetailMaskingActivity, R.string.marked_safe_msg, Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    private fun loadDetails(app: SmsAntiSpamApp) {
        lifecycleScope.launch {
            val sms = app.database.smsDao().getById(smsId) ?: run {
                finish()
                return@launch
            }
            var urls = app.database.urlDao().getBySmsId(smsId)
            if (urls.isEmpty()) {
                urls = UrlExtractor.extract(smsId, sms.body)
            }

            val settings = app.settingsPreferences.getSnapshot()
            val geoIp = GeoIpLookup(this@DetailMaskingActivity)
            val dnsResolver = DnsResolver(this@DetailMaskingActivity, app.database.ipLookupDao(), geoIp)

            val ipResults = LinkedHashMap<String, IpLookupResult>()
            for (u in urls) {
                val cachedOrResolved = app.database.ipLookupDao().getByDomain(u.domain)
                    ?: if (settings.ipTrackerEnabled) {
                        dnsResolver.resolveDomain(u.domain, settings.dnsResolverMode)
                    } else null
                if (cachedOrResolved != null) {
                    ipResults[u.domain] = cachedOrResolved
                }
            }

            val analysis = app.database.maskingDao().getBySmsId(smsId)
                ?: MaskingDetector(this@DetailMaskingActivity).analyze(
                    smsId = smsId,
                    sender = sms.sender,
                    body = sms.body,
                    urls = urls,
                    ipResults = ipResults
                )

            // Header & Card 1: Sender Info
            binding.tvMaskingScore.text = getString(R.string.masking_score_format, analysis.maskingScore)
            binding.tvDetailSender.text = getString(R.string.sender_address_label, sms.sender)
            binding.tvDetailTimestamp.text = getString(
                R.string.timestamp_label,
                FormatUtils.formatDateTime(sms.timestamp)
            )
            binding.tvDetailSmsBody.text = sms.body

            // Card 2: URLs Found
            binding.tvDetailUrls.text = if (urls.isEmpty()) {
                getString(R.string.no_urls_found)
            } else {
                urls.joinToString("\n") { url ->
                    getString(R.string.suspicious_link_warning, url.rawUrl)
                }
            }

            // Card 3: IP & GeoIP Analysis
            if (urls.isEmpty()) {
                binding.tvIpStatusBadge.text = getString(R.string.status_unknown)
                binding.tvIpStatusBadge.setBackgroundColor(ContextCompat.getColor(this@DetailMaskingActivity, R.color.text_muted))
                binding.tvDetailIpBlock.text = getString(R.string.no_urls_found)
            } else {
                val primaryIp = ipResults[urls.first().domain]
                val overallStatus = when {
                    ipResults.values.any { it.status == IpStatus.SUSPICIOUS } -> IpStatus.SUSPICIOUS
                    ipResults.values.any { it.status == IpStatus.OFFICIAL } -> IpStatus.OFFICIAL
                    else -> IpStatus.UNKNOWN
                }
                when (overallStatus) {
                    IpStatus.OFFICIAL -> {
                        binding.tvIpStatusBadge.text = getString(R.string.status_official)
                        binding.tvIpStatusBadge.setBackgroundColor(ContextCompat.getColor(this@DetailMaskingActivity, R.color.safe_green))
                    }
                    IpStatus.SUSPICIOUS -> {
                        binding.tvIpStatusBadge.text = getString(R.string.status_suspicious)
                        binding.tvIpStatusBadge.setBackgroundColor(ContextCompat.getColor(this@DetailMaskingActivity, R.color.masking_orange))
                    }
                    IpStatus.UNKNOWN -> {
                        binding.tvIpStatusBadge.text = getString(R.string.status_unknown)
                        binding.tvIpStatusBadge.setBackgroundColor(ContextCompat.getColor(this@DetailMaskingActivity, R.color.text_muted))
                    }
                }

                if (primaryIp != null) {
                    val regionText = listOf(primaryIp.city, primaryIp.country)
                        .filter { it.isNotBlank() }
                        .joinToString(", ")
                    binding.tvDetailIpBlock.text = buildString {
                        for (u in urls) {
                            val r = ipResults[u.domain]
                            appendLine(getString(R.string.domain_label, u.domain))
                            if (r != null) {
                                val reg = listOf(r.city, r.country).filter { it.isNotBlank() }.joinToString(", ")
                                appendLine(getString(R.string.sender_ip, r.ipAddress))
                                appendLine(getString(R.string.sender_region, reg.ifBlank { r.country }))
                                appendLine(getString(R.string.sender_isp, "${r.isp} (${r.asn})"))
                                appendLine(getString(R.string.lookup_source_label, r.source))
                            } else {
                                appendLine(getString(R.string.ip_lookup_pending))
                            }
                            appendLine()
                        }
                    }.trim()
                } else {
                    binding.tvDetailIpBlock.text = getString(R.string.ip_lookup_pending)
                }
            }

            // Card 4: Explainable Reasons
            binding.tvDetailReasons.text = analysis.reasonsSerialized.ifBlank {
                getString(R.string.status_safe)
            }
        }
    }

    companion object {
        const val EXTRA_SMS_ID = "extra_sms_id"
    }
}
