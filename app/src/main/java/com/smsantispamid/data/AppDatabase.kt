package com.smsantispamid.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.smsantispamid.model.IpLookupResult
import com.smsantispamid.model.MaskingAnalysis
import com.smsantispamid.model.SmsMessage
import com.smsantispamid.model.SpamLog
import com.smsantispamid.model.SpamRule
import com.smsantispamid.model.TrackerLog
import com.smsantispamid.model.UrlInfo
import com.smsantispamid.model.WhitelistEntry

@Database(
    entities = [
        SmsMessage::class,
        SpamRule::class,
        WhitelistEntry::class,
        SpamLog::class,
        UrlInfo::class,
        IpLookupResult::class,
        MaskingAnalysis::class,
        TrackerLog::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun smsDao(): SmsDao
    abstract fun ruleDao(): RuleDao
    abstract fun whitelistDao(): WhitelistDao
    abstract fun spamLogDao(): SpamLogDao
    abstract fun urlDao(): UrlDao
    abstract fun ipLookupDao(): IpLookupDao
    abstract fun maskingDao(): MaskingDao
    abstract fun trackerLogDao(): TrackerLogDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "smsantispamid.db"
                ).fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
