package com.storystream.v2.player

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.storystream.v2.MainActivity
import com.storystream.v2.StoryStreamApplication

/** Background playback, lock-screen and Bluetooth controls for the app-scoped player. */
@OptIn(UnstableApi::class)
class StoryStreamPlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    private val adapter: ExoPlayerPlaybackAdapter
        get() = (application as StoryStreamApplication).container.playbackAdapter

    override fun onCreate() {
        super.onCreate()
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val player = EnginePlayer(adapter.getOrCreatePlayer(), adapter::onRemoteCommand)
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        val playing = player != null && player.playWhenReady && player.mediaItemCount > 0 &&
            player.playbackState != Player.STATE_ENDED
        if (!playing) {
            // The service stays alive for as long as the app itself is bound to it.
            adapter.disconnectSession()
            stopSelf()
        }
    }

    override fun onDestroy() {
        // The player belongs to the adapter and outlives the service.
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }
}

/**
 * The player as the media session sees it. Transport commands go to the engine instead of the
 * playlist, because the neighbouring sentence may not be queued yet.
 */
@OptIn(UnstableApi::class)
private class EnginePlayer(
    player: Player,
    private val send: (PlaybackEvent) -> Unit,
) : ForwardingPlayer(player) {
    private val commandListeners = mutableMapOf<Player.Listener, Player.Listener>()

    override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands()
        .buildUpon()
        .addAll(*TRANSPORT_COMMANDS)
        .removeAll(*BLOCKED_COMMANDS)
        .build()

    override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)

    override fun addListener(listener: Player.Listener) {
        super.addListener(listener)
        // The wrapped player reports its own command set; this follows up with the one above.
        val correction = object : Player.Listener {
            override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                listener.onAvailableCommandsChanged(this@EnginePlayer.availableCommands)
            }
        }
        commandListeners.put(listener, correction)?.let(wrappedPlayer::removeListener)
        wrappedPlayer.addListener(correction)
    }

    override fun removeListener(listener: Player.Listener) {
        super.removeListener(listener)
        commandListeners.remove(listener)?.let(wrappedPlayer::removeListener)
    }

    override fun play() = send(PlaybackEvent.PlayRequested)

    override fun pause() = send(PlaybackEvent.PauseRequested)

    override fun setPlayWhenReady(playWhenReady: Boolean) = if (playWhenReady) play() else pause()

    /** Stopping the real player would lose the queue, so it only pauses. */
    override fun stop() = pause()

    override fun seekToNext() = send(PlaybackEvent.NextRequested)

    override fun seekToNextMediaItem() = send(PlaybackEvent.NextRequested)

    override fun seekToPrevious() = send(PlaybackEvent.PreviousRequested)

    override fun seekToPreviousMediaItem() = send(PlaybackEvent.PreviousRequested)

    override fun hasNextMediaItem(): Boolean = mediaItemCount > 0

    override fun hasPreviousMediaItem(): Boolean = mediaItemCount > 0

    private companion object {
        val TRANSPORT_COMMANDS = intArrayOf(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_STOP,
        )

        /** These would change the queue or the voice behind the engine's back. */
        val BLOCKED_COMMANDS = intArrayOf(
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
            Player.COMMAND_SEEK_TO_MEDIA_ITEM,
            Player.COMMAND_SEEK_BACK,
            Player.COMMAND_SEEK_FORWARD,
            Player.COMMAND_SET_MEDIA_ITEM,
            Player.COMMAND_CHANGE_MEDIA_ITEMS,
            Player.COMMAND_SET_SPEED_AND_PITCH,
            Player.COMMAND_SET_REPEAT_MODE,
            Player.COMMAND_SET_SHUFFLE_MODE,
        )
    }
}
