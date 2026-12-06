package com.smsantispamid.model

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class RuleType {
    NUMBER,
    PREFIX,
    KEYWORD,
    REGEX
}

@Entity(tableName = "spam_rules")
data class SpamRule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: RuleType,
    val pattern: String,
    val note: String = "",
    val isEnabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)
