package com.smsantispamid.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.smsantispamid.R
import com.smsantispamid.SmsAntiSpamApp
import com.smsantispamid.data.DnsResolverMode
import com.smsantispamid.data.SpamNotificationMode
import com.smsantispamid.databinding.ActivitySettingsBinding
import com.smsantispamid.service.IpTrackerWorker
import com.smsantispamid.sms.SmsRepository
import kotlinx.coroutines.launch
import java.io.File

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var repository: SmsRepository
    private var isInitializing = true

    private val restoreRulesLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val content = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (content.isNullOrBlank()) {
                Toast.makeText(this@SettingsActivity, R.string.restore_rules_failed, Toast.LENGTH_SHORT).show()
                return@launch
            }
            val result = repository.restoreRulesFromJson(content)
            result.onSuccess { (rulesAdded, wlAdded) ->
                Toast.makeText(
                    this@SettingsActivity,
                    getString(R.string.restore_rules_success, rulesAdded, wlAdded),
                    Toast.LENGTH_LONG
                ).show()
            }.onFailure {
                Toast.makeText(this@SettingsActivity, R.string.restore_rules_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }

        val app = application as SmsAntiSpamApp
        repository = SmsRepository(this, app.database, app.settingsPreferences)

        setupSpinners()
        loadCurrentSettings(app)

        binding.btnViewIpTrackerLog.setOnClickListener {
            startActivity(Intent(this, IpTrackerLogActivity::class.java))
        }

        binding.btnLanguage.setOnClickListener {
            startActivity(Intent(this, LanguageActivity::class.java))
        }

        binding.btnSetupGuide.setOnClickListener {
            startActivity(Intent(this, OnboardingActivity::class.java))
        }

        binding.btnExportCsv.setOnClickListener {
            lifecycleScope.launch {
                val csv = repository.exportSpamLogsToCsv()
                if (csv.isBlank()) {
                    Toast.makeText(this@SettingsActivity, R.string.export_empty, Toast.LENGTH_SHORT).show()
                } else {
                    shareExportFile("smsantispamid_spam_log.csv", "text/csv", csv)
                }
            }
        }

        binding.btnBackupRules.setOnClickListener {
            lifecycleScope.launch {
                val json = repository.backupRulesToJson()
                shareExportFile("smsantispamid_rules_backup.json", "application/json", json)
            }
        }

        binding.btnRestoreRules.setOnClickListener {
            restoreRulesLauncher.launch(arrayOf("application/json", "text/plain"))
        }
    }

    private fun setupSpinners() {
        val retentionLabels = listOf(
            getString(R.string.auto_delete_7),
            getString(R.string.auto_delete_30),
            getString(R.string.auto_delete_90),
            getString(R.string.auto_delete_never)
        )
        binding.spinnerAutoDelete.adapter =
            ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, retentionLabels)

        val notifLabels = listOf(
            getString(R.string.notif_off),
            getString(R.string.notif_silent),
            getString(R.string.notif_normal)
        )
        binding.spinnerNotifMode.adapter =
            ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, notifLabels)

        val intervalLabels = listOf(
            getString(R.string.interval_6h),
            getString(R.string.interval_12h),
            getString(R.string.interval_24h)
        )
        binding.spinnerScanInterval.adapter =
            ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, intervalLabels)

        val dnsLabels = listOf(
            getString(R.string.dns_cloudflare),
            getString(R.string.dns_google),
            getString(R.string.dns_offline)
        )
        binding.spinnerDnsResolver.adapter =
            ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, dnsLabels)
    }

    private fun loadCurrentSettings(app: SmsAntiSpamApp) {
        lifecycleScope.launch {
            val s = app.settingsPreferences.getSnapshot()
            isInitializing = true

            binding.sliderThreshold.value = s.spamThreshold.toFloat()
            binding.tvThresholdValue.text = getString(R.string.threshold_value_format, s.spamThreshold)

            binding.spinnerAutoDelete.setSelection(
                when (s.autoDeleteDays) {
                    7 -> 0
                    30 -> 1
                    90 -> 2
                    else -> 3
                }
            )
            binding.spinnerNotifMode.setSelection(
                when (s.notificationMode) {
                    SpamNotificationMode.OFF -> 0
                    SpamNotificationMode.SILENT -> 1
                    SpamNotificationMode.NORMAL -> 2
                }
            )
            binding.switchIpTracker.isChecked = s.ipTrackerEnabled
            binding.spinnerScanInterval.setSelection(
                when (s.scanIntervalHours) {
                    6 -> 0
                    12 -> 1
                    else -> 2
                }
            )
            binding.spinnerDnsResolver.setSelection(
                when (s.dnsResolverMode) {
                    DnsResolverMode.CLOUDFLARE -> 0
                    DnsResolverMode.GOOGLE -> 1
                    DnsResolverMode.OFFLINE -> 2
                }
            )

            isInitializing = false
            attachListeners(app)
        }
    }

    private fun attachListeners(app: SmsAntiSpamApp) {
        binding.sliderThreshold.addOnChangeListener { _, value, fromUser ->
            val intVal = value.toInt()
            binding.tvThresholdValue.text = getString(R.string.threshold_value_format, intVal)
            if (fromUser) {
                lifecycleScope.launch { app.settingsPreferences.setSpamThreshold(intVal) }
            }
        }

        binding.spinnerAutoDelete.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                if (isInitializing) return
                val days = when (pos) {
                    0 -> 7
                    1 -> 30
                    2 -> 90
                    else -> 0
                }
                lifecycleScope.launch { app.settingsPreferences.setAutoDeleteDays(days) }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        binding.spinnerNotifMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                if (isInitializing) return
                val mode = when (pos) {
                    0 -> SpamNotificationMode.OFF
                    1 -> SpamNotificationMode.SILENT
                    else -> SpamNotificationMode.NORMAL
                }
                lifecycleScope.launch { app.settingsPreferences.setNotificationMode(mode) }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        binding.switchIpTracker.setOnCheckedChangeListener { _, isChecked ->
            if (isInitializing) return@setOnCheckedChangeListener
            lifecycleScope.launch {
                app.settingsPreferences.setIpTrackerEnabled(isChecked)
                val interval = app.settingsPreferences.getSnapshot().scanIntervalHours
                IpTrackerWorker.schedulePeriodic(this@SettingsActivity, interval, isChecked)
            }
        }

        binding.spinnerScanInterval.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                if (isInitializing) return
                val hours = when (pos) {
                    0 -> 6
                    1 -> 12
                    else -> 24
                }
                lifecycleScope.launch {
                    app.settingsPreferences.setScanIntervalHours(hours)
                    val enabled = app.settingsPreferences.getSnapshot().ipTrackerEnabled
                    IpTrackerWorker.schedulePeriodic(this@SettingsActivity, hours, enabled)
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        binding.spinnerDnsResolver.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                if (isInitializing) return
                val mode = when (pos) {
                    0 -> DnsResolverMode.CLOUDFLARE
                    1 -> DnsResolverMode.GOOGLE
                    else -> DnsResolverMode.OFFLINE
                }
                lifecycleScope.launch { app.settingsPreferences.setDnsResolverMode(mode) }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun shareExportFile(filename: String, mimeType: String, content: String) {
        try {
            val exportDir = File(cacheDir, "exports").apply { mkdirs() }
            val outFile = File(exportDir, filename)
            outFile.writeText(content)
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", outFile)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Toast.makeText(this, R.string.export_success, Toast.LENGTH_SHORT).show()
            startActivity(Intent.createChooser(shareIntent, filename))
        } catch (t: Throwable) {
            Toast.makeText(this, t.message ?: "Export error", Toast.LENGTH_SHORT).show()
        }
    }
}
