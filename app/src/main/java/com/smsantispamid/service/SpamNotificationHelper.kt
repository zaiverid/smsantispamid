package com.smsantispamid.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.smsantispamid.R
import com.smsantispamid.data.SpamNotificationMode
import com.smsantispamid.ui.DetailMaskingActivity
import com.smsantispamid.ui.MainActivity

/**
 * Manages NotificationChannels and dispatches:
 * - Normal SMS notifications
 * - Silent/configurable Spam blocked notifications
 * - High-priority heads-up SMS Masking alerts with custom alarm sound
 */
class SpamNotificationHelper(private val context: Context) {

    init {
        ensureChannels()
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return

            val normalChannel = NotificationChannel(
                CHANNEL_NORMAL,
                context.getString(R.string.channel_normal_name),
                NotificationManager.IMPORTANCE_DEFAULT
            )

            val spamChannel = NotificationChannel(
                CHANNEL_SPAM,
                context.getString(R.string.channel_spam_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setSound(null, null)
                enableVibration(false)
            }

            val maskingChannel = NotificationChannel(
                CHANNEL_MASKING,
                context.getString(R.string.channel_masking_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                setSound(alarmSound, null)
                enableVibration(true)
            }

            nm.createNotificationChannels(listOf(normalChannel, spamChannel, maskingChannel))
        }
    }

    fun notifyNormalSms(smsId: Long, sender: String, body: String) {
        if (!hasPostNotificationPermission()) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            smsId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_NORMAL)
            .setSmallIcon(R.drawable.ic_shield_safe)
            .setContentTitle(sender)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        NotificationManagerCompat.from(context).notify(1000 + smsId.toInt(), notification)
    }

    fun notifySpamBlocked(smsId: Long, sender: String, reason: String, mode: SpamNotificationMode) {
        if (mode == SpamNotificationMode.OFF || !hasPostNotificationPermission()) return
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_INITIAL_TAB, 1)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            2000 + smsId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channel = if (mode == SpamNotificationMode.SILENT) CHANNEL_SPAM else CHANNEL_NORMAL
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_spam_block)
            .setContentTitle(context.getString(R.string.notif_spam_blocked_title, sender))
            .setContentText(reason)
            .setAutoCancel(true)
            .setContentIntent(pi)

        if (mode == SpamNotificationMode.SILENT) {
            builder.setSilent(true)
            builder.setPriority(NotificationCompat.PRIORITY_LOW)
        } else {
            builder.setPriority(NotificationCompat.PRIORITY_DEFAULT)
        }

        NotificationManagerCompat.from(context).notify(2000 + smsId.toInt(), builder.build())
    }

    fun notifyMaskingDetected(smsId: Long, sender: String, domain: String, regionOrIp: String) {
        if (!hasPostNotificationPermission()) return
        val intent = Intent(context, DetailMaskingActivity::class.java).apply {
            putExtra(DetailMaskingActivity.EXTRA_SMS_ID, smsId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            3000 + smsId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val bodyText = context.getString(R.string.notif_masking_body, domain, regionOrIp)

        val notification = NotificationCompat.Builder(context, CHANNEL_MASKING)
            .setSmallIcon(R.drawable.ic_warning_masking)
            .setColor(ContextCompat.getColor(context, R.color.masking_orange))
            .setContentTitle(context.getString(R.string.notif_masking_title, sender))
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        NotificationManagerCompat.from(context).notify(3000 + smsId.toInt(), notification)
    }

    fun notifyWorkerSuspiciousDomains(suspiciousCount: Int) {
        if (suspiciousCount <= 0 || !hasPostNotificationPermission()) return
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_INITIAL_TAB, 2)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            4001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val body = context.getString(R.string.notif_worker_alert_body, suspiciousCount)
        val notification = NotificationCompat.Builder(context, CHANNEL_MASKING)
            .setSmallIcon(R.drawable.ic_warning_masking)
            .setColor(ContextCompat.getColor(context, R.color.masking_orange))
            .setContentTitle(context.getString(R.string.notif_worker_alert_title))
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        NotificationManagerCompat.from(context).notify(4001, notification)
    }

    private fun hasPostNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    companion object {
        private const val CHANNEL_NORMAL = "sms_normal_channel"
        private const val CHANNEL_SPAM = "sms_spam_channel"
        private const val CHANNEL_MASKING = "sms_masking_channel"
    }
}
