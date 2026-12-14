package com.storystream.v2.player

import com.storystream.v2.data.settings.SettingsRepository
import com.storystream.v2.data.storage.LiveCacheManager
import com.storystream.v2.data.tts.KokoroClient
import com.storystream.v2.data.tts.KokoroDefaults
import com.storystream.v2.domain.text.SentenceSplitter
import java.io.File
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the library needs to know about a book chapter being played. */
sealed interface BookSessionEvent {
    /** The last sentence of the chapter has been played to its end. */
    data class ChapterCompleted(val bookId: String, val chapterId: String, val chapterOrderIndex: Int) :
        BookSessionEvent

    /** A position worth remembering: playback paused, ended or was replaced. */
    data class PositionMilestone(val bookId: String, val chapterId: String, val sentenceIndex: Int) :
        BookSessionEvent

    /** A remote "previous" on the first sentence of a chapter that has one before it. */
    data class PreviousChapterRequested(val bookId: String, val chapterId: String) : BookSessionEvent
}

/**
 * Reads a list of sentences aloud while synthesizing the ones ahead. Only one request to Kokoro
 * runs at a time, and pausing playback leaves that buffering running.
 *
 * Not thread safe: [scope] must have a single-threaded dispatcher (the main thread in the app), and
 * the public functions must be called on that thread.
 */
class StreamingTtsEngine(
    private val kokoroClient: KokoroClient,
    private val settingsRepository: SettingsRepository,
    private val liveCacheManager: LiveCacheManager,
    private val playbackAdapter: AudioPlaybackAdapter,
    private val sentenceSplitter: SentenceSplitter,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val lookaheadCount: Int = DEFAULT_LOOKAHEAD,
) {
    private class Session(val directory: File, val job: Job) {
        val files = mutableMapOf<Int, File>()

        /** Sentences read from the library's offline audio, which is never deleted here. */
        val permanentFiles = mutableSetOf<Int>()

        /** A book's own speed, which wins over the saved one. */
        var speedOverride: Float? = null

        /** Whether any audio has reached the player. */
        var hasPlayed = false
        val wakeUp = Channel<Unit>(Channel.CONFLATED)
        var request: Job? = null

        /** The sentence the player is on; null if the queue is not usable. */
        var loadedIndex: Int? = null

        /** The last sentence in the player's queue. */
        var highestQueuedIndex: Int? = null

        /** A sentence that failed ahead of time. It is retried when playback reaches it. */
        var failedIndex: Int? = null
    }

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val current: PlaybackState
        get() = _state.value

    private var session: Session? = null

    private val _bookEvents = MutableSharedFlow<BookSessionEvent>(extraBufferCapacity = 64)
    val bookEvents: SharedFlow<BookSessionEvent> = _bookEvents.asSharedFlow()

    private var savedSpeed = current.userSpeed
    private var savedPitch = current.userPitch

    init {
        // Undispatched, so that no event can be emitted before the subscription exists.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { playbackAdapter.events.collect(::onEvent) }
        // Restores the saved speed and pitch, and follows later changes to them.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            settingsRepository.settingsFlow
                .map { it.playbackSpeed to it.playbackPitch }
                .distinctUntilChanged()
                .collect { (speed, pitch) ->
                    savedSpeed = speed
                    savedPitch = pitch
                    val wanted = session?.speedOverride ?: speed
                    if (wanted != current.userSpeed || pitch != current.userPitch) applySpeedAndPitch(wanted, pitch)
                }
        }
    }

    fun startSession(title: String, rawText: String) = startSentences(title, sentenceSplitter.split(rawText))

    fun startSentences(title: String, sentences: List<String>) {
        endSession()
        start(PlaybackState(title = title), sentences)
    }

    /**
     * Plays a library chapter. Sentences found in [offlineFiles] are played from disk without any
     * request to Kokoro; the others are streamed as usual.
     */
    fun startBookChapter(
        bookId: String,
        bookTitle: String,
        chapterId: String,
        chapterTitle: String,
        chapterOrderIndex: Int,
        totalChapters: Int,
        sentences: List<String>,
        startSentenceIndex: Int = 0,
        offlineFiles: Map<Int, File> = emptyMap(),
        speedOverride: Float? = null,
    ) {
        // The player is only paused: emptying it would drop the media notification between chapters.
        endSession(keepPlayer = sentences.isNotEmpty())
        val book = PlaybackState(
            title = listOf(chapterTitle, bookTitle).filter { it.isNotBlank() }.joinToString(" · "),
            bookId = bookId,
            bookTitle = bookTitle,
            chapterId = chapterId,
            chapterTitle = chapterTitle,
            chapterOrderIndex = chapterOrderIndex,
            totalChapters = totalChapters,
        )
        start(book, sentences, startSentenceIndex, offlineFiles, speedOverride)
    }

    private fun start(
        template: PlaybackState,
        sentences: List<String>,
        startIndex: Int = 0,
        offlineFiles: Map<Int, File> = emptyMap(),
        speedOverride: Float? = null,
    ) {
        val speed = speedOverride ?: savedSpeed
        if (speed != current.userSpeed || savedPitch != current.userPitch) applySpeedAndPitch(speed, savedPitch)
        val idle = PlaybackState(userSpeed = speed, userPitch = savedPitch)
        if (sentences.isEmpty()) {
            _state.value = idle.copy(errorMessage = "There is nothing to read in that text.")
            return
        }
        val id = UUID.randomUUID().toString()
        val job = SupervisorJob(scope.coroutineContext.job)
        val started = Session(liveCacheManager.sessionDir(id), job)
        started.speedOverride = speedOverride
        offlineFiles.forEach { (index, file) ->
            if (index in sentences.indices && file.isFile) {
                started.files[index] = file
                started.permanentFiles += index
            }
        }
        session = started
        _state.value = template.copy(
            sessionId = id,
            sentences = sentences.toList(),
            currentIndex = startIndex.coerceIn(0, sentences.lastIndex),
            bufferedIndices = started.files.keys.toSet(),
            isPlaying = true,
            isBuffering = true,
            userSpeed = speed,
            userPitch = savedPitch,
        )
        playCurrent(started)
        CoroutineScope(scope.coroutineContext + job).launch { buffer(started) }
    }

    fun pause() {
        if (session == null || !current.isPlaying) return
        _state.update { it.copy(isPlaying = false, isPaused = true, isBuffering = false) }
        playbackAdapter.pause()
        emitMilestone()
    }

    /** Also retries after an error, and starts over once finished. */
    fun resume() {
        val session = session ?: return
        if (current.isPlaying) return
        if (current.isFinished) return moveTo(0, play = true, byUser = true)

        if (current.errorMessage != null) session.failedIndex = null
        _state.update { it.copy(isPlaying = true, isPaused = false, errorMessage = null) }
        if (session.loadedIndex == current.currentIndex) {
            playbackAdapter.resume()
        } else {
            playCurrent(session)
        }
        session.wakeUp.trySend(Unit)
    }

    fun togglePlayPause() = if (current.isPlaying) pause() else resume()

    fun nextSentence() = seekToSentence(current.currentIndex + 1)

    fun previousSentence() = seekToSentence(current.currentIndex - 1)

    /** Plays from [index], clamped to the text. */
    fun seekToSentence(index: Int) {
        if (session == null) return
        moveTo(index.coerceIn(0, current.sentences.lastIndex), play = true, byUser = true)
    }

    /**
     * Like [seekToSentence], but remembers where playback was so that [undoLastJump] can return
     * there. A jump to the current sentence only makes sure that it is playing.
     */
    fun jumpToSentence(index: Int) {
        if (session == null) return
        val origin = current.currentIndex
        val target = index.coerceIn(0, current.sentences.lastIndex)
        if (target == origin) {
            // Resuming a finished session would start over, so the last sentence is replayed.
            if (current.isFinished) seekToSentence(target) else resume()
            return
        }
        _state.update { it.copy(jumpHistory = (it.jumpHistory + origin).takeLast(MAX_JUMP_HISTORY)) }
        seekToSentence(target)
    }

    fun undoLastJump() {
        if (session == null) return
        val origin = current.lastJumpOrigin ?: return
        _state.update { it.copy(jumpHistory = it.jumpHistory.dropLast(1)) }
        seekToSentence(origin)
    }

    /** During a book chapter the speed stays with that session. */
    fun setSpeedAndPitch(speed: Float, pitch: Float) {
        if (current.isBookSession) session?.speedOverride = speed
        applySpeedAndPitch(speed, pitch)
    }

    private fun applySpeedAndPitch(speed: Float, pitch: Float) {
        _state.update { it.copy(userSpeed = speed, userPitch = pitch) }
        playbackAdapter.setPlaybackParameters(effectiveSpeed(speed), effectivePitch(pitch))
    }

    /** [savePosition] is false when the position is obsolete, e.g. the book is being deleted. */
    fun stop(savePosition: Boolean = true) {
        endSession(savePosition = savePosition)
        _state.value = PlaybackState(userSpeed = savedSpeed, userPitch = savedPitch)
        playbackAdapter.setPlaybackParameters(effectiveSpeed(savedSpeed), effectivePitch(savedPitch))
    }

    private fun emitMilestone() {
        val bookId = current.bookId ?: return
        val chapterId = current.chapterId ?: return
        _bookEvents.tryEmit(BookSessionEvent.PositionMilestone(bookId, chapterId, current.currentIndex))
    }

    private fun endSession(keepPlayer: Boolean = false, savePosition: Boolean = true) {
        val ended = session ?: return
        // A chapter that was never heard says nothing about where the listener is, and a finished
        // one has already been reported.
        if (savePosition && ended.hasPlayed && !current.isFinished) emitMilestone()
        session = null
        if (keepPlayer) playbackAdapter.pause() else playbackAdapter.stop()
        ended.job.cancel()
        scope.launch {
            // Joined first, so that a write in progress cannot bring the directory back.
            ended.job.join()
            withContext(ioDispatcher) { ended.directory.deleteRecursively() }
        }
    }

    private fun moveTo(index: Int, play: Boolean, byUser: Boolean) {
        val session = session ?: return
        if (byUser || session.failedIndex == index) session.failedIndex = null
        session.loadedIndex = null
        session.highestQueuedIndex = null
        _state.update {
            it.copy(
                currentIndex = index,
                isPlaying = play,
                isPaused = !play,
                isBuffering = false,
                isFinished = false,
                errorMessage = null,
            )
        }
        // A cached file simply replaces the old queue; otherwise the old audio has to be silenced.
        // While still playing it is only paused: an empty player would drop the media notification.
        if (!play) {
            playbackAdapter.stop()
        } else if (cachedFile(session, index) == null) {
            playbackAdapter.pause()
        }
        playCurrent(session)
        // These come last: the buffer worker may run as soon as it is touched.
        cancelObsoleteRequest(session)
        session.wakeUp.trySend(Unit)
    }

    private fun playCurrent(session: Session) {
        if (!current.isPlaying) return
        val items = bufferedRun(session, current.currentIndex)
        _state.update { it.copy(isBuffering = items.isEmpty()) }
        if (items.isEmpty()) return
        session.loadedIndex = items.first().sentenceIndex
        session.highestQueuedIndex = items.last().sentenceIndex
        session.hasPlayed = true
        playbackAdapter.playQueue(items, effectiveSpeed(current.userSpeed), effectivePitch(current.userPitch))
    }

    /** Extends the player's queue with whatever is now buffered directly after it. */
    private fun appendBuffered(session: Session) {
        if (session.loadedIndex == null) return
        val highest = session.highestQueuedIndex ?: return
        bufferedRun(session, highest + 1).forEach {
            playbackAdapter.appendToQueue(it)
            session.highestQueuedIndex = it.sentenceIndex
        }
    }

    /** The unbroken run of synthesized sentences starting at [start]. */
    private fun bufferedRun(session: Session, start: Int): List<QueuedSentence> =
        (start..current.sentences.lastIndex).asSequence()
            .map { index ->
                cachedFile(session, index)?.let {
                    QueuedSentence(index, it, current.title, current.sentences[index])
                }
            }
            .takeWhile { it != null }
            .filterNotNull()
            .toList()

    /** Null if not synthesized yet, or if the cache has been cleared since. */
    private fun cachedFile(session: Session, index: Int): File? {
        val file = session.files[index] ?: return null
        if (file.isFile) return file
        session.files.remove(index)
        session.permanentFiles.remove(index)
        publishBuffered(session)
        return null
    }

    private fun publishBuffered(session: Session) {
        _state.update { it.copy(bufferedIndices = session.files.keys.toSet()) }
    }

    private suspend fun buffer(session: Session): Unit = coroutineScope {
        while (true) {
            val index = nextToGenerate(session)
            if (index == null) {
                session.wakeUp.receive()
                continue
            }
            _state.update { it.copy(generatingIndex = index) }
            val request = launch(start = CoroutineStart.LAZY) { generate(session, index) }
            session.request = request
            request.join()
            _state.update { it.copy(generatingIndex = null) }
        }
    }

    /** The current sentence first, then the ones after it. */
    private fun nextToGenerate(session: Session): Int? {
        if (current.errorMessage != null) return null
        val index = (current.currentIndex..windowEnd()).firstOrNull { cachedFile(session, it) == null }
        val failed = session.failedIndex
        return index?.takeIf { failed == null || it < failed }
    }

    private fun windowEnd(): Int = minOf(current.sentences.lastIndex, current.currentIndex + lookaheadCount)

    /** Drops the running request if another sentence is now more urgent. */
    private fun cancelObsoleteRequest(session: Session) {
        val generating = current.generatingIndex ?: return
        if (generating == current.currentIndex) return
        val currentIsReady = cachedFile(session, current.currentIndex) != null
        if (currentIsReady && generating in current.currentIndex..windowEnd()) return
        _state.update { it.copy(generatingIndex = null) }
        session.request?.cancel()
    }

    private suspend fun generate(session: Session, index: Int) {
        try {
            val settings = settingsRepository.settingsFlow.first()
            val audio = kokoroClient.synthesize(
                current.sentences[index],
                settings.primaryServerUrl,
                settings.fallbackServerUrl,
            )
            val file = withContext(ioDispatcher) {
                session.directory.mkdirs()
                File(session.directory, "sentence_$index.${audio.format.extension}")
                    .apply { writeBytes(audio.bytes) }
            }
            session.files[index] = file
            publishBuffered(session)
            if (index == current.currentIndex && session.loadedIndex != index) {
                playCurrent(session)
            } else {
                appendBuffered(session)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (index == current.currentIndex) {
                fail(error.message ?: "Could not generate audio")
            } else {
                session.failedIndex = index
            }
        }
    }

    private fun fail(message: String) {
        _state.update {
            it.copy(isPlaying = false, isPaused = false, isBuffering = false, errorMessage = message)
        }
        if (session?.hasPlayed == true) emitMilestone()
    }

    private fun onEvent(event: PlaybackEvent) {
        val session = session ?: return
        when (event) {
            is PlaybackEvent.TransitionedTo -> onTransition(session, event.sentenceIndex)
            PlaybackEvent.Completed -> onCompleted(session)
            PlaybackEvent.PlayRequested -> resume()
            PlaybackEvent.PauseRequested -> pause()
            PlaybackEvent.NextRequested -> nextSentence()
            PlaybackEvent.PreviousRequested -> onPreviousRequested()
            is PlaybackEvent.PlaybackError -> {
                if (session.loadedIndex != current.currentIndex) return
                session.loadedIndex = null
                session.highestQueuedIndex = null
                // The file may be damaged, so a retry generates it again. Offline audio is kept.
                val damaged = session.files.remove(current.currentIndex)
                if (!session.permanentFiles.remove(current.currentIndex)) damaged?.delete()
                publishBuffered(session)
                fail("Playback failed: ${event.message}")
            }
            PlaybackEvent.PausedBySystem -> if (current.isPlaying) {
                _state.update { it.copy(isPlaying = false, isPaused = true, isBuffering = false) }
                emitMilestone()
            }
        }
    }

    private fun onPreviousRequested() {
        val bookId = current.bookId
        val chapterId = current.chapterId
        if (current.currentIndex == 0 && current.hasPreviousChapter && bookId != null && chapterId != null) {
            _bookEvents.tryEmit(BookSessionEvent.PreviousChapterRequested(bookId, chapterId))
        } else {
            previousSentence()
        }
    }

    private fun onTransition(session: Session, index: Int) {
        val loaded = session.loadedIndex ?: return
        val highest = session.highestQueuedIndex ?: return
        // Ignores a transition within a queue that has since been replaced.
        if (index !in current.sentences.indices || index !in loaded..highest) return
        session.loadedIndex = index
        _state.update { it.copy(currentIndex = index, isBuffering = false, errorMessage = null) }
        session.wakeUp.trySend(Unit)
    }

    private fun onCompleted(session: Session) {
        // Ignores a completion that arrives after playback has moved elsewhere.
        if (session.loadedIndex != current.currentIndex) return
        session.loadedIndex = null
        session.highestQueuedIndex = null
        if (current.currentIndex < current.sentences.lastIndex) {
            moveTo(current.currentIndex + 1, play = current.isPlaying, byUser = false)
        } else {
            _state.update {
                it.copy(isPlaying = false, isPaused = false, isBuffering = false, isFinished = true)
            }
            val bookId = current.bookId ?: return
            val chapterId = current.chapterId ?: return
            emitMilestone()
            _bookEvents.tryEmit(
                BookSessionEvent.ChapterCompleted(bookId, chapterId, current.chapterOrderIndex),
            )
        }
    }

    private fun effectiveSpeed(userSpeed: Float): Float =
        (userSpeed * KokoroDefaults.BASELINE_SPEED).coerceIn(MIN_SPEED, MAX_SPEED)

    private fun effectivePitch(userPitch: Float): Float =
        (userPitch * KokoroDefaults.BASELINE_PITCH).coerceIn(MIN_PITCH, MAX_PITCH)

    companion object {
        const val DEFAULT_LOOKAHEAD = 4
        const val MAX_JUMP_HISTORY = 20
        private const val MIN_SPEED = 0.5f
        private const val MAX_SPEED = 3.6f
        private const val MIN_PITCH = 0.5f
        private const val MAX_PITCH = 2.0f
    }
}
