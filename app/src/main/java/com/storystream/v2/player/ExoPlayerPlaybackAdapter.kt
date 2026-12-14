package com.storystream.v2.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import java.io.File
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

    override fun playFile(file: File, speed: Float, effectivePitch: Float) = onMain {
        val active = player ?: createPlayer().also { player = it }
        active.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
        active.playbackParameters = PlaybackParameters(speed, effectivePitch)
        active.prepare()
        active.play()
    }

    override fun pause() = onMain { player?.pause() }

    override fun resume() = onMain { player?.play() }

    override fun stop() = onMain {
        player?.stop()
        player?.clearMediaItems()
    }

    override fun setPlaybackParameters(speed: Float, effectivePitch: Float) = onMain {
        player?.playbackParameters = PlaybackParameters(speed, effectivePitch)
    }

    override fun release() = onMain {
        player?.release()
        player = null
    }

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
            .build()
            .apply { addListener(listener) }
    }

    private val listener = object : Player.Listener {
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
}
