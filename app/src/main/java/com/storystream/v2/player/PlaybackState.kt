package com.storystream.v2.player

import com.storystream.v2.ui.components.MiniPlayerState

data class PlaybackState(
    val sessionId: String? = null,
    val title: String = "",
    val sentences: List<String> = emptyList(),
    val currentIndex: Int = 0,
    val bufferedIndices: Set<Int> = emptySet(),
    val generatingIndex: Int? = null,
    /** The listener wants audio; stays true while [isBuffering]. */
    val isPlaying: Boolean = false,
    /** Playing, but the current sentence is not ready yet. */
    val isBuffering: Boolean = false,
    val isPaused: Boolean = false,
    /** The last sentence has been played to its end. */
    val isFinished: Boolean = false,
    val userSpeed: Float = 1.0f,
    val userPitch: Float = 1.0f,
    val errorMessage: String? = null,
    /** Where explicit jumps came from, oldest first; the last entry is undone first. */
    val jumpHistory: List<Int> = emptyList(),
    /** Null, like the rest of the book fields, when the text does not come from the library. */
    val bookId: String? = null,
    val bookTitle: String = "",
    val chapterId: String? = null,
    val chapterTitle: String = "",
    val chapterOrderIndex: Int = 0,
    val totalChapters: Int = 0,
) {
    val isActive: Boolean
        get() = sessionId != null

    val isBookSession: Boolean
        get() = bookId != null

    val hasPreviousChapter: Boolean
        get() = isBookSession && chapterOrderIndex > 0

    val hasNextChapter: Boolean
        get() = isBookSession && chapterOrderIndex < totalChapters - 1

    val canUndoJump: Boolean
        get() = jumpHistory.isNotEmpty()

    val lastJumpOrigin: Int?
        get() = jumpHistory.lastOrNull()

    val currentSentence: String?
        get() = sentences.getOrNull(currentIndex)

    /** The share of sentences already heard, in 0f..1f. */
    val progress: Float
        get() = when {
            sentences.isEmpty() -> 0f
            isFinished -> 1f
            else -> (currentIndex.toFloat() / sentences.size).coerceIn(0f, 1f)
        }

    fun toMiniPlayerState(): MiniPlayerState {
        if (!isActive) return MiniPlayerState()
        val position = "Sentence ${currentIndex + 1} of ${sentences.size}"
        return MiniPlayerState(
            visible = true,
            title = title,
            subtitle = if (errorMessage != null) "$position · Error" else position,
            progress = progress,
            isPlaying = isPlaying,
            isBuffering = isBuffering,
        )
    }
}
