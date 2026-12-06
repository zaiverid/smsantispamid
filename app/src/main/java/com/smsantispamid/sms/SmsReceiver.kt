package com.smsantispamid.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.smsantispamid.data.AppDatabase
import com.smsantispamid.data.SettingsPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Core BroadcastReceiver for incoming SMS messages.
 *
 * CRITICAL BEHAVIOR:
 * - When SMSANTISPAMID is set as Default SMS App, Android delivers SMS exclusively via
 *   Telephony.Sms.Intents.SMS_DELIVER_ACTION. Spam SMS are captured locally and NOT written
 *   to the system inbox, effectively hiding/blocking them without root.
 * - When SMSANTISPAMID is NOT Default SMS App, Android falls back to SMS_RECEIVED_ACTION.
 *   We still classify and log spam + masking warnings, though Android prevents third-party
 *   non-default apps from deleting messages from the system SMS provider.
 */
class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val isDefault = DefaultSmsHelper.isDefaultSmsApp(context)

        // Avoid double-processing: if we are default SMS app, ignore SMS_RECEIVED_ACTION
        if (action == Telephony.Sms.Intents.SMS_RECEIVED_ACTION && isDefault) {
            return
        }
        if (action != Telephony.Sms.Intents.SMS_DELIVER_ACTION &&
            action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION
        ) {
            return
        }

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        // Reassemble multipart SMS segments grouped by originating address
        val grouped = LinkedHashMap<String, Pair<StringBuilder, Long>>()
        for (sms in messages) {
            val sender = sms.displayOriginatingAddress ?: sms.originatingAddress ?: "Unknown"
            val body = sms.displayMessageBody ?: sms.messageBody ?: ""
            val timestamp = sms.timestampMillis.takeIf { it > 0 } ?: System.currentTimeMillis()
            val entry = grouped.getOrPut(sender) { Pair(StringBuilder(), timestamp) }
            entry.first.append(body)
        }

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        scope.launch {
            try {
                val db = AppDatabase.getInstance(appContext)
                val prefs = SettingsPreferences(appContext)
                val repo = SmsRepository(appContext, db, prefs)

                for ((sender, content) in grouped) {
                    repo.processIncomingSms(
                        sender = sender,
                        body = content.first.toString(),
                        timestampMs = content.second,
                        fromDeliverAction = (action == Telephony.Sms.Intents.SMS_DELIVER_ACTION)
                    )
                }
            } catch (t: Throwable) {
                Log.e("SmsReceiver", "Error processing incoming SMS: ${t.message}", t)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
