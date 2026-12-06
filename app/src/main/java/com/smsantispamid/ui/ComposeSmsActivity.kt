package com.smsantispamid.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.smsantispamid.R
import com.smsantispamid.SmsAntiSpamApp
import com.smsantispamid.databinding.ActivityComposeSmsBinding
import com.smsantispamid.sms.SmsRepository
import kotlinx.coroutines.launch

/**
 * Handles composing & sending SMS messages as well as ACTION_SEND / ACTION_SENDTO
 * intents required for Android Default SMS App compatibility.
 */
class ComposeSmsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityComposeSmsBinding
    private lateinit var repository: SmsRepository

    private val sendPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            attemptSend()
        } else {
            Toast.makeText(this, R.string.permissions_denied_fallback, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityComposeSmsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }

        val app = application as SmsAntiSpamApp
        repository = SmsRepository(this, app.database, app.settingsPreferences)

        // Populate fields if launched via sms: or smsto: intent
        intent?.data?.schemeSpecificPart?.takeIf { it.isNotBlank() }?.let { recipient ->
            binding.etRecipient.setText(recipient.substringBefore('?'))
        }
        intent?.getStringExtra(Intent.EXTRA_TEXT)?.let { body ->
            binding.etMessageBody.setText(body)
        }

        binding.btnSendSms.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS)
                == PackageManager.PERMISSION_GRANTED
            ) {
                attemptSend()
            } else {
                sendPermissionLauncher.launch(Manifest.permission.SEND_SMS)
            }
        }
    }

    private fun attemptSend() {
        val recipient = binding.etRecipient.text?.toString()?.trim().orEmpty()
        val body = binding.etMessageBody.text?.toString()?.trim().orEmpty()

        if (recipient.isEmpty()) {
            Toast.makeText(this, R.string.invalid_recipient, Toast.LENGTH_SHORT).show()
            return
        }
        if (body.isEmpty()) return

        lifecycleScope.launch {
            val result = repository.sendSms(recipient, body)
            if (result.isSuccess) {
                Toast.makeText(this@ComposeSmsActivity, R.string.sms_sent_success, Toast.LENGTH_SHORT).show()
                finish()
            } else {
                val msg = result.exceptionOrNull()?.message ?: "Unknown error"
                Toast.makeText(
                    this@ComposeSmsActivity,
                    getString(R.string.sms_send_failed, msg),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }
}
