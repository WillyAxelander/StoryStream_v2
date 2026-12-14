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
import com.storystream.v2.data.library.CleanBookResult
import com.storystream.v2.data.pronunciation.PronunciationRepository
import com.storystream.v2.domain.cleaning.CleaningConfig
import com.storystream.v2.domain.cleaning.CleaningRuleId
import com.storystream.v2.domain.cleaning.TextCleaningPipeline
import com.storystream.v2.domain.cleaning.TextDiffEngine
import com.storystream.v2.domain.cleaning.TextDiffResult
import com.storystream.v2.domain.text.SentenceSplitter
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What cleaning the sample chapter with the current settings would do. */
data class CleaningPreview(
    val sampleRawText: String,
    val previewCleanedText: String,
    val previewDiff: TextDiffResult,
    val previewSentenceCount: Int,
)

@OptIn(ExperimentalCoroutinesApi::class)
class CleaningStudioViewModel(
    private val bookId: String,
    private val bookRepository: BookRepository,
    private val cleaningPipeline: TextCleaningPipeline,
    private val sentenceSplitter: SentenceSplitter,
    private val pronunciationRepository: PronunciationRepository,
    /** Stops whatever is using the book's audio, before cleaning can delete it. */
    private val beforeApply: suspend () -> Unit = {},
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    val book: StateFlow<BookEntity?> = bookRepository.observeBook(bookId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val chapters: StateFlow<List<ChapterSummary>> = bookRepository.observeChapters(bookId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _selectedChapterId = MutableStateFlow<String?>(null)
    val selectedChapterId: StateFlow<String?> = _selectedChapterId.asStateFlow()

    private val _config = MutableStateFlow(CleaningConfig())
    val config: StateFlow<CleaningConfig> = _config.asStateFlow()

    private val sampleRawText = _selectedChapterId.mapLatest { id ->
        id?.let { bookRepository.getChapter(it) }?.rawText
    }

    /** The global and per-book substitutions that are switched on. */
    private val pronunciationRules = pronunciationRepository.observeRulesForBook(bookId)
        .map { rules -> rules.filter { it.isEnabled } }

    val activeRuleCount: StateFlow<Int> = pronunciationRules
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Null until there is a sample chapter. */
    val preview: StateFlow<CleaningPreview?> =
        combine(sampleRawText, _config, pronunciationRules) { raw, config, rules ->
            raw to config.copy(pronunciationRules = rules)
        }
        .mapLatest { (raw, config) ->
            if (raw == null) return@mapLatest null
            withContext(computeDispatcher) {
                val cleaned = cleaningPipeline.clean(raw, config)
                CleaningPreview(
                    sampleRawText = raw,
                    previewCleanedText = cleaned,
                    previewDiff = TextDiffEngine.diff(raw, cleaned),
                    previewSentenceCount = sentenceSplitter.split(cleaned).size,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    var changesOnly by mutableStateOf(true)
        private set
    var overwriteManualEdits by mutableStateOf(false)
        private set
    var isApplying by mutableStateOf(false)
        private set
    var snackbarMessage by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch {
            // Also moves on if the sample chapter is removed.
            chapters.collect { list ->
                if (list.isNotEmpty() && list.none { it.id == _selectedChapterId.value }) {
                    _selectedChapterId.value = list.first().id
                }
            }
        }
    }

    fun selectChapter(chapterId: String) {
        _selectedChapterId.value = chapterId
    }

    fun toggleRule(rule: CleaningRuleId) = _config.update { it.toggleRule(rule) }

    fun adjustTrimStart(delta: Int) = _config.update { it.adjustTrimStart(delta) }

    fun adjustTrimEnd(delta: Int) = _config.update { it.adjustTrimEnd(delta) }

    fun resetRulesToDefaults() = _config.update { it.withDefaultRules() }

    fun toggleChangesOnly() {
        changesOnly = !changesOnly
    }

    fun updateOverwriteManualEdits(overwrite: Boolean) {
        overwriteManualEdits = overwrite
    }

    fun applyToBook(onApplied: (CleanBookResult) -> Unit = {}) {
        if (isApplying) return
        isApplying = true
        val appliedConfig = _config.value
        val overwrite = overwriteManualEdits
        viewModelScope.launch {
            try {
                // Leaving the screen must not stop this between the database and the audio files.
                val result = withContext(NonCancellable) {
                    beforeApply()
                    // Read afresh, so an early tap cannot apply before the rules have loaded.
                    val rules = pronunciationRepository.getEnabledRules(bookId)
                    bookRepository.applyCleaningToBook(
                        bookId,
                        appliedConfig.copy(pronunciationRules = rules),
                        overwrite,
                    )
                }
                snackbarMessage = applyResultMessage(result)
                onApplied(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                snackbarMessage = "Cleaning failed: ${e.message}"
            } finally {
                isApplying = false
            }
        }
    }

    fun removeEmptyChapters() {
        if (isApplying) return
        viewModelScope.launch {
            val count = withContext(NonCancellable) { bookRepository.removeEmptyChapters(bookId) }
            snackbarMessage = removedEmptyMessage(count)
        }
    }

    fun onSnackbarShown() {
        snackbarMessage = null
    }

    companion object {
        fun factory(bookId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as StoryStreamApplication).container
                val coordinator = container.bookPlaybackCoordinator
                val generationManager = container.offlineGenerationManager
                CleaningStudioViewModel(
                    bookId = bookId,
                    bookRepository = container.bookRepository,
                    cleaningPipeline = container.textCleaningPipeline,
                    sentenceSplitter = container.sentenceSplitter,
                    pronunciationRepository = container.pronunciationRepository,
                    beforeApply = {
                        // Both are confined to the main thread.
                        withContext(Dispatchers.Main.immediate) {
                            coordinator.stopIfPlaying(bookId)
                            generationManager.cancelBook(bookId).join()
                        }
                    },
                )
            }
        }
    }
}
