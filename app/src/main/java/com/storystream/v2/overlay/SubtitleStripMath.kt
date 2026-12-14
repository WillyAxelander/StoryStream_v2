package com.storystream.v2.overlay

import com.storystream.v2.player.PlaybackState

/** The sentences around the spoken one, in reading order. */
data class SubtitleContext(
    val previous: List<String>,
    val current: String,
    val next: List<String>,
    /** Audio is moving: false while paused or buffering. */
    val isPlaying: Boolean,
)

/** The layout math of the subtitle ticker. */
object SubtitleStripMath {
    const val DEFAULT_WINDOW = 2

    /** Null if there is no sentence to show. */
    fun extractContext(state: PlaybackState, window: Int = DEFAULT_WINDOW): SubtitleContext? {
        if (!state.isActive) return null
        val current = state.currentSentence ?: return null
        val size = window.coerceAtLeast(0)
        val index = state.currentIndex
        return SubtitleContext(
            previous = state.sentences.subList((index - size).coerceAtLeast(0), index).toList(),
            current = current,
            next = state.sentences.subList(index + 1, minOf(state.sentences.size, index + 1 + size)).toList(),
            isPlaying = state.isPlaying && !state.isBuffering,
        )
    }

    /**
     * Where to draw the start of the strip so that the spoken position sits in the middle of the
     * view. The position travels over the current sentence and the gap after it, so that at full
     * [progress] the next sentence starts exactly where it will be once it is the current one.
     * [leadingWidth] is the width of everything before the current sentence, gaps included.
     */
    fun computeTranslationX(
        viewWidth: Float,
        leadingWidth: Float,
        currentWidth: Float,
        gap: Float,
        hasNext: Boolean,
        progress: Float,
    ): Float {
        val share = if (progress.isNaN()) 0f else progress.coerceIn(0f, 1f)
        val travel = currentWidth + if (hasNext) gap else 0f
        return viewWidth / 2f - (leadingWidth + share * travel)
    }
}
