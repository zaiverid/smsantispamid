package com.smsantispamid.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "url_infos",
    indices = [Index(value = ["smsId"])]
)
data class UrlInfo(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val smsId: Long,
    val rawUrl: String,
    val domain: String,
    val isShortener: Boolean = false,
    val extractedAt: Long = System.currentTimeMillis()
)
