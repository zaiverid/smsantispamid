package com.smsantispamid.model

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class WhitelistType {
    NUMBER,
    DOMAIN
}

@Entity(tableName = "whitelist_entries")
data class WhitelistEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val value: String,
    val type: WhitelistType = WhitelistType.NUMBER,
    val label: String = "",
    val isAutoAdded: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)
