package com.storystream.v2.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SiteProfileDao {

    @Query("SELECT * FROM site_profiles ORDER BY LOWER(name) ASC")
    fun observeAll(): Flow<List<SiteProfileEntity>>

    @Query("SELECT * FROM site_profiles WHERE host = :host")
    suspend fun getByHost(host: String): SiteProfileEntity?

    @Query("SELECT * FROM site_profiles WHERE id = :id")
    suspend fun getById(id: String): SiteProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: SiteProfileEntity)

    @Query("DELETE FROM site_profiles WHERE id = :id")
    suspend fun deleteById(id: String)
}
