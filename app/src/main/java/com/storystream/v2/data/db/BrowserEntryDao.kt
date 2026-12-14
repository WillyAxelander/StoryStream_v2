package com.storystream.v2.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BrowserEntryDao {

    @Query("SELECT * FROM browser_entries WHERE isBookmark = 1 ORDER BY lastVisitedAt DESC")
    fun observeBookmarks(): Flow<List<BrowserEntryEntity>>

    @Query("SELECT * FROM browser_entries ORDER BY lastVisitedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 25): Flow<List<BrowserEntryEntity>>

    @Query("SELECT * FROM browser_entries WHERE url = :url")
    suspend fun getByUrl(url: String): BrowserEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: BrowserEntryEntity)

    /** [updatedAt] becomes the entry's last-visited time. */
    @Query("UPDATE browser_entries SET isBookmark = :isBookmark, lastVisitedAt = :updatedAt WHERE url = :url")
    suspend fun setBookmark(url: String, isBookmark: Boolean, updatedAt: Long)

    @Query("DELETE FROM browser_entries WHERE url = :url")
    suspend fun deleteByUrl(url: String)

    @Query("DELETE FROM browser_entries WHERE isBookmark = 0")
    suspend fun clearNonBookmarkedHistory()
}
