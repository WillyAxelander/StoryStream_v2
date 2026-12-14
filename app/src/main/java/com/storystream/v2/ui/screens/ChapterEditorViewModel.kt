package com.storystream.v2.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.storystream.v2.StoryStreamApplication
import com.storystream.v2.data.db.ChapterAudioStatus
import com.storystream.v2.data.db.ChapterEntity
import com.storystream.v2.data.library.BookRepository
import com.storystream.v2.domain.cleaning.TextDiffEngine
import com.storystream.v2.domain.cleaning.TextDiffResult
import com.storystream.v2.domain.text.SentenceSplitter
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class ChapterEditorViewModel(
    private val bookId: String,
    private val chapterId: String,
    private val bookRepository: BookRepository,
    private val sentenceSplitter: SentenceSplitter,
    /** Stops whatever is using the chapter's audio, before a change of sentences deletes it. */
    private val beforeAudioRemoval: suspend () -> Unit = {},
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    var isLoading by mutableStateOf(true)
        private set
    var isMissing by mutableStateOf(false)
        private set
    var chapterTitle by mutableStateOf("")
        private set
    var rawText by mutableStateOf("")
        private set
    var editedText by mutableStateOf("")
        private set
    private var savedText by mutableStateOf("")
    var hasOfflineAudio by mutableStateOf(false)
        private set
    var isManuallyEdited by mutableStateOf(false)
        private set
    var isSaving by mutableStateOf(false)
        private set
    var snackbarMessage by mutableStateOf<String?>(null)
        private set

    val hasUnsavedChanges: Boolean get() = editedText != savedText

    val canResetToRaw: Boolean get() = isManuallyEdited || savedText != rawText || editedText != rawText

    /** Only computed while it is being shown. */
    val compareDiff: StateFlow<TextDiffResult?> = snapshotFlow { rawText to editedText }
        .mapLatest { (raw, edited) -> withContext(computeDispatcher) { TextDiffEngine.diff(raw, edited) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

    /** Only computed while it is being shown. */
    val previewSentences: StateFlow<List<String>?> = snapshotFlow { editedText }
        .mapLatest { text -> withContext(computeDispatcher) { sentenceSplitter.split(text) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

    init {
        viewModelScope.launch {
            val chapter = bookRepository.getChapter(chapterId)?.takeIf { it.bookId == bookId }
            if (chapter == null) {
                isMissing = true
            } else {
                show(chapter)
                editedText = savedText
            }
            isLoading = false
        }
    }

    fun onTextChange(text: String) {
        editedText = text
    }

    fun save(onSaved: () -> Unit = {}) {
        val text = editedText
        write(failure = "Could not save", newText = text, onDone = onSaved) {
            bookRepository.saveManualChapterEdit(bookId, chapterId, text)
        }
    }

    fun resetToRaw() {
        write(failure = "Could not reset", newText = rawText, onDone = { editedText = rawText }) {
            bookRepository.resetChapterToRaw(bookId, chapterId)
        }
    }

    fun onSnackbarShown() {
        snackbarMessage = null
    }

    private fun write(failure: String, newText: String, onDone: () -> Unit, change: suspend () -> Unit) {
        if (isSaving || isLoading || isMissing) return
        isSaving = true
        val oldText = savedText
        viewModelScope.launch {
            try {
                // Leaving the screen must not stop this between the database and the audio files.
                val updated = withContext(NonCancellable) {
                    val sentencesChange = withContext(computeDispatcher) {
                        sentenceSplitter.split(oldText) != sentenceSplitter.split(newText)
                    }
                    if (sentencesChange) beforeAudioRemoval()
                    change()
                    bookRepository.getChapter(chapterId)
                }
                if (updated != null) show(updated)
                onDone()
                snackbarMessage = "Saved"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                snackbarMessage = "$failure: ${e.message}"
            } finally {
                isSaving = false
            }
        }
    }

    /** Takes over what is stored, leaving the text being edited alone. */
    private fun show(chapter: ChapterEntity) {
        chapterTitle = chapter.title
        rawText = chapter.rawText
        savedText = chapter.cleanedText ?: chapter.rawText
        hasOfflineAudio = chapter.audioStatus == ChapterAudioStatus.READY || chapter.audioSizeBytes > 0
        isManuallyEdited = chapter.isManuallyEdited
    }

    companion object {
        fun factory(bookId: String, chapterId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as StoryStreamApplication).container
                val coordinator = container.bookPlaybackCoordinator
                val generationManager = container.offlineGenerationManager
                ChapterEditorViewModel(
                    bookId = bookId,
                    chapterId = chapterId,
                    bookRepository = container.bookRepository,
                    sentenceSplitter = container.sentenceSplitter,
                    beforeAudioRemoval = {
                        // Both are confined to the main thread.
                        withContext(Dispatchers.Main.immediate) {
                            coordinator.stopIfPlaying(bookId, chapterId)
                            generationManager.cancelChapter(chapterId).join()
                        }
                    },
                )
            }
        }
    }
}
