package com.smsantispamid.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.smsantispamid.R
import com.smsantispamid.SmsAntiSpamApp
import com.smsantispamid.databinding.ActivityOnboardingBinding
import com.smsantispamid.service.IpTrackerWorker
import com.smsantispamid.sms.DefaultSmsHelper
import kotlinx.coroutines.launch

/**
 * Transparent onboarding flow:
 * 1. Guide user to set SMSANTISPAMID as Default SMS App via RoleManager.
 * 2. Request runtime SMS, Contacts (optional), and Notification permissions.
 * 3. Transparent opt-in toggle for Background IP Tracker (privacy explanation included).
 */
class OnboardingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOnboardingBinding

    private val defaultSmsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshStatusViews()
    }

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val smsGranted = results[Manifest.permission.RECEIVE_SMS] == true ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
        if (!smsGranted) {
            Toast.makeText(this, R.string.permissions_denied_fallback, Toast.LENGTH_LONG).show()
        }
        refreshStatusViews()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOnboardingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnChangeLanguage.setOnClickListener {
            startActivity(Intent(this, LanguageActivity::class.java))
        }

        binding.btnSetDefaultSms.setOnClickListener {
            DefaultSmsHelper.createRequestDefaultSmsIntent(this)?.let {
                defaultSmsLauncher.launch(it)
            }
        }

        binding.btnGrantPermissions.setOnClickListener {
            val perms = mutableListOf(
                Manifest.permission.READ_SMS,
                Manifest.permission.RECEIVE_SMS,
                Manifest.permission.SEND_SMS,
                Manifest.permission.READ_CONTACTS
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                perms.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            permissionsLauncher.launch(perms.toTypedArray())
        }

        binding.btnContinue.setOnClickListener { finishOnboarding() }
        binding.btnSkipFallback.setOnClickListener { finishOnboarding() }
    }

    override fun onResume() {
        super.onResume()
        refreshStatusViews()
    }

    private fun refreshStatusViews() {
        val isDefault = DefaultSmsHelper.isDefaultSmsApp(this)
        if (isDefault) {
            binding.tvDefaultSmsStatus.visibility = View.VISIBLE
            binding.tvDefaultSmsStatus.text = getString(R.string.default_sms_active)
        } else {
            binding.tvDefaultSmsStatus.visibility = View.GONE
        }

        val hasSmsPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.RECEIVE_SMS) ==
            PackageManager.PERMISSION_GRANTED
        binding.tvPermissionStatus.text = if (hasSmsPerm) {
            getString(R.string.permissions_granted)
        } else {
            getString(R.string.permissions_denied_fallback)
        }
    }

    private fun finishOnboarding() {
        val app = application as SmsAntiSpamApp
        val ipTrackerOptIn = binding.switchIpTrackerOnboarding.isChecked
        lifecycleScope.launch {
            app.settingsPreferences.setIpTrackerEnabled(ipTrackerOptIn)
            app.settingsPreferences.setOnboardingCompleted(true)
            val settings = app.settingsPreferences.getSnapshot()
            IpTrackerWorker.schedulePeriodic(
                context = this@OnboardingActivity,
                intervalHours = settings.scanIntervalHours,
                enabled = ipTrackerOptIn
            )
            finish()
        }
    }
}
