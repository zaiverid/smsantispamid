package com.smsantispamid.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.smsantispamid.model.WhitelistEntry
import com.smsantispamid.model.WhitelistType
import kotlinx.coroutines.flow.Flow

@Dao
interface WhitelistDao {
    @Query("SELECT * FROM whitelist_entries ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<WhitelistEntry>>

    @Query("SELECT * FROM whitelist_entries WHERE type = :type")
    suspend fun getByType(type: WhitelistType): List<WhitelistEntry>

    @Query("SELECT * FROM whitelist_entries")
    suspend fun getAllOnce(): List<WhitelistEntry>

    @Query("SELECT COUNT(*) FROM whitelist_entries")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: WhitelistEntry): Long

    @Query("DELETE FROM whitelist_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM whitelist_entries WHERE value = :value")
    suspend fun deleteByValue(value: String)
}
