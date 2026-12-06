package com.smsantispamid.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.smsantispamid.model.UrlInfo

@Dao
interface UrlDao {
    @Query("SELECT * FROM url_infos WHERE smsId = :smsId")
    suspend fun getBySmsId(smsId: Long): List<UrlInfo>

    @Query("SELECT * FROM url_infos")
    suspend fun getAllOnce(): List<UrlInfo>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<UrlInfo>)

    @Query("DELETE FROM url_infos WHERE smsId = :smsId")
    suspend fun deleteBySmsId(smsId: Long)
}
