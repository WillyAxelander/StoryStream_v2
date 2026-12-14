package com.storystream.v2.ui.screens

import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.storystream.v2.StoryStreamApplication
import com.storystream.v2.data.settings.AppSettings
import com.storystream.v2.data.settings.SettingsRepository
import com.storystream.v2.overlay.SubtitleOverlayController
import com.storystream.v2.player.BookPlaybackCoordinator
import com.storystream.v2.player.PlaybackState
import com.storystream.v2.player.StreamingTtsEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class PlayerViewModel(
    private val engine: StreamingTtsEngine,
    private val settingsRepository: SettingsRepository,
    private val coordinator: BookPlaybackCoordinator,
    private val subtitleOverlay: SubtitleOverlayController,
) : ViewModel() {
    val playback: StateFlow<PlaybackState> = engine.state

    val subtitlesVisible: StateFlow<Boolean> = subtitleOverlay.isVisible

    fun canShowSubtitles(): Boolean = subtitleOverlay.hasPermission()

    fun subtitlePermissionIntent(): Intent = subtitleOverlay.createPermissionIntent()

    fun showSubtitles() = subtitleOverlay.show()

    fun hideSubtitles() = subtitleOverlay.hide()

    var fontSizeSp by mutableFloatStateOf(AppSettings.DEFAULT_READER_FONT_SIZE_SP)
        private set

    /** The sentence the "Undo jump" pill offers to return to; null while the pill is hidden. */
    var undoOrigin by mutableStateOf<Int?>(null)
        private set

    private var hideUndo: Job? = null

    init {
        viewModelScope.launch {
            settingsRepository.settingsFlow
                .map { it.readerFontSizeSp }
                .distinctUntilChanged()
                .collect { fontSizeSp = it }
        }
        viewModelScope.launch {
            engine.state
                .map { it.jumpHistory }
                .distinctUntilChanged()
                // The first value is the history from before this screen, not a new jump.
                .drop(1)
                .collect { showUndo(it.lastOrNull()) }
        }
    }

    fun togglePlayPause() = engine.togglePlayPause()

    fun previous() = coordinator.previousSentenceOrChapter()

    fun next() = engine.nextSentence()

    fun previousChapter() {
        viewModelScope.launch { coordinator.previousChapter() }
    }

    fun nextChapter() {
        viewModelScope.launch { coordinator.nextChapter() }
    }

    fun jumpToSentence(index: Int) = engine.jumpToSentence(index)

    fun undoJump() = engine.undoLastJump()

    fun dismissUndo() = showUndo(null)

    /** Applied at once; call [saveSpeed] when the adjustment is done. */
    fun setSpeed(speed: Float) = engine.setSpeedAndPitch(speed, AppSettings.DEFAULT_PLAYBACK_PITCH)

    fun saveSpeed() = coordinator.setSpeedForActiveSession(engine.state.value.userSpeed)

    fun setFontSize(sizeSp: Float) {
        fontSizeSp = sizeSp.coerceIn(AppSettings.READER_FONT_SIZE_RANGE)
    }

    fun saveFontSize() {
        val size = fontSizeSp
        viewModelScope.launch { settingsRepository.setReaderFontSizeSp(size) }
    }

    fun resetDefaults() {
        engine.setSpeedAndPitch(AppSettings.DEFAULT_PLAYBACK_SPEED, AppSettings.DEFAULT_PLAYBACK_PITCH)
        setFontSize(AppSettings.DEFAULT_READER_FONT_SIZE_SP)
        saveSpeed()
        saveFontSize()
    }

    private fun showUndo(origin: Int?) {
        hideUndo?.cancel()
        undoOrigin = origin
        if (origin == null) return
        hideUndo = viewModelScope.launch {
            delay(UNDO_VISIBLE_MILLIS)
            undoOrigin = null
        }
    }

    companion object {
        private const val UNDO_VISIBLE_MILLIS = 8_000L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as StoryStreamApplication).container
                PlayerViewModel(
                    container.streamingTtsEngine,
                    container.settingsRepository,
                    container.bookPlaybackCoordinator,
                    container.subtitleOverlayController,
                )
            }
        }
    }
}
