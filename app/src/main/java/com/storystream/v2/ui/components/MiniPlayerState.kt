package com.storystream.v2.ui.components

import androidx.compose.runtime.Immutable

/** What the persistent mini-player shows. The default is hidden (nothing loaded). */
@Immutable
data class MiniPlayerState(
    val visible: Boolean = false,
    val title: String = "",
    val subtitle: String = "",
    /** Expected in 0f..1f; read [clampedProgress] when drawing. */
    val progress: Float = 0f,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
) {
    /** [progress] made safe to draw, e.g. when a duration of zero produces NaN. */
    val clampedProgress: Float
        get() = if (progress.isNaN()) 0f else progress.coerceIn(0f, 1f)
}
