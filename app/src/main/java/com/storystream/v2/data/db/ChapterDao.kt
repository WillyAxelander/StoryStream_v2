package com.storystream.v2.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Deliberately leaves out rawText and cleanedText. */
private const val SELECT_SUMMARIES = """
    SELECT id, bookId, orderIndex, title, audioStatus, sentenceCount, audioSentenceCount,
        audioSizeBytes, updatedAt, isManuallyEdited
    FROM chapters WHERE bookId = :bookId ORDER BY orderIndex ASC
"""

@Dao
interface ChapterDao {

    @Query(SELECT_SUMMARIES)
    fun observeChapterSummaries(bookId: String): Flow<List<ChapterSummary>>

    @Query(SELECT_SUMMARIES)
    suspend fun getChapterSummaries(bookId: String): List<ChapterSummary>

    @Query("SELECT * FROM chapters WHERE id = :chapterId")
    suspend fun getChapter(chapterId: String): ChapterEntity?

    @Query("SELECT * FROM chapters WHERE bookId = :bookId AND orderIndex = :orderIndex LIMIT 1")
    suspend fun getChapterByOrder(bookId: String, orderIndex: Int): ChapterEntity?

    /** Loads every chapter's text, so only for work on a whole book. */
    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY orderIndex ASC")
    suspend fun getChaptersForBook(bookId: String): List<ChapterEntity>

    @Query(
        """
        UPDATE chapters SET cleanedText = :cleanedText, sentenceCount = :sentenceCount,
            isManuallyEdited = :isManuallyEdited, updatedAt = :updatedAt
        WHERE id = :chapterId
        """,
    )
    suspend fun updateChapterText(
        chapterId: String,
        cleanedText: String?,
        sentenceCount: Int,
        isManuallyEdited: Boolean,
        updatedAt: Long,
    )

    @Insert
    suspend fun insertChapters(chapters: List<ChapterEntity>)

    /** Null for a book with no chapters. */
    @Query("SELECT MAX(orderIndex) FROM chapters WHERE bookId = :bookId")
    suspend fun getMaxOrderIndex(bookId: String): Int?

    @Query(
        """
        UPDATE chapters SET audioStatus = :status, audioSentenceCount = :audioSentenceCount,
            audioSizeBytes = :audioSizeBytes, updatedAt = :updatedAt
        WHERE id = :chapterId
        """,
    )
    suspend fun updateAudioState(
        chapterId: String,
        status: ChapterAudioStatus,
        audioSentenceCount: Int,
        audioSizeBytes: Long,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE chapters SET audioStatus = 'NONE', audioSentenceCount = 0, audioSizeBytes = 0,
            updatedAt = :updatedAt
        WHERE id IN (:chapterIds)
        """,
    )
    suspend fun resetAudioMetadata(chapterIds: List<String>, updatedAt: Long)

    @Query(
        """
        UPDATE chapters SET audioStatus = 'NONE', audioSentenceCount = 0, audioSizeBytes = 0
        WHERE audioStatus IN ('QUEUED', 'GENERATING')
        """,
    )
    suspend fun resetInterruptedGeneration()

    @Query("DELETE FROM chapters WHERE id = :chapterId")
    suspend fun deleteChapter(chapterId: String)

    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    suspend fun deleteChaptersForBook(bookId: String)

    @Query("UPDATE chapters SET orderIndex = :orderIndex WHERE id = :chapterId")
    suspend fun updateOrderIndex(chapterId: String, orderIndex: Int)
}
