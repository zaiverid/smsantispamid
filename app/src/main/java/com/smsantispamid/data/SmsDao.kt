package com.smsantispamid.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.smsantispamid.model.SmsMessage
import kotlinx.coroutines.flow.Flow

@Dao
interface SmsDao {
    @Query("SELECT * FROM sms_messages WHERE isSpam = 0 ORDER BY timestamp DESC")
    fun observeInboxMessages(): Flow<List<SmsMessage>>

    @Query("SELECT * FROM sms_messages WHERE isSpam = 1 ORDER BY timestamp DESC")
    fun observeSpamMessages(): Flow<List<SmsMessage>>

    @Query("SELECT * FROM sms_messages WHERE hasMaskingRisk = 1 ORDER BY timestamp DESC")
    fun observeMaskingMessages(): Flow<List<SmsMessage>>

    @Query("SELECT * FROM sms_messages ORDER BY timestamp DESC")
    suspend fun getAllMessagesOnce(): List<SmsMessage>

    @Query("SELECT * FROM sms_messages WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SmsMessage?

    @Query("SELECT COUNT(*) FROM sms_messages WHERE sender = :sender AND timestamp >= :sinceMs")
    suspend fun countRecentFromSender(sender: String, sinceMs: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: SmsMessage): Long

    @Update
    suspend fun update(message: SmsMessage)

    @Query("DELETE FROM sms_messages WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM sms_messages WHERE isSpam = 1 AND timestamp < :beforeMs")
    suspend fun deleteOldSpam(beforeMs: Long): Int
}
