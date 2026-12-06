package com.smsantispamid.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.smsantispamid.model.SpamLog
import kotlinx.coroutines.flow.Flow

@Dao
interface SpamLogDao {
    @Query("SELECT * FROM spam_logs WHERE isRestored = 0 ORDER BY blockedAt DESC")
    fun observeActiveLogs(): Flow<List<SpamLog>>

    @Query("SELECT * FROM spam_logs WHERE isRestored = 0 ORDER BY blockedAt DESC")
    suspend fun getActiveLogsOnce(): List<SpamLog>

    @Query("SELECT COUNT(*) FROM spam_logs WHERE isRestored = 0 AND blockedAt >= :sinceMs")
    fun observeBlockedCountSince(sinceMs: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM spam_logs WHERE isRestored = 0 AND blockedAt >= :sinceMs")
    suspend fun countBlockedSince(sinceMs: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: SpamLog): Long

    @Query("UPDATE spam_logs SET isRestored = 1 WHERE smsId = :smsId")
    suspend fun markRestoredBySmsId(smsId: Long)

    @Query("DELETE FROM spam_logs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM spam_logs WHERE smsId = :smsId")
    suspend fun deleteBySmsId(smsId: Long)

    @Query("DELETE FROM spam_logs WHERE blockedAt < :beforeMs")
    suspend fun deleteOlderThan(beforeMs: Long): Int
}
