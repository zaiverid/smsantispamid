package com.smsantispamid.data

import androidx.room.TypeConverter
import com.smsantispamid.model.IpStatus
import com.smsantispamid.model.RuleType
import com.smsantispamid.model.WhitelistType

class Converters {
    @TypeConverter
    fun fromRuleType(value: RuleType): String = value.name

    @TypeConverter
    fun toRuleType(value: String): RuleType = RuleType.valueOf(value)

    @TypeConverter
    fun fromWhitelistType(value: WhitelistType): String = value.name

    @TypeConverter
    fun toWhitelistType(value: String): WhitelistType = WhitelistType.valueOf(value)

    @TypeConverter
    fun fromIpStatus(value: IpStatus): String = value.name

    @TypeConverter
    fun toIpStatus(value: String): IpStatus = IpStatus.valueOf(value)
}
