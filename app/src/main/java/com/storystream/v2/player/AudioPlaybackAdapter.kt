package com.storystream.v2.player

import java.io.File
import kotlinx.coroutines.flow.Flow

sealed interface PlaybackEvent {
    data object Completed : PlaybackEvent

    data class PlaybackError(val message: String) : PlaybackEvent

    /** The system paused playback: audio focus was lost or headphones were unplugged. */
    data object PausedBySystem : PlaybackEvent
}

/** Plays one audio file at a time. */
interface AudioPlaybackAdapter {
    val events: Flow<PlaybackEvent>

    fun playFile(file: File, speed: Float, effectivePitch: Float)

    fun pause()

    fun resume()

    fun stop()

    fun setPlaybackParameters(speed: Float, effectivePitch: Float)

    fun release()
}
