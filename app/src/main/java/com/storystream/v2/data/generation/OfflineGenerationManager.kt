package com.storystream.v2.data.generation

import com.storystream.v2.data.db.ChapterAudioStatus
import com.storystream.v2.data.settings.SettingsRepository
import com.storystream.v2.data.storage.BookAudioStorage
import com.storystream.v2.data.tts.KokoroClient
import com.storystream.v2.domain.text.SentenceSplitter
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Generates offline audio one chapter, and one Kokoro request, at a time.
 *
 * Not thread safe: [scope] must have a single-threaded dispatcher (the main thread in the app), and
 * the public functions must be called on that thread.
 */
class OfflineGenerationManager(
    private val bookStore: GenerationBookStore,
    private val audioStorage: BookAudioStorage,
    private val kokoroClient: KokoroClient,
    private val settingsRepository: SettingsRepository,
    private val sentenceSplitter: SentenceSplitter,
    private val foregroundController: GenerationForegroundController,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private data class Item(val bookId: String, val chapterId: String)

    private val queue = ArrayDeque<Item>()
    private var active: Item? = null
    private var worker: Job? = null

    /** Removes what a cancelled chapter left behind; the next worker waits for it. */
    private var cleanup: Job? = null

    /** Keeps status writes in the order they were decided in. */
    private val statusLock = Mutex()

    private val _progress = MutableStateFlow(GenerationProgress())
    val progress: StateFlow<GenerationProgress> = _progress.asStateFlow()

    init {
        scope.launch { statusLock.withLock { bookStore.resetInterruptedGeneration() } }
    }

    /** Also withdraws a pending "stop after chapter". */
    fun enqueueChapters(bookId: String, chapterIds: List<String>) {
        val known = queue.mapTo(mutableSetOf()) { it.chapterId }
        active?.let { known += it.chapterId }
        val added = chapterIds.distinct().filterNot { it in known }
        if (added.isEmpty()) return

        added.forEach { queue.addLast(Item(bookId, it)) }
        val starting = worker == null
        _progress.update {
            it.copy(
                isRunning = true,
                bookId = if (starting) bookId else it.bookId,
                queuedChapterIds = queuedIds(),
                isSoftStopRequested = false,
                lastError = null,
            )
        }
        scope.launch {
            statusLock.withLock {
                added.filter { id -> queue.any { it.chapterId == id } }.forEach {
                    bookStore.updateChapterAudioState(it, ChapterAudioStatus.QUEUED, 0, 0L)
                }
            }
        }
        if (starting) {
            // Called straight from the user's tap, while a foreground service may still be started.
            foregroundController.start(PREPARING_TITLE, "", 0, 0)
            startWorker()
        } else {
            notifyProgress()
        }
    }

    /** The first call lets the current chapter finish; the second aborts it. */
    fun requestStop() {
        if (worker == null) return
        if (_progress.value.isSoftStopRequested) {
            abort()
            return
        }
        val dropped = queue.toList()
        queue.clear()
        _progress.update { it.copy(isSoftStopRequested = true, queuedChapterIds = emptyList()) }
        notifyProgress()
        scope.launch { resetStatus(dropped) }
    }

    /** Stops at once, discarding the partial chapter. */
    fun abort() {
        cancelMatching { true }
    }

    /** Join the result before deleting the book, so that no late write brings its files back. */
    fun cancelBook(bookId: String): Job = cancelMatching { it.bookId == bookId }

    /** Like [cancelBook], for one chapter. */
    fun cancelChapter(chapterId: String): Job = cancelMatching { it.chapterId == chapterId }

    fun clearError() {
        _progress.update { it.copy(lastError = null) }
    }

    private fun cancelMatching(matches: (Item) -> Boolean): Job {
        val dropped = queue.filter(matches)
        queue.removeAll(dropped.toSet())
        val aborted = active?.takeIf(matches)
        if (dropped.isEmpty() && aborted == null) return cleanup ?: Job().apply { complete() }

        val cancelled = if (aborted != null) worker else null
        if (cancelled != null) {
            worker = null
            active = null
            cancelled.cancel()
        }

        val prior = cleanup
        val job = scope.launch(start = CoroutineStart.LAZY) {
            prior?.join()
            cancelled?.join()
            if (aborted != null) deleteAudio(aborted)
            resetStatus(dropped + listOfNotNull(aborted))
        }
        cleanup = job
        job.start()

        when {
            cancelled == null -> {
                _progress.update { it.copy(queuedChapterIds = queuedIds()) }
                if (worker != null) notifyProgress()
            }
            queue.isEmpty() -> goIdle()
            else -> startWorker()
        }
        return job
    }

    private fun startWorker() {
        val job = scope.launch(start = CoroutineStart.LAZY) { runQueue() }
        worker = job
        job.start()
    }

    private suspend fun runQueue() {
        cleanup?.join()
        while (true) {
            val item = queue.removeFirstOrNull() ?: break
            active = item
            try {
                generate(item)
                active = null
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                fail(item, error)
            }
        }
        goIdle()
    }

    private suspend fun generate(item: Item) {
        val book = bookStore.getBook(item.bookId) ?: return
        val chapter = bookStore.getChapter(item.chapterId) ?: return
        val sentences = withContext(ioDispatcher) {
            sentenceSplitter.split(chapter.cleanedText ?: chapter.rawText)
        }
        _progress.update {
            it.copy(
                bookId = item.bookId,
                bookTitle = book.title,
                currentChapterId = item.chapterId,
                currentChapterTitle = chapter.title,
                completedSentences = 0,
                totalSentences = sentences.size,
                queuedChapterIds = queuedIds(),
            )
        }
        notifyProgress()
        setStatus(item, ChapterAudioStatus.GENERATING, 0, sizeOf(item))

        sentences.forEachIndexed { index, sentence ->
            val exists = withContext(ioDispatcher) {
                audioStorage.findSentenceFile(item.bookId, item.chapterId, index) != null
            }
            if (!exists) {
                val settings = settingsRepository.settingsFlow.first()
                val audio = kokoroClient.synthesize(
                    sentence,
                    settings.primaryServerUrl,
                    settings.fallbackServerUrl,
                )
                withContext(ioDispatcher) {
                    audioStorage.saveSentenceAudio(item.bookId, item.chapterId, index, audio)
                }
            }
            setStatus(item, ChapterAudioStatus.GENERATING, index + 1, sizeOf(item))
            _progress.update { it.copy(completedSentences = index + 1) }
            notifyProgress()
        }

        // Audio can be cleared from the library while the chapter is still being generated.
        val complete = withContext(ioDispatcher) {
            sentences.indices.all { audioStorage.findSentenceFile(item.bookId, item.chapterId, it) != null }
        }
        if (complete) {
            setStatus(item, ChapterAudioStatus.READY, sentences.size, sizeOf(item))
        } else {
            deleteAudio(item)
            setStatus(item, ChapterAudioStatus.NONE, 0, 0L)
        }
    }

    /** The server is likely unreachable, so the rest of the queue is dropped too. */
    private suspend fun fail(item: Item, error: Exception) {
        val dropped = listOf(item) + queue
        queue.clear()
        active = null
        _progress.update {
            it.copy(queuedChapterIds = emptyList(), lastError = error.message ?: "Could not generate audio")
        }
        deleteAudio(item)
        resetStatus(dropped)
    }

    private fun goIdle() {
        worker = null
        active = null
        _progress.value = GenerationProgress(lastError = _progress.value.lastError)
        foregroundController.stop()
    }

    private suspend fun setStatus(item: Item, status: ChapterAudioStatus, sentences: Int, bytes: Long) {
        statusLock.withLock { bookStore.updateChapterAudioState(item.chapterId, status, sentences, bytes) }
    }

    /** Skips chapters that have been queued again in the meantime. */
    private suspend fun resetStatus(items: List<Item>) {
        statusLock.withLock {
            items
                .filterNot { it == active || it in queue }
                .forEach { bookStore.updateChapterAudioState(it.chapterId, ChapterAudioStatus.NONE, 0, 0L) }
        }
    }

    private suspend fun deleteAudio(item: Item) = withContext(ioDispatcher) {
        audioStorage.deleteChapterAudio(item.bookId, item.chapterId)
    }

    private suspend fun sizeOf(item: Item): Long = withContext(ioDispatcher) {
        audioStorage.chapterAudioSizeBytes(item.bookId, item.chapterId)
    }

    private fun queuedIds(): List<String> = queue.map { it.chapterId }

    private fun notifyProgress() {
        val now = _progress.value
        // Nothing to show until the first chapter has been loaded.
        if (now.currentChapterId == null) return
        val position = "Sentence ${now.completedSentences} of ${now.totalSentences}"
        val queued = now.queuedChapterIds.size
        val body = when {
            now.isSoftStopRequested -> "Finishing current chapter… · $position"
            queued > 0 -> "$position · $queued queued"
            else -> position
        }
        foregroundController.update(
            now.currentChapterTitle,
            body,
            now.completedSentences,
            now.totalSentences,
            now.isSoftStopRequested,
        )
    }

    private companion object {
        const val PREPARING_TITLE = "Preparing offline audio"
    }
}
