package com.smsantispamid.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "tracker_logs",
    indices = [Index(value = ["timestamp"])]
)
data class TrackerLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val smsId: Long,
    val sender: String,
    val domain: String,
    val ipAddress: String,
    val region: String,
    val isp: String,
    val status: IpStatus,
    val lookupMode: String,
    val timestamp: Long = System.currentTimeMillis()
)
