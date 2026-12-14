package com.storystream.v2.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

private const val SELECT_SUMMARIES = """
    SELECT b.id, b.title, b.sourceType, b.isArchived, b.bookmarkChapterId, b.bookmarkSentenceIndex,
        COUNT(c.id) AS totalChapters,
        COALESCE(SUM(CASE WHEN c.audioStatus = 'READY' THEN 1 ELSE 0 END), 0) AS readyChapters,
        COALESCE(SUM(c.audioSizeBytes), 0) AS totalAudioBytes,
        b.updatedAt
    FROM books b LEFT JOIN chapters c ON c.bookId = b.id
    WHERE :includeArchived OR b.isArchived = 0
    GROUP BY b.id
"""

@Dao
interface BookDao {

    @Query("$SELECT_SUMMARIES ORDER BY b.isArchived ASC, b.updatedAt DESC")
    fun observeBookSummariesByUpdated(includeArchived: Boolean): Flow<List<BookSummary>>

    @Query("$SELECT_SUMMARIES ORDER BY b.isArchived ASC, LOWER(b.title) ASC")
    fun observeBookSummariesAlphabetical(includeArchived: Boolean): Flow<List<BookSummary>>

    @Query(
        "SELECT id, title, lastSourceUrl, siteProfileId FROM books " +
            "WHERE sourceType = 'WEB' AND isArchived = 0 AND lastSourceUrl IS NOT NULL ORDER BY updatedAt DESC",
    )
    fun observeWebBookMatchCandidates(): Flow<List<WebBookMatchCandidate>>

    @Query("SELECT * FROM books WHERE id = :bookId")
    fun observeBook(bookId: String): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE id = :bookId")
    suspend fun getBook(bookId: String): BookEntity?

    @Insert
    suspend fun insertBook(book: BookEntity)

    @Query("UPDATE books SET updatedAt = :updatedAt WHERE id = :bookId")
    suspend fun touch(bookId: String, updatedAt: Long)

    @Query("UPDATE books SET title = :title, updatedAt = :updatedAt WHERE id = :bookId")
    suspend fun updateTitle(bookId: String, title: String, updatedAt: Long)

    @Query("UPDATE books SET isArchived = :isArchived, updatedAt = :updatedAt WHERE id = :bookId")
    suspend fun updateArchived(bookId: String, isArchived: Boolean, updatedAt: Long)

    @Query(
        """
        UPDATE books SET bookmarkChapterId = :chapterId, bookmarkSentenceIndex = :sentenceIndex,
            previousBookmarkChapterId = :prevChapterId, previousBookmarkSentenceIndex = :prevSentenceIndex,
            updatedAt = :updatedAt
        WHERE id = :bookId
        """,
    )
    suspend fun updateBookmark(
        bookId: String,
        chapterId: String?,
        sentenceIndex: Int,
        prevChapterId: String?,
        prevSentenceIndex: Int,
        updatedAt: Long,
    )

    @Query("UPDATE books SET playbackSpeed = :speed, updatedAt = :updatedAt WHERE id = :bookId")
    suspend fun updatePlaybackSpeed(bookId: String, speed: Float?, updatedAt: Long)

    /** A null [sourceUrl] keeps the stored one. */
    @Query(
        "UPDATE books SET lastSourceUrl = COALESCE(:sourceUrl, lastSourceUrl), updatedAt = :updatedAt " +
            "WHERE id = :bookId",
    )
    suspend fun updateLastSourceUrl(bookId: String, sourceUrl: String?, updatedAt: Long)

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteBook(bookId: String)

    @Query("SELECT COALESCE(SUM(audioSizeBytes), 0) FROM chapters")
    fun observeTotalAudioBytes(): Flow<Long>
}
