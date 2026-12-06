package com.smsantispamid.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "masking_analyses")
data class MaskingAnalysis(
    @PrimaryKey val smsId: Long,
    val sender: String,
    val claimedBrand: String?,
    val maskingScore: Int,
    val isMaskingSuspected: Boolean,
    val reasonsSerialized: String,
    val primaryDomain: String?,
    val resolvedIp: String?,
    val resolvedRegion: String?,
    val resolvedIsp: String?,
    val analyzedAt: Long = System.currentTimeMillis()
)
