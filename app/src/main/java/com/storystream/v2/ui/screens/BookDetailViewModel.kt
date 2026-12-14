package com.storystream.v2.ui.screens

import android.net.Uri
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
import com.storystream.v2.data.db.ChapterAudioStatus
import com.storystream.v2.data.db.ChapterSummary
import com.storystream.v2.data.generation.GenerationProgress
import com.storystream.v2.data.generation.OfflineGenerationManager
import com.storystream.v2.data.library.BookRepository
import com.storystream.v2.data.storage.LiveCacheManager
import com.storystream.v2.data.tts.AudioFormat
import com.storystream.v2.domain.export.AudioExportManager
import com.storystream.v2.domain.importer.ImportedChapter
import com.storystream.v2.domain.splitter.RegexChapterSplitter
import com.storystream.v2.domain.splitter.SplitChapterPreview
import com.storystream.v2.player.BookPlaybackCoordinator
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The chapter being split, with the text as it is read now. */
data class SplitTarget(val chapterId: String, val title: String, val text: String)

class BookDetailViewModel(
    private val bookId: String,
    private val bookRepository: BookRepository,
    private val coordinator: BookPlaybackCoordinator,
    private val generationManager: OfflineGenerationManager,
    val chapterSplitter: RegexChapterSplitter,
    private val exportManager: AudioExportManager,
) : ViewModel() {
    var splitTarget by mutableStateOf<SplitTarget?>(null)
        private set

    var isExporting by mutableStateOf(false)
        private set

    fun suggestedExportName(title: String): String = exportManager.suggestedFileName(title)

    /** A null [chapterId] exports the whole book. */
    fun exportAudio(chapterId: String?, destination: Uri) {
        if (isExporting) return
        isExporting = true
        viewModelScope.launch {
            val result = if (chapterId == null) {
                exportManager.exportBook(bookId, destination)
            } else {
                exportManager.exportChapter(bookId, chapterId, destination)
            }
            isExporting = false
            snackbarMessage = result.fold(
                onSuccess = { summary ->
                    val size = LiveCacheManager.formatBytes(summary.bytesWritten)
                    // The file was offered as .mp3 before the format of the audio was known.
                    val note = if (summary.format == AudioFormat.MP3) "" else " (${summary.format.name} audio)"
                    "Exported $size$note"
                },
                onFailure = { it.message ?: "Could not export the audio" },
            )
        }
    }

    val book: StateFlow<BookEntity?> = bookRepository.observeBook(bookId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val chapters: StateFlow<List<ChapterSummary>> = bookRepository.observeChapters(bookId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val generationProgress: StateFlow<GenerationProgress> = generationManager.progress

    var snackbarMessage by mutableStateOf<String?>(null)
        private set

    private var playJob: Job? = null

    /** Resumes at the bookmark, or starts the book. */
    fun playBook(onOpenedPlayer: () -> Unit) = play(onOpenedPlayer) { coordinator.playBook(bookId) }

    fun playChapter(chapterId: String, onOpenedPlayer: () -> Unit) =
        play(onOpenedPlayer) { coordinator.playChapter(bookId, chapterId) }

    /** The latest request wins, so a quick second tap cannot be overtaken by the first. */
    private fun play(onOpenedPlayer: () -> Unit, start: suspend () -> Boolean) {
        playJob?.cancel()
        playJob = viewModelScope.launch {
            if (start()) onOpenedPlayer() else snackbarMessage = "This chapter has no text to read."
        }
    }

    fun generateAll() {
        val missing = chapters.value.filter { it.audioStatus != ChapterAudioStatus.READY }.map { it.id }
        generationManager.enqueueChapters(bookId, missing)
    }

    fun generateChapter(chapterId: String) = generationManager.enqueueChapters(bookId, listOf(chapterId))

    fun requestStopGeneration() = generationManager.requestStop()

    fun dismissGenerationError() = generationManager.clearError()

    fun restorePreviousBookmark() {
        viewModelScope.launch {
            snackbarMessage = if (coordinator.restorePreviousBookmark(bookId)) {
                "Previous bookmark restored"
            } else {
                "There is no previous bookmark to restore"
            }
        }
    }

    fun onSnackbarShown() {
        snackbarMessage = null
    }

    fun renameBook(newTitle: String) {
        viewModelScope.launch { bookRepository.renameBook(bookId, newTitle) }
    }

    fun deleteChapterAudio(chapterId: String) {
        viewModelScope.launch {
            generationManager.cancelChapter(chapterId).join()
            bookRepository.deleteChapterAudio(bookId, chapterId)
        }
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

    fun removeEmptyChapters() {
        viewModelScope.launch {
            snackbarMessage = removedEmptyMessage(bookRepository.removeEmptyChapters(bookId))
        }
    }

    fun openSplit(chapterId: String) {
        viewModelScope.launch {
            val chapter = bookRepository.getChapter(chapterId) ?: return@launch
            splitTarget = SplitTarget(chapter.id, chapter.title, chapter.cleanedText ?: chapter.rawText)
        }
    }

    fun closeSplit() {
        splitTarget = null
    }

    fun splitChapter(parts: List<SplitChapterPreview>) {
        // Clearing the target first makes a second tap do nothing.
        val chapterId = splitTarget?.chapterId ?: return
        splitTarget = null
        viewModelScope.launch {
            coordinator.stopIfPlaying(bookId, chapterId)
            generationManager.cancelChapter(chapterId).join()
            val count = bookRepository.splitChapter(
                bookId,
                chapterId,
                parts.map { ImportedChapter(it.title, it.body) },
            )
            snackbarMessage = if (count > 0) "Split into $count chapters" else "The chapter could not be split"
        }
    }

    fun deleteChapter(chapterId: String) {
        viewModelScope.launch {
            coordinator.stopIfPlaying(bookId, chapterId)
            generationManager.cancelChapter(chapterId).join()
            bookRepository.deleteChapter(bookId, chapterId)
        }
    }

    fun archiveBook(onDone: () -> Unit) {
        viewModelScope.launch {
            coordinator.stopIfPlaying(bookId)
            generationManager.cancelBook(bookId).join()
            bookRepository.archiveBook(bookId)
            onDone()
        }
    }

    fun deleteBook(onDone: () -> Unit) {
        viewModelScope.launch {
            coordinator.stopIfPlaying(bookId)
            generationManager.cancelBook(bookId).join()
            bookRepository.deleteBook(bookId)
            onDone()
        }
    }

    companion object {
        fun factory(bookId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as StoryStreamApplication).container
                BookDetailViewModel(
                    bookId,
                    container.bookRepository,
                    container.bookPlaybackCoordinator,
                    container.offlineGenerationManager,
                    RegexChapterSplitter(container.sentenceSplitter),
                    container.audioExportManager,
                )
            }
        }
    }
}
