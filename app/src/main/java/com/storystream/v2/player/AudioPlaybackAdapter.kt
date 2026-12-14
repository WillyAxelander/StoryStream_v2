package com.storystream.v2.player

import java.io.File
import kotlinx.coroutines.flow.Flow

/** A synthesized sentence ready to be handed to the player. */
data class QueuedSentence(
    val sentenceIndex: Int,
    val file: File,
    val title: String,
    val sentenceText: String,
)

sealed interface PlaybackEvent {
    /** The player moved gaplessly on to the next queued sentence. */
    data class TransitionedTo(val sentenceIndex: Int) : PlaybackEvent

    /** The end of the queue was reached. */
    data object Completed : PlaybackEvent

    data class PlaybackError(val message: String) : PlaybackEvent

    /** The system paused playback: audio focus was lost or headphones were unplugged. */
    data object PausedBySystem : PlaybackEvent

    /** The requests below come from the lock screen, the notification or a Bluetooth device. */
    data object PlayRequested : PlaybackEvent

    data object PauseRequested : PlaybackEvent

    data object NextRequested : PlaybackEvent

    data object PreviousRequested : PlaybackEvent
}

/** Plays a queue of sentence audio files without gaps between them. */
interface AudioPlaybackAdapter {
    val events: Flow<PlaybackEvent>

    /** Replaces the queue with [initialItems] and plays from its first item. */
    fun playQueue(initialItems: List<QueuedSentence>, speed: Float, effectivePitch: Float)

    /** Adds the sentence that follows the last queued one. */
    fun appendToQueue(item: QueuedSentence)

    fun pause()

    fun resume()

    fun stop()

    fun setPlaybackParameters(speed: Float, effectivePitch: Float)

    fun release()

    /** How far into the playing sentence's audio the player is. */
    fun currentPositionMs(): Long = 0L

    /** The length of the playing sentence's audio; 0 while unknown. */
    fun currentDurationMs(): Long = 0L
}
