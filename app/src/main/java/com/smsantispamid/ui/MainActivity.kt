package com.smsantispamid.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.tabs.TabLayout
import com.smsantispamid.R
import com.smsantispamid.SmsAntiSpamApp
import com.smsantispamid.databinding.ActivityMainBinding
import com.smsantispamid.model.SmsMessage
import com.smsantispamid.sms.DefaultSmsHelper
import com.smsantispamid.sms.SmsRepository
import com.smsantispamid.sms.WhitelistManager
import com.smsantispamid.utils.DummyDataSeeder
import com.smsantispamid.utils.FormatUtils
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var adapter: SmsAdapter
    private lateinit var repository: SmsRepository

    private var currentTab = 0
    private var searchQuery = ""
    private var inboxList: List<SmsMessage> = emptyList()
    private var spamList: List<SmsMessage> = emptyList()
    private var maskingList: List<SmsMessage> = emptyList()

    private val defaultSmsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        updateDefaultSmsBanner()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val app = application as SmsAntiSpamApp
        repository = SmsRepository(this, app.database, app.settingsPreferences)

        lifecycleScope.launch {
            val settings = app.settingsPreferences.getSnapshot()
            if (!settings.onboardingCompleted) {
                startActivity(Intent(this@MainActivity, OnboardingActivity::class.java))
            } else {
                repository.syncSystemInbox(limit = 50)
            }
        }

        setupToolbar()
        setupRecyclerView()
        setupSearchAndRefresh()
        setupTabs(intent.getIntExtra(EXTRA_INITIAL_TAB, 0))
        observeData(app)

        binding.btnSetDefaultSms.setOnClickListener {
            DefaultSmsHelper.createRequestDefaultSmsIntent(this)?.let {
                defaultSmsLauncher.launch(it)
            }
        }

        binding.fabCompose.setOnClickListener {
            startActivity(Intent(this, ComposeSmsActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        updateDefaultSmsBanner()
        refreshStatsSummary()
    }

    private fun updateDefaultSmsBanner() {
        binding.bannerNotDefault.visibility =
            if (DefaultSmsHelper.isDefaultSmsApp(this)) View.GONE else View.VISIBLE
    }

    private fun setupToolbar() {
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_rules -> {
                    startActivity(Intent(this, RulesActivity::class.java))
                    true
                }
                R.id.action_spam_log -> {
                    startActivity(Intent(this, SpamLogActivity::class.java))
                    true
                }
                R.id.action_settings -> {
                    startActivity(Intent(this, SettingsActivity::class.java))
                    true
                }
                R.id.action_load_demo -> {
                    lifecycleScope.launch {
                        val app = application as SmsAntiSpamApp
                        DummyDataSeeder.insertSampleTestMessages(this@MainActivity, app.database)
                        Toast.makeText(this@MainActivity, R.string.demo_data_loaded, Toast.LENGTH_SHORT).show()
                        refreshStatsSummary()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun setupSearchAndRefresh() {
        binding.etSearchSms.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim().orEmpty()
                renderCurrentTab()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.swipeRefresh.setColorSchemeResources(R.color.accent_blue)
        binding.swipeRefresh.setOnRefreshListener {
            lifecycleScope.launch {
                val synced = repository.syncSystemInbox(limit = 50)
                binding.swipeRefresh.isRefreshing = false
                if (synced > 0) {
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.sync_complete, synced),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                refreshStatsSummary()
            }
        }
    }

    private fun setupRecyclerView() {
        val app = application as SmsAntiSpamApp
        val whitelistManager = WhitelistManager(this, app.database.whitelistDao())

        adapter = SmsAdapter(
            onPrimaryAction = { msg ->
                lifecycleScope.launch {
                    if (msg.isSpam) {
                        repository.restoreFromSpam(msg.id, whitelistSender = true)
                        Toast.makeText(this@MainActivity, R.string.restored_toast, Toast.LENGTH_SHORT).show()
                    } else {
                        whitelistManager.autoWhitelistNumber(msg.sender, "Whitelisted")
                        Toast.makeText(this@MainActivity, R.string.whitelist_added, Toast.LENGTH_SHORT).show()
                    }
                    refreshStatsSummary()
                }
            },
            onSecondaryAction = { msg ->
                lifecycleScope.launch {
                    if (msg.isSpam) {
                        repository.deletePermanently(msg.id)
                        Toast.makeText(this@MainActivity, R.string.deleted_toast, Toast.LENGTH_SHORT).show()
                    } else {
                        repository.markAsSpamAndBlock(msg.id, blockSender = true)
                        Toast.makeText(this@MainActivity, R.string.blocked_toast, Toast.LENGTH_SHORT).show()
                    }
                    refreshStatsSummary()
                }
            },
            onViewMaskingDetails = { msg ->
                startActivity(
                    Intent(this, DetailMaskingActivity::class.java).apply {
                        putExtra(DetailMaskingActivity.EXTRA_SMS_ID, msg.id)
                    }
                )
            },
            onCopyOtp = { otpCode ->
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("OTP", otpCode))
                Toast.makeText(this, R.string.otp_copied_toast, Toast.LENGTH_SHORT).show()
            },
            onItemClick = { msg ->
                showMessageDetailDialog(msg)
            }
        )

        binding.recyclerMessages.layoutManager = LinearLayoutManager(this)
        binding.recyclerMessages.adapter = adapter
    }

    private fun showMessageDetailDialog(msg: SmsMessage) {
        val details = buildString {
            appendLine(FormatUtils.formatDateTime(msg.timestamp))
            appendLine()
            appendLine(msg.body)
            if (msg.filterReason.isNotBlank()) {
                appendLine()
                appendLine(msg.filterReason)
                append(getString(R.string.spam_score_format, msg.spamScore))
            }
        }
        val builder = AlertDialog.Builder(this)
            .setTitle(msg.sender)
            .setMessage(details)
            .setNegativeButton(R.string.cancel, null)

        if (msg.hasMaskingRisk) {
            builder.setPositiveButton(R.string.view_details) { _, _ ->
                startActivity(
                    Intent(this, DetailMaskingActivity::class.java).apply {
                        putExtra(DetailMaskingActivity.EXTRA_SMS_ID, msg.id)
                    }
                )
            }
        }
        builder.show()
    }

    private fun setupTabs(initialTab: Int) {
        currentTab = initialTab.coerceIn(0, 2)
        binding.tabLayout.getTabAt(currentTab)?.select()

        binding.tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                currentTab = tab.position
                renderCurrentTab()
            }

            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })
    }

    private fun observeData(app: SmsAntiSpamApp) {
        val smsDao = app.database.smsDao()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    smsDao.observeInboxMessages(),
                    smsDao.observeSpamMessages(),
                    smsDao.observeMaskingMessages()
                ) { inbox, spam, masking ->
                    Triple(inbox, spam, masking)
                }.collect { (inbox, spam, masking) ->
                    inboxList = inbox
                    spamList = spam
                    maskingList = masking
                    renderCurrentTab()
                    refreshStatsSummary()
                }
            }
        }
    }

    private fun renderCurrentTab() {
        val baseList = when (currentTab) {
            0 -> inboxList
            1 -> spamList
            else -> maskingList
        }
        val filtered = if (searchQuery.isBlank()) {
            baseList
        } else {
            val q = searchQuery.lowercase()
            baseList.filter {
                it.sender.lowercase().contains(q) || it.body.lowercase().contains(q)
            }
        }
        adapter.submitList(filtered)

        if (filtered.isEmpty()) {
            binding.tvEmptyState.visibility = View.VISIBLE
            binding.tvEmptyState.text = when (currentTab) {
                0 -> getString(R.string.empty_inbox)
                1 -> getString(R.string.empty_spam)
                else -> getString(R.string.empty_masking)
            }
        } else {
            binding.tvEmptyState.visibility = View.GONE
        }
    }

    private fun refreshStatsSummary() {
        val app = application as SmsAntiSpamApp
        val now = System.currentTimeMillis()
        val dayMs = 24L * 60L * 60L * 1000L
        lifecycleScope.launch {
            val todayCount = app.database.spamLogDao().countBlockedSince(now - dayMs)
            val weekCount = app.database.spamLogDao().countBlockedSince(now - 7 * dayMs)
            val monthCount = app.database.spamLogDao().countBlockedSince(now - 30 * dayMs)
            binding.tvStatsSummary.text = getString(
                R.string.stats_summary_format,
                todayCount,
                weekCount,
                monthCount
            )
        }
    }

    companion object {
        const val EXTRA_INITIAL_TAB = "extra_initial_tab"
    }
}
