package com.smsantispamid.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "sms_messages",
    indices = [
        Index(value = ["isSpam", "timestamp"]),
        Index(value = ["hasMaskingRisk", "timestamp"]),
        Index(value = ["sender", "timestamp"])
    ]
)
data class SmsMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val body: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isSpam: Boolean = false,
    val spamScore: Int = 0,
    val filterReason: String = "",
    val hasMaskingRisk: Boolean = false,
    val maskingScore: Int = 0,
    val isRead: Boolean = false,
    val isOutgoing: Boolean = false
)
