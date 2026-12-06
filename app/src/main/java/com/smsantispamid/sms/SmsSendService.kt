package com.smsantispamid.sms

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import android.util.Log

/**
 * Required by Android Default SMS App contract to handle quick-reply RESPOND_VIA_MESSAGE
 * requests from the system dialer.
 */
class SmsSendService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == TelephonyManager.ACTION_RESPOND_VIA_MESSAGE) {
            val message = intent.getStringExtra(Intent.EXTRA_TEXT)
            val recipient = intent.data?.schemeSpecificPart
            if (!recipient.isNullOrBlank() && !message.isNullOrBlank()) {
                try {
                    val smsManager = getSystemService(SmsManager::class.java)
                    smsManager?.sendTextMessage(recipient, null, message, null, null)
                } catch (e: Exception) {
                    Log.e("SmsSendService", "Quick reply failed: ${e.message}")
                }
            }
        }
        stopSelf(startId)
        return START_NOT_STICKY
    }
}
