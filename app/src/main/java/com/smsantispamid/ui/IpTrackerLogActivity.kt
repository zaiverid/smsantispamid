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
import com.smsantispamid.databinding.ActivityIpTrackerLogBinding
import com.smsantispamid.service.IpTrackerWorker
import kotlinx.coroutines.launch

class IpTrackerLogActivity : AppCompatActivity() {

    private lateinit var binding: ActivityIpTrackerLogBinding
    private lateinit var adapter: TrackerLogAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityIpTrackerLogBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = TrackerLogAdapter()
        binding.recyclerTrackerLogs.layoutManager = LinearLayoutManager(this)
        binding.recyclerTrackerLogs.adapter = adapter

        val app = application as SmsAntiSpamApp

        binding.btnScanNow.setOnClickListener {
            IpTrackerWorker.runNow(this)
        }

        binding.btnClearTrackerLogs.setOnClickListener {
            lifecycleScope.launch {
                app.database.trackerLogDao().clearAll()
                Toast.makeText(this@IpTrackerLogActivity, R.string.cleared_toast, Toast.LENGTH_SHORT).show()
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.database.trackerLogDao().observeAll().collect { logs ->
                    adapter.submitList(logs)
                    binding.tvEmptyTrackerLog.visibility = if (logs.isEmpty()) View.VISIBLE else View.GONE
                }
            }
        }
    }
}
