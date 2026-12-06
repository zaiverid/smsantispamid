package com.smsantispamid.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.smsantispamid.model.MaskingAnalysis
import kotlinx.coroutines.flow.Flow

@Dao
interface MaskingDao {
    @Query("SELECT * FROM masking_analyses WHERE isMaskingSuspected = 1 ORDER BY analyzedAt DESC")
    fun observeSuspected(): Flow<List<MaskingAnalysis>>

    @Query("SELECT * FROM masking_analyses WHERE smsId = :smsId LIMIT 1")
    suspend fun getBySmsId(smsId: Long): MaskingAnalysis?

    @Query("SELECT COUNT(*) FROM masking_analyses WHERE isMaskingSuspected = 1 AND analyzedAt >= :sinceMs")
    suspend fun countSuspectedSince(sinceMs: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(analysis: MaskingAnalysis)

    @Query("DELETE FROM masking_analyses WHERE smsId = :smsId")
    suspend fun deleteBySmsId(smsId: Long)
}
