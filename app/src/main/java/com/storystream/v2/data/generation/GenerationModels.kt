package com.storystream.v2.data.generation

import com.storystream.v2.data.db.BookEntity
import com.storystream.v2.data.db.ChapterAudioStatus
import com.storystream.v2.data.db.ChapterEntity

data class GenerationProgress(
    val isRunning: Boolean = false,
    val bookId: String? = null,
    val bookTitle: String = "",
    val currentChapterId: String? = null,
    val currentChapterTitle: String = "",
    val completedSentences: Int = 0,
    val totalSentences: Int = 0,
    val queuedChapterIds: List<String> = emptyList(),
    val isSoftStopRequested: Boolean = false,
    val lastError: String? = null,
)

/** Keeps the app alive, and the user informed, while audio is being generated. */
interface GenerationForegroundController {
    fun start(title: String, body: String, completed: Int, total: Int)

    fun update(title: String, body: String, completed: Int, total: Int, isSoftStopping: Boolean)

    fun stop()
}

/** The parts of the library that batch generation reads and writes. */
interface GenerationBookStore {
    suspend fun getBook(bookId: String): BookEntity?

    suspend fun getChapter(chapterId: String): ChapterEntity?

    /** Does nothing if the chapter no longer exists. */
    suspend fun updateChapterAudioState(
        chapterId: String,
        status: ChapterAudioStatus,
        audioSentenceCount: Int,
        audioSizeBytes: Long,
    )

    /** Resets chapters left queued or generating by a process that has since died. */
    suspend fun resetInterruptedGeneration()
}
