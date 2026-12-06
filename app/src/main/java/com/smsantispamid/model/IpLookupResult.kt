package com.smsantispamid.model

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class IpStatus {
    OFFICIAL,
    SUSPICIOUS,
    UNKNOWN
}

@Entity(tableName = "ip_lookup_results")
data class IpLookupResult(
    @PrimaryKey val domain: String,
    val ipAddress: String,
    val country: String,
    val city: String,
    val isp: String,
    val asn: String,
    val status: IpStatus,
    val source: String,
    val lookedUpAt: Long = System.currentTimeMillis()
)
