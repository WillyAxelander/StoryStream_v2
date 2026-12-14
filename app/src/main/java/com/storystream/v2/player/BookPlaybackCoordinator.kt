package com.storystream.v2.player

import com.storystream.v2.data.db.BookEntity
import com.storystream.v2.data.db.ChapterEntity
import com.storystream.v2.data.db.ChapterSummary
import com.storystream.v2.data.settings.SettingsRepository
import com.storystream.v2.data.storage.BookAudioStorage
import com.storystream.v2.domain.text.SentenceSplitter
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The parts of the library that book playback reads and writes. */
interface BookPlaybackStore {
    suspend fun getBook(bookId: String): BookEntity?

    suspend fun getChapter(chapterId: String): ChapterEntity?

    /** In reading order. */
    suspend fun getChapterSummaries(bookId: String): List<ChapterSummary>

    suspend fun saveProtectedBookmark(
        bookId: String,
        chapterId: String,
        sentenceIndex: Int,
        isContinuation: Boolean = false,
    )

    suspend fun restorePreviousBookmark(bookId: String): Boolean

    suspend fun setBookPlaybackSpeed(bookId: String, speed: Float?)
}

/**
 * Connects library books to the [StreamingTtsEngine]: resuming, moving between chapters and
 * remembering the position. Confined to the same thread as the engine.
 */
class BookPlaybackCoordinator(
    private val bookRepository: BookPlaybackStore,
    private val bookAudioStorage: BookAudioStorage,
    private val settingsRepository: SettingsRepository,
    private val sentenceSplitter: SentenceSplitter,
    private val streamingTtsEngine: StreamingTtsEngine,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private class Loaded(
        val book: BookEntity,
        val chapter: ChapterEntity,
        val totalChapters: Int,
        val sentences: List<String>,
        val offlineFiles: Map<Int, File>,
    )

    private val state: PlaybackState
        get() = streamingTtsEngine.state.value

    /** The latest request to play something wins over one still loading. */
    private var latestRequest = 0

    init {
        // Undispatched, so that no event can be emitted before the subscription exists.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { streamingTtsEngine.bookEvents.collect(::onEvent) }
    }

    /** Resumes at the bookmark, or starts the book. False if there is nothing to read. */
    suspend fun playBook(bookId: String): Boolean {
        // A session on this book is ahead of the bookmark.
        if (state.bookId == bookId && !state.isFinished) {
            streamingTtsEngine.resume()
            return true
        }
        val request = ++latestRequest
        val book = bookRepository.getBook(bookId) ?: return false
        val chapters = bookRepository.getChapterSummaries(bookId)
        val bookmarked = chapters.indexOfFirst { it.id == book.bookmarkChapterId }
        val sentence = if (bookmarked >= 0) book.bookmarkSentenceIndex else 0
        return playFirstReadable(request, bookId, chapters.drop(bookmarked.coerceAtLeast(0)), sentence)
    }

    /** False if the chapter is missing or has no text. */
    suspend fun playChapter(bookId: String, chapterId: String, startSentenceIndex: Int = 0): Boolean {
        val request = ++latestRequest
        val loaded = load(bookId, chapterId) ?: return false
        if (request == latestRequest) start(loaded, startSentenceIndex)
        return true
    }

    suspend fun nextChapter(): Boolean = moveChapter(forward = true, startSentenceIndex = 0)

    suspend fun previousChapter(startAtLastSentence: Boolean = false): Boolean =
        moveChapter(forward = false, startSentenceIndex = if (startAtLastSentence) Int.MAX_VALUE else 0)

    /** On the first sentence of a chapter this goes back to the end of the one before. */
    fun previousSentenceOrChapter() {
        if (state.currentIndex == 0 && state.hasPreviousChapter) {
            scope.launch { previousChapter(startAtLastSentence = true) }
        } else {
            streamingTtsEngine.previousSentence()
        }
    }

    /** Saved with the book during a book session, otherwise as the general speed. */
    fun setSpeedForActiveSession(speed: Float) {
        streamingTtsEngine.setSpeedAndPitch(speed, state.userPitch)
        val bookId = state.bookId
        scope.launch {
            if (bookId != null) {
                bookRepository.setBookPlaybackSpeed(bookId, speed)
            } else {
                settingsRepository.setPlaybackSpeed(speed)
            }
        }
    }

    /** Ends a session on a book, or one chapter of it, that is about to be removed. */
    fun stopIfPlaying(bookId: String, chapterId: String? = null) {
        latestRequest++
        if (state.bookId == bookId && (chapterId == null || state.chapterId == chapterId)) {
            streamingTtsEngine.stop(savePosition = false)
        }
    }

    /** Stops the book first, so that its position cannot overwrite the restored one. */
    suspend fun restorePreviousBookmark(bookId: String): Boolean {
        stopIfPlaying(bookId)
        return bookRepository.restorePreviousBookmark(bookId)
    }

    private suspend fun moveChapter(forward: Boolean, startSentenceIndex: Int): Boolean {
        val bookId = state.bookId ?: return false
        val chapterId = state.chapterId ?: return false
        val request = ++latestRequest
        val chapters = bookRepository.getChapterSummaries(bookId)
        val position = chapters.indexOfFirst { it.id == chapterId }
        if (position < 0) return false
        val candidates =
            if (forward) chapters.drop(position + 1) else chapters.take(position).asReversed()
        return playFirstReadable(request, bookId, candidates, startSentenceIndex)
    }

    /** Skips chapters without text. */
    private suspend fun playFirstReadable(
        request: Int,
        bookId: String,
        candidates: List<ChapterSummary>,
        startSentenceIndex: Int,
    ): Boolean {
        for (candidate in candidates) {
            val loaded = load(bookId, candidate.id) ?: continue
            if (request == latestRequest) start(loaded, startSentenceIndex)
            return true
        }
        return false
    }

    private suspend fun load(bookId: String, chapterId: String): Loaded? {
        val book = bookRepository.getBook(bookId) ?: return null
        val chapter = bookRepository.getChapter(chapterId) ?: return null
        val total = bookRepository.getChapterSummaries(bookId).size
        return withContext(ioDispatcher) {
            val sentences = sentenceSplitter.split(chapter.cleanedText ?: chapter.rawText)
            if (sentences.isEmpty()) return@withContext null
            val files = sentences.indices.mapNotNull { index ->
                bookAudioStorage.findSentenceFile(bookId, chapterId, index)?.let { index to it }
            }
            Loaded(book, chapter, total, sentences, files.toMap())
        }
    }

    private fun start(loaded: Loaded, startSentenceIndex: Int) {
        streamingTtsEngine.startBookChapter(
            bookId = loaded.book.id,
            bookTitle = loaded.book.title,
            chapterId = loaded.chapter.id,
            chapterTitle = loaded.chapter.title,
            chapterOrderIndex = loaded.chapter.orderIndex,
            totalChapters = loaded.totalChapters,
            sentences = loaded.sentences,
            startSentenceIndex = startSentenceIndex,
            offlineFiles = loaded.offlineFiles,
            speedOverride = loaded.book.playbackSpeed,
        )
    }

    private suspend fun onEvent(event: BookSessionEvent) {
        when (event) {
            is BookSessionEvent.PositionMilestone ->
                bookmark(event.bookId, event.chapterId, event.sentenceIndex)
            is BookSessionEvent.ChapterCompleted -> advance(event)
            is BookSessionEvent.PreviousChapterRequested ->
                if (state.chapterId == event.chapterId) previousChapter(startAtLastSentence = true)
        }
    }

    private suspend fun bookmark(
        bookId: String,
        chapterId: String,
        sentenceIndex: Int,
        isContinuation: Boolean = false,
    ) {
        if (!settingsRepository.settingsFlow.first().autoBookmark) return
        // The chapter may have been deleted since the event was sent.
        if (bookRepository.getChapter(chapterId) == null) return
        bookRepository.saveProtectedBookmark(bookId, chapterId, sentenceIndex, isContinuation)
    }

    private suspend fun advance(event: BookSessionEvent.ChapterCompleted) {
        // Nothing moves on if the listener has already chosen something else.
        fun stillThere() = state.chapterId == event.chapterId && state.isFinished

        if (!stillThere()) return
        val request = ++latestRequest
        val chapters = bookRepository.getChapterSummaries(event.bookId)
        val position = chapters.indexOfFirst { it.id == event.chapterId }
        if (position < 0) return
        for (candidate in chapters.drop(position + 1)) {
            val loaded = load(event.bookId, candidate.id) ?: continue
            bookmark(event.bookId, candidate.id, 0, isContinuation = true)
            if (request == latestRequest && stillThere()) start(loaded, 0)
            return
        }
    }
}
