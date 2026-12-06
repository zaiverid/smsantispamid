package com.smsantispamid.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "spam_logs",
    indices = [
        Index(value = ["isRestored", "blockedAt"]),
        Index(value = ["smsId"])
    ]
)
data class SpamLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val smsId: Long,
    val sender: String,
    val body: String,
    val spamScore: Int,
    val reason: String,
    val blockedAt: Long = System.currentTimeMillis(),
    val isRestored: Boolean = false
)
