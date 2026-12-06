package com.smsantispamid.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Required by Android Default SMS App contract to handle WAP_PUSH_DELIVER_ACTION (MMS).
 */
class MmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Log.d("MmsReceiver", "Received WAP Push action: ${intent.action}")
    }
}
