package com.smsantispamid.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.smsantispamid.model.TrackerLog
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackerLogDao {
    @Query("SELECT * FROM tracker_logs ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<TrackerLog>>

    @Query("SELECT * FROM tracker_logs ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 100): List<TrackerLog>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: TrackerLog): Long

    @Query("DELETE FROM tracker_logs")
    suspend fun clearAll()
}
