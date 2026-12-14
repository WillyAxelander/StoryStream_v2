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
import com.storystream.v2.data.db.BookSummary
import com.storystream.v2.data.generation.OfflineGenerationManager
import com.storystream.v2.player.BookPlaybackCoordinator
import com.storystream.v2.data.library.BookRepository
import com.storystream.v2.data.library.LibrarySortOrder
import com.storystream.v2.domain.importer.BookFileImporter
import com.storystream.v2.domain.importer.BookImportException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val bookRepository: BookRepository,
    private val bookFileImporter: BookFileImporter,
    private val coordinator: BookPlaybackCoordinator,
    private val generationManager: OfflineGenerationManager,
) : ViewModel() {
    private val _sortOrder = MutableStateFlow(LibrarySortOrder.LAST_UPDATED)
    val sortOrder: StateFlow<LibrarySortOrder> = _sortOrder.asStateFlow()

    private val _showArchived = MutableStateFlow(false)
    val showArchived: StateFlow<Boolean> = _showArchived.asStateFlow()

    /** Null until the first load, so that the empty state does not flash. */
    val books: StateFlow<List<BookSummary>?> =
        combine(_showArchived, _sortOrder, ::Pair)
            .flatMapLatest { (archived, order) -> bookRepository.observeBooks(archived, order) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val totalAudioBytes: StateFlow<Long> = bookRepository.observeTotalLibraryAudioBytes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    var isImporting by mutableStateOf(false)
        private set
    var snackbarMessage by mutableStateOf<String?>(null)
        private set

    fun setSortOrder(order: LibrarySortOrder) {
        _sortOrder.value = order
    }

    fun setShowArchived(show: Boolean) {
        _showArchived.value = show
    }

    /** One import at a time. [onImported] receives the new book's ID. */
    fun onImportUri(uri: Uri, onImported: (String) -> Unit) {
        if (isImporting) return
        isImporting = true
        viewModelScope.launch {
            try {
                onImported(bookFileImporter.importFromUri(uri).bookId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: BookImportException) {
                snackbarMessage = e.message
            } catch (e: Exception) {
                snackbarMessage = "Could not import that file."
            } finally {
                isImporting = false
            }
        }
    }

    fun onSnackbarShown() {
        snackbarMessage = null
    }

    fun renameBook(bookId: String, newTitle: String) {
        viewModelScope.launch { bookRepository.renameBook(bookId, newTitle) }
    }

    fun archiveBook(bookId: String) {
        viewModelScope.launch {
            release(bookId)
            bookRepository.archiveBook(bookId)
        }
    }

    fun deleteBook(bookId: String) {
        viewModelScope.launch {
            release(bookId)
            bookRepository.deleteBook(bookId)
        }
    }

    /** Stops playback and generation of a book before its files are removed. */
    private suspend fun release(bookId: String) {
        coordinator.stopIfPlaying(bookId)
        generationManager.cancelBook(bookId).join()
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as StoryStreamApplication).container
                LibraryViewModel(
                    container.bookRepository,
                    container.bookFileImporter,
                    container.bookPlaybackCoordinator,
                    container.offlineGenerationManager,
                )
            }
        }
    }
}
