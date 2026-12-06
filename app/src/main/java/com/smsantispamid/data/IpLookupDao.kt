package com.smsantispamid.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.smsantispamid.model.IpLookupResult

@Dao
interface IpLookupDao {
    @Query("SELECT * FROM ip_lookup_results WHERE domain = :domain LIMIT 1")
    suspend fun getByDomain(domain: String): IpLookupResult?

    @Query("SELECT * FROM ip_lookup_results ORDER BY lookedUpAt DESC")
    suspend fun getAllOnce(): List<IpLookupResult>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(result: IpLookupResult)
}
