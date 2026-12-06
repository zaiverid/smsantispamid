package com.smsantispamid.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.smsantispamid.model.SpamRule
import kotlinx.coroutines.flow.Flow

@Dao
interface RuleDao {
    @Query("SELECT * FROM spam_rules ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SpamRule>>

    @Query("SELECT * FROM spam_rules WHERE isEnabled = 1")
    suspend fun getEnabledRules(): List<SpamRule>

    @Query("SELECT * FROM spam_rules")
    suspend fun getAllOnce(): List<SpamRule>

    @Query("SELECT COUNT(*) FROM spam_rules")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rule: SpamRule): Long

    @Update
    suspend fun update(rule: SpamRule)

    @Query("DELETE FROM spam_rules WHERE id = :id")
    suspend fun deleteById(id: Long)
}
