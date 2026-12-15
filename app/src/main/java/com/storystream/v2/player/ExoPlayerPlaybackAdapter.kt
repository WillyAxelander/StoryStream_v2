package com.storystream.v2.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.MainThread
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.abs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Media3 playback. Safe to call from any thread; the player is only touched on the main thread. */
class ExoPlayerPlaybackAdapter(context: Context) : AudioPlaybackAdapter {
    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val _events = MutableSharedFlow<PlaybackEvent>(extraBufferCapacity = 16)
    override val events: Flow<PlaybackEvent> = _events.asSharedFlow()

    /** Created on first use, on the main thread. */
    private var player: ExoPlayer? = null

    /**
     * Keeps [StoryStreamPlaybackService] bound while there is audio, which is what makes Media3
     * post the media notification and route Bluetooth controls.
     */
    private var controller: ListenableFuture<MediaController>? = null

    @Volatile
    private var lastPositionMs = 0L

    @Volatile
    private var lastDurationMs = 0L

    @MainThread
    fun getOrCreatePlayer(): ExoPlayer = player ?: createPlayer().also { player = it }

    /** Passes on a command from outside the app; the engine decides what it means. */
    fun onRemoteCommand(event: PlaybackEvent) {
        _events.tryEmit(event)
    }

    override fun playQueue(initialItems: List<QueuedSentence>, speed: Float, effectivePitch: Float) = onMain {
        val active = getOrCreatePlayer()
        if (active.playerError != null) {
            active.stop()
            active.clearMediaItems()
        }
        active.setMediaItems(initialItems.map(::mediaItem), /* startIndex = */ 0, C.TIME_UNSET)
        applyParametersIfChanged(active, speed, effectivePitch)
        active.prepare()
        active.play()
        connectSession()
    }

    override fun appendToQueue(item: QueuedSentence) = onMain { player?.addMediaItem(mediaItem(item)) }

    override fun pause() = onMain { player?.pause() }

    override fun resume() = onMain {
        val active = player ?: return@onMain
        if (active.playerError != null || active.playbackState == Player.STATE_IDLE) {
            active.prepare()
        }
        active.play()
        connectSession()
    }

    override fun stop() = onMain {
        player?.stop()
        player?.clearMediaItems()
    }

    override fun setPlaybackParameters(speed: Float, effectivePitch: Float) = onMain {
        val active = player ?: return@onMain
        applyParametersIfChanged(active, speed, effectivePitch)
    }

    private fun applyParametersIfChanged(active: ExoPlayer, speed: Float, effectivePitch: Float) {
        val safeSpeed = speed.coerceIn(MIN_EFFECTIVE_SPEED, MAX_EFFECTIVE_SPEED)
        val safePitch = effectivePitch.coerceIn(MIN_EFFECTIVE_PITCH, MAX_EFFECTIVE_PITCH)
        val current = active.playbackParameters
        if (abs(current.speed - safeSpeed) < PARAM_EPSILON &&
            abs(current.pitch - safePitch) < PARAM_EPSILON
        ) {
            return
        }
        active.playbackParameters = PlaybackParameters(safeSpeed, safePitch)
    }

    override fun release() = onMain {
        disconnectSession()
        player?.release()
        player = null
    }

    /** Off the main thread, this is the value last read on it. */
    override fun currentPositionMs(): Long {
        if (Looper.myLooper() == handler.looper) {
            lastPositionMs = player?.currentPosition?.coerceAtLeast(0L) ?: 0L
        }
        return lastPositionMs
    }

    override fun currentDurationMs(): Long {
        if (Looper.myLooper() == handler.looper) {
            lastDurationMs = player?.duration?.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        }
        return lastDurationMs
    }

    /** Unbinds from the playback service, so that it can shut down. */
    @MainThread
    fun disconnectSession() {
        controller?.let(MediaController::releaseFuture)
        controller = null
    }

    private fun connectSession() {
        val existing = controller
        if (existing != null) {
            val usable = !existing.isDone || runCatching { existing.get().isConnected }.getOrDefault(false)
            if (usable) return
            disconnectSession()
        }
        val service = ComponentName(appContext, StoryStreamPlaybackService::class.java)
        controller = MediaController.Builder(appContext, SessionToken(appContext, service)).buildAsync()
    }

    private fun mediaItem(item: QueuedSentence): MediaItem = MediaItem.Builder()
        .setMediaId(item.sentenceIndex.toString())
        .setUri(Uri.fromFile(item.file))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(item.title)
                .setSubtitle(item.sentenceText)
                .setArtist(ARTIST)
                .build(),
        )
        .build()

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == handler.looper) block() else handler.post(block)
    }

    @OptIn(UnstableApi::class)
    private fun createPlayer(): ExoPlayer {
        val attributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()
        return ExoPlayer.Builder(appContext)
            .setAudioAttributes(attributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            // Keeps the CPU and Wi-Fi awake with the screen off, so sentences keep arriving.
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .apply { addListener(listener) }
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // A playlist change is our own doing, not the player advancing.
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) return
            val index = mediaItem?.mediaId?.toIntOrNull() ?: return
            _events.tryEmit(PlaybackEvent.TransitionedTo(index))
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) _events.tryEmit(PlaybackEvent.Completed)
        }

        override fun onPlayerError(error: PlaybackException) {
            _events.tryEmit(PlaybackEvent.PlaybackError(error.message ?: error.errorCodeName))
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            val bySystem = reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ||
                reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
            if (!playWhenReady && bySystem) _events.tryEmit(PlaybackEvent.PausedBySystem)
        }
    }

    private companion object {
        const val ARTIST = "StoryStream"
        const val MIN_EFFECTIVE_SPEED = 0.5f
        const val MAX_EFFECTIVE_SPEED = 3.0f
        const val MIN_EFFECTIVE_PITCH = 0.5f
        const val MAX_EFFECTIVE_PITCH = 2.0f
        const val PARAM_EPSILON = 0.005f
    }
}
