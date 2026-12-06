package com.smsantispamid.ui

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.smsantispamid.R
import com.smsantispamid.SmsAntiSpamApp
import com.smsantispamid.databinding.ActivitySpamLogBinding
import com.smsantispamid.sms.SmsRepository
import kotlinx.coroutines.launch

class SpamLogActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySpamLogBinding
    private lateinit var adapter: SpamLogAdapter
    private lateinit var repository: SmsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySpamLogBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }

        val app = application as SmsAntiSpamApp
        repository = SmsRepository(this, app.database, app.settingsPreferences)

        adapter = SpamLogAdapter(
            onRestore = { log ->
                lifecycleScope.launch {
                    repository.restoreFromSpam(log.smsId, whitelistSender = true)
                    Toast.makeText(this@SpamLogActivity, R.string.restored_toast, Toast.LENGTH_SHORT).show()
                    refreshStats(app)
                }
            },
            onDeletePermanently = { log ->
                lifecycleScope.launch {
                    repository.deletePermanently(log.smsId)
                    app.database.spamLogDao().deleteById(log.id)
                    Toast.makeText(this@SpamLogActivity, R.string.deleted_toast, Toast.LENGTH_SHORT).show()
                    refreshStats(app)
                }
            }
        )

        binding.recyclerSpamLog.layoutManager = LinearLayoutManager(this)
        binding.recyclerSpamLog.adapter = adapter

        binding.btnClearAllLogs.setOnClickListener {
            lifecycleScope.launch {
                repository.clearAllSpamLogs()
                Toast.makeText(this@SpamLogActivity, R.string.cleared_toast, Toast.LENGTH_SHORT).show()
                refreshStats(app)
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.database.spamLogDao().observeActiveLogs().collect { logs ->
                    adapter.submitList(logs)
                    binding.tvEmptySpamLog.visibility = if (logs.isEmpty()) View.VISIBLE else View.GONE
                    refreshStats(app)
                }
            }
        }
    }

    private fun refreshStats(app: SmsAntiSpamApp) {
        val now = System.currentTimeMillis()
        val dayMs = 24L * 60L * 60L * 1000L
        lifecycleScope.launch {
            val today = app.database.spamLogDao().countBlockedSince(now - dayMs)
            val week = app.database.spamLogDao().countBlockedSince(now - 7 * dayMs)
            val month = app.database.spamLogDao().countBlockedSince(now - 30 * dayMs)
            binding.tvLogStats.text = getString(R.string.stats_summary_format, today, week, month)
        }
    }
}
