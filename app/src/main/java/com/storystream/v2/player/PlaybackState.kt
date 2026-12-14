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
) {
    val isActive: Boolean
        get() = sessionId != null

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
