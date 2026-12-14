package com.storystream.v2.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.storystream.v2.StoryStreamApplication
import com.storystream.v2.data.db.BookEntity
import com.storystream.v2.data.db.ChapterSummary
import com.storystream.v2.data.library.BookRepository
import com.storystream.v2.player.StreamingTtsEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BookDetailViewModel(
    private val bookId: String,
    private val bookRepository: BookRepository,
    private val streamingTtsEngine: StreamingTtsEngine,
) : ViewModel() {
    val book: StateFlow<BookEntity?> = bookRepository.observeBook(bookId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val chapters: StateFlow<List<ChapterSummary>> = bookRepository.observeChapters(bookId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var snackbarMessage by mutableStateOf<String?>(null)
        private set

    private var playJob: Job? = null

    /** Plays the bookmarked chapter from its start, or the first chapter. */
    fun playBook(onOpenedPlayer: () -> Unit) = play(onOpenedPlayer) {
        val bookmarkId = bookRepository.observeBook(bookId).first()?.bookmarkChapterId
        startChapter(bookRepository.observeChapters(bookId).first(), bookmarkId)?.id
    }

    fun playChapter(chapterId: String, onOpenedPlayer: () -> Unit) = play(onOpenedPlayer) { chapterId }

    /** The latest request wins, so a quick second tap cannot be overtaken by the first. */
    private fun play(onOpenedPlayer: () -> Unit, chapterId: suspend () -> String?) {
        playJob?.cancel()
        playJob = viewModelScope.launch {
            val chapter = chapterId()?.let { bookRepository.getChapter(it) } ?: return@launch
            val text = chapter.cleanedText ?: chapter.rawText
            if (text.isBlank()) {
                snackbarMessage = "This chapter has no text to read."
                return@launch
            }
            val bookTitle = bookRepository.observeBook(bookId).first()?.title
            val title = listOfNotNull(chapter.title, bookTitle).joinToString(" · ")
            streamingTtsEngine.startSession(title, text)
            onOpenedPlayer()
        }
    }

    fun onSnackbarShown() {
        snackbarMessage = null
    }

    fun renameBook(newTitle: String) {
        viewModelScope.launch { bookRepository.renameBook(bookId, newTitle) }
    }

    fun deleteChapterAudio(chapterId: String) {
        viewModelScope.launch { bookRepository.deleteChapterAudio(bookId, chapterId) }
    }

    fun clearFinishedChaptersAudio() {
        viewModelScope.launch {
            val count = bookRepository.clearFinishedChaptersAudio(bookId)
            snackbarMessage = when (count) {
                0 -> "No finished chapter audio to clear"
                1 -> "Cleared audio for 1 finished chapter"
                else -> "Cleared audio for $count finished chapters"
            }
        }
    }

    fun deleteChapter(chapterId: String) {
        viewModelScope.launch { bookRepository.deleteChapter(bookId, chapterId) }
    }

    fun archiveBook(onDone: () -> Unit) {
        viewModelScope.launch {
            bookRepository.archiveBook(bookId)
            onDone()
        }
    }

    fun deleteBook(onDone: () -> Unit) {
        viewModelScope.launch {
            bookRepository.deleteBook(bookId)
            onDone()
        }
    }

    companion object {
        fun factory(bookId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as StoryStreamApplication).container
                BookDetailViewModel(bookId, container.bookRepository, container.streamingTtsEngine)
            }
        }
    }
}
