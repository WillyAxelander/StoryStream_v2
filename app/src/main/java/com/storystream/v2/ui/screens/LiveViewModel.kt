package com.storystream.v2.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.storystream.v2.StoryStreamApplication
import com.storystream.v2.domain.cleaning.PronunciationApplier
import com.storystream.v2.domain.cleaning.PronunciationRule
import com.storystream.v2.domain.text.QuickTextCleaner
import com.storystream.v2.player.PlaybackState
import com.storystream.v2.player.StreamingTtsEngine
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class LiveViewModel(
    private val engine: StreamingTtsEngine,
    private val savedState: SavedStateHandle,
    private val globalRules: suspend () -> List<PronunciationRule>,
) : ViewModel() {
    val playback: StateFlow<PlaybackState> = engine.state

    var text by mutableStateOf(savedState[KEY_TEXT] ?: "")
        private set

    /** The text of the session started from this screen. */
    private var playedText by mutableStateOf<String?>(savedState[KEY_PLAYED])

    /** True if the box holds something other than what is being read. */
    private val hasNewText: Boolean
        get() = text.isNotBlank() && text != playedText

    fun onTextChange(value: String) {
        text = value
        save(KEY_TEXT, value)
    }

    /** Tidies the box and applies the global pronunciation rules, so the result is there to see. */
    fun onClean() {
        val source = text
        viewModelScope.launch {
            val cleaned = PronunciationApplier.apply(QuickTextCleaner.clean(source), globalRules())
            // Typing since the tap wins.
            if (text == source) onTextChange(cleaned)
        }
    }

    /** Pauses or resumes, or starts reading if the box holds new text. */
    fun onPlayPause() {
        val state = engine.state.value
        if (!state.isPlaying && (hasNewText || !state.isActive)) {
            if (text.isBlank()) return
            playedText = text
            save(KEY_PLAYED, text)
            engine.startSession(titleOf(text), text)
        } else {
            engine.togglePlayPause()
        }
    }

    fun previous() = engine.previousSentence()

    fun next() = engine.nextSentence()

    fun stop() = engine.stop()

    /** Long texts are not saved: the saved state of an activity has a small size limit. */
    private fun save(key: String, value: String) {
        if (value.length <= MAX_SAVED_CHARS) savedState[key] = value else savedState.remove<String>(key)
    }

    private fun titleOf(text: String): String {
        val line = text.lineSequence().map(String::trim).first { it.isNotEmpty() }
        return if (line.length <= MAX_TITLE_CHARS) line else line.take(MAX_TITLE_CHARS).trimEnd() + "…"
    }

    companion object {
        private const val KEY_TEXT = "quick_read_text"
        private const val KEY_PLAYED = "quick_read_played_text"
        private const val MAX_SAVED_CHARS = 50_000
        private const val MAX_TITLE_CHARS = 40

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as StoryStreamApplication).container
                LiveViewModel(container.streamingTtsEngine, createSavedStateHandle()) {
                    container.pronunciationRepository.getEnabledRules()
                }
            }
        }
    }
}
