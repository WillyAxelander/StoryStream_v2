package com.storystream.v2.player

import com.storystream.v2.data.settings.AppSettings
import com.storystream.v2.data.settings.SettingsRepository
import com.storystream.v2.data.storage.LiveCacheManager
import com.storystream.v2.data.tts.AudioFormat
import com.storystream.v2.data.tts.HealthCheckResult
import com.storystream.v2.data.tts.KokoroClient
import com.storystream.v2.data.tts.ServerConnectionInfo
import com.storystream.v2.data.tts.SynthesizedAudio
import com.storystream.v2.domain.text.SentenceSplitter
import com.storystream.v2.ui.theme.ThemeMode
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class StreamingTtsEngineTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private class FakeSettings : SettingsRepository {
        override val settingsFlow = MutableStateFlow(AppSettings(primaryServerUrl = "http://server"))

        override suspend fun updateServerUrls(primaryUrl: String, fallbackUrl: String) = Unit

        override suspend fun setThemeMode(mode: ThemeMode) = Unit

        override suspend fun setAutoBookmark(enabled: Boolean) = Unit

        override suspend fun setPlaybackSpeed(speed: Float) = settingsFlow.update { it.copy(playbackSpeed = speed) }

        override suspend fun setPlaybackPitch(pitch: Float) = settingsFlow.update { it.copy(playbackPitch = pitch) }

        override suspend fun setReaderFontSizeSp(sizeSp: Float) = Unit
    }

    /** Each request stays pending until the test answers it. */
    private class FakeClient : KokoroClient {
        class Request(val text: String) {
            val answer = CompletableDeferred<SynthesizedAudio>()
            var cancelled = false
        }

        val requests = mutableListOf<Request>()
        val texts get() = requests.map { it.text }

        override suspend fun checkHealth(baseUrl: String): HealthCheckResult = error("unused")

        override suspend fun resolveServer(primaryUrl: String, fallbackUrl: String): ServerConnectionInfo =
            error("unused")

        override suspend fun synthesize(text: String, primaryUrl: String, fallbackUrl: String): SynthesizedAudio {
            val request = Request(text)
            requests += request
            try {
                return request.answer.await()
            } finally {
                request.cancelled = !request.answer.isCompleted
            }
        }

        fun succeed() {
            requests.last().answer.complete(SynthesizedAudio(byteArrayOf(1), AudioFormat.MP3, "url"))
        }

        fun fail() {
            requests.last().answer.completeExceptionally(IOException("offline"))
        }
    }

    private class FakeAdapter : AudioPlaybackAdapter {
        override val events = MutableSharedFlow<PlaybackEvent>(extraBufferCapacity = 16)
        /** The first file of each queue that was started. */
        val played = mutableListOf<String>()
        val queues = mutableListOf<List<QueuedSentence>>()
        val appended = mutableListOf<QueuedSentence>()
        val speeds = mutableListOf<Float>()
        val pitches = mutableListOf<Float>()
        var resumes = 0
        var pauses = 0
        var stops = 0

        override fun playQueue(initialItems: List<QueuedSentence>, speed: Float, effectivePitch: Float) {
            assertTrue(initialItems.all { it.file.isFile })
            queues += initialItems
            played += initialItems.first().file.name
            speeds += speed
            pitches += effectivePitch
        }

        override fun appendToQueue(item: QueuedSentence) {
            assertTrue(item.file.isFile)
            appended += item
        }

        override fun pause() {
            pauses++
        }

        override fun resume() {
            resumes++
        }

        override fun stop() {
            stops++
        }

        override fun setPlaybackParameters(speed: Float, effectivePitch: Float) {
            speeds += speed
            pitches += effectivePitch
        }

        override fun release() = Unit
    }

    private val client = FakeClient()
    private val adapter = FakeAdapter()
    private val settings = FakeSettings()
    private val sentences = (0..9).map { "Sentence $it." }

    private fun TestScope.engine(unconfined: Boolean = false): StreamingTtsEngine {
        val dispatcher =
            if (unconfined) UnconfinedTestDispatcher(testScheduler) else StandardTestDispatcher(testScheduler)
        return StreamingTtsEngine(
            kokoroClient = client,
            settingsRepository = settings,
            liveCacheManager = LiveCacheManager(temporaryFolder.root),
            playbackAdapter = adapter,
            sentenceSplitter = SentenceSplitter(),
            scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher),
            ioDispatcher = dispatcher,
            lookaheadCount = 2,
        )
    }

    private fun TestScope.start(engine: StreamingTtsEngine) {
        engine.startSentences("Story", sentences)
        runCurrent()
    }

    private fun TestScope.succeed(count: Int = 1) = repeat(count) {
        client.succeed()
        runCurrent()
    }

    private fun TestScope.emit(event: PlaybackEvent) {
        adapter.events.tryEmit(event)
        runCurrent()
    }

    private fun TestScope.complete() = emit(PlaybackEvent.Completed)

    private fun List<QueuedSentence>.indices() = map { it.sentenceIndex }

    @Test
    fun `plays the first sentence as soon as it arrives`() = runTest {
        val engine = engine()
        start(engine)
        assertTrue(engine.state.value.isBuffering)
        assertEquals(listOf("Sentence 0."), client.texts)

        succeed()

        assertEquals(listOf("sentence_0.mp3"), adapter.played)
        assertTrue(engine.state.value.isPlaying)
        assertFalse(engine.state.value.isBuffering)
    }

    @Test
    fun `buffers one request at a time up to the lookahead`() = runTest {
        val engine = engine()
        start(engine)

        succeed(3)

        assertEquals(sentences.take(3), client.texts)
        assertEquals(setOf(0, 1, 2), engine.state.value.bufferedIndices)
        assertNull(engine.state.value.generatingIndex)

        complete()

        assertEquals(listOf("sentence_0.mp3", "sentence_1.mp3"), adapter.played)
        assertEquals(sentences.take(4), client.texts)
    }

    @Test
    fun `pausing keeps buffering and resuming is immediate`() = runTest {
        val engine = engine()
        start(engine)
        succeed()

        engine.pause()
        succeed(2)

        assertTrue(engine.state.value.isPaused)
        assertEquals(setOf(0, 1, 2), engine.state.value.bufferedIndices)
        assertEquals(1, adapter.pauses)

        engine.togglePlayPause()

        assertEquals(1, adapter.resumes)
        assertTrue(engine.state.value.isPlaying)
    }

    @Test
    fun `a sentence that arrives while paused plays on resume`() = runTest {
        val engine = engine()
        start(engine)
        engine.pause()
        succeed()
        assertEquals(emptyList<String>(), adapter.played)

        engine.resume()

        assertEquals(listOf("sentence_0.mp3"), adapter.played)
    }

    @Test
    fun `rewinding plays the cached file without a new request`() = runTest {
        val engine = engine()
        start(engine)
        succeed(3)
        complete()
        succeed()
        val requests = client.requests.size

        engine.previousSentence()
        runCurrent()

        assertEquals("sentence_0.mp3", adapter.played.last())
        assertEquals(requests, client.requests.size)
    }

    @Test
    fun `seeking generates the target first and moves the window`() = runTest {
        val engine = engine()
        start(engine)
        succeed()

        engine.seekToSentence(6)
        runCurrent()

        assertTrue(client.requests[1].cancelled)
        assertEquals("Sentence 6.", client.texts.last())
        assertTrue(engine.state.value.isBuffering)
        succeed(3)
        assertEquals("sentence_6.mp3", adapter.played.last())
        assertEquals(setOf(0, 6, 7, 8), engine.state.value.bufferedIndices)
    }

    @Test
    fun `seeking reprioritizes when the worker resumes inline`() = runTest {
        // Like Dispatchers Main immediate, where cancelling can run the worker at once.
        val engine = engine(unconfined = true)
        start(engine)
        succeed()

        engine.seekToSentence(6)
        runCurrent()

        assertEquals("Sentence 6.", client.texts.last())
        assertEquals(6, engine.state.value.generatingIndex)
        succeed()
        assertEquals("sentence_6.mp3", adapter.played.last())
    }

    @Test
    fun `seek is clamped to the text`() = runTest {
        val engine = engine()
        start(engine)

        engine.seekToSentence(99)
        assertEquals(9, engine.state.value.currentIndex)
        engine.seekToSentence(-5)
        assertEquals(0, engine.state.value.currentIndex)
    }

    @Test
    fun `finishing the last sentence then toggling replays from the start`() = runTest {
        val engine = engine()
        engine.startSentences("Story", sentences.take(2))
        runCurrent()
        succeed(2)
        complete()
        complete()

        assertTrue(engine.state.value.isFinished)
        assertFalse(engine.state.value.isPlaying)
        assertEquals(1f, engine.state.value.progress, 0f)

        engine.togglePlayPause()

        assertEquals(0, engine.state.value.currentIndex)
        assertEquals("sentence_0.mp3", adapter.played.last())
    }

    @Test
    fun `an error on the awaited sentence is shown and can be retried`() = runTest {
        val engine = engine()
        start(engine)

        client.fail()
        runCurrent()

        assertEquals("offline", engine.state.value.errorMessage)
        assertFalse(engine.state.value.isPlaying)
        assertFalse(engine.state.value.isBuffering)
        assertEquals(1, client.requests.size)

        engine.togglePlayPause()
        runCurrent()
        succeed()

        assertNull(engine.state.value.errorMessage)
        assertEquals(listOf("sentence_0.mp3"), adapter.played)
    }

    @Test
    fun `a failed lookahead is retried only when playback reaches it`() = runTest {
        val engine = engine()
        start(engine)
        succeed()

        client.fail()
        runCurrent()

        assertNull(engine.state.value.errorMessage)
        assertTrue(engine.state.value.isPlaying)
        assertEquals(2, client.requests.size)

        complete()

        assertEquals(listOf("Sentence 0.", "Sentence 1.", "Sentence 1."), client.texts)
        succeed()
        assertEquals("sentence_1.mp3", adapter.played.last())
    }

    @Test
    fun `a cleared cache is generated again`() = runTest {
        val engine = engine()
        start(engine)
        succeed(3)
        temporaryFolder.root.listFiles().orEmpty().forEach { it.deleteRecursively() }

        engine.seekToSentence(1)
        runCurrent()

        assertTrue(engine.state.value.isBuffering)
        assertEquals("Sentence 1.", client.texts.last())
        succeed()
        assertEquals("sentence_1.mp3", adapter.played.last())
    }

    @Test
    fun `stop cancels buffering, removes the audio and goes idle`() = runTest {
        val engine = engine()
        start(engine)
        succeed()
        val stopsBefore = adapter.stops

        engine.stop()
        runCurrent()

        assertEquals(PlaybackState(), engine.state.value)
        assertTrue(adapter.stops > stopsBefore)
        assertTrue(client.requests.last().cancelled)
        assertEquals(2, client.requests.size)
        assertEquals(0, temporaryFolder.root.listFiles().orEmpty().size)
    }

    @Test
    fun `a new session replaces the old one`() = runTest {
        val engine = engine()
        start(engine)
        val first = engine.state.value.sessionId

        engine.startSession("Other", "New text.")
        runCurrent()

        assertTrue(client.requests.first().cancelled)
        assertNotNull(engine.state.value.sessionId)
        assertFalse(first == engine.state.value.sessionId)
        assertEquals("New text.", client.texts.last())
    }

    @Test
    fun `applies the hidden baseline speed and pitch`() = runTest {
        val engine = engine()
        start(engine)
        succeed()
        assertEquals(1.0f, engine.state.value.userSpeed, 0f)
        assertEquals(1.0f, engine.state.value.userPitch, 0f)
        assertEquals(1.2f, adapter.speeds.last(), 0.0001f)
        assertEquals(0.9f, adapter.pitches.last(), 0.0001f)

        engine.setSpeedAndPitch(1.5f, 1.1f)

        assertEquals(1.8f, adapter.speeds.last(), 0.0001f)
        assertEquals(0.99f, adapter.pitches.last(), 0.0001f)

        engine.setSpeedAndPitch(5f, 5f)

        assertEquals(3.6f, adapter.speeds.last(), 0.0001f)
        assertEquals(2.0f, adapter.pitches.last(), 0.0001f)
    }

    @Test
    fun `sentences synthesized during playback are appended in order`() = runTest {
        val engine = engine()
        start(engine)

        succeed(3)

        assertEquals(listOf(listOf(0)), adapter.queues.map { it.indices() })
        assertEquals(listOf(1, 2), adapter.appended.indices())
        assertEquals("Story", adapter.appended.first().title)
        assertEquals("Sentence 1.", adapter.appended.first().sentenceText)
    }

    @Test
    fun `a gapless transition moves on and extends the lookahead`() = runTest {
        val engine = engine()
        start(engine)
        succeed(3)

        emit(PlaybackEvent.TransitionedTo(1))

        assertEquals(1, engine.state.value.currentIndex)
        assertFalse(engine.state.value.isBuffering)
        assertEquals("Sentence 3.", client.texts.last())
        succeed()
        assertEquals(listOf(1, 2, 3), adapter.appended.indices())
        assertEquals(1, adapter.queues.size)
    }

    @Test
    fun `a transition outside the queue is ignored`() = runTest {
        val engine = engine()
        start(engine)
        succeed(3)
        engine.seekToSentence(6)

        emit(PlaybackEvent.TransitionedTo(1))

        assertEquals(6, engine.state.value.currentIndex)
    }

    @Test
    fun `a new queue starts with everything already buffered`() = runTest {
        val engine = engine()
        start(engine)
        succeed(3)

        engine.seekToSentence(1)

        assertEquals(listOf(1, 2), adapter.queues.last().indices())
    }

    @Test
    fun `running out of queue waits for the next sentence`() = runTest {
        val engine = engine()
        start(engine)
        succeed()

        complete()

        assertEquals(1, engine.state.value.currentIndex)
        assertTrue(engine.state.value.isBuffering)
        succeed()
        assertEquals("sentence_1.mp3", adapter.played.last())
        assertFalse(engine.state.value.isBuffering)
    }

    @Test
    fun `seeking to an unbuffered sentence keeps the queue while waiting`() = runTest {
        val engine = engine()
        start(engine)
        succeed()
        val stops = adapter.stops

        engine.seekToSentence(6)

        assertEquals(1, adapter.pauses)
        assertEquals(stops, adapter.stops)
    }

    @Test
    fun `sentences buffered while paused are queued for resume`() = runTest {
        val engine = engine()
        start(engine)
        succeed()
        engine.pause()

        succeed(2)
        engine.resume()

        assertEquals(listOf(1, 2), adapter.appended.indices())
        assertEquals(1, adapter.queues.size)
        assertEquals(1, adapter.resumes)
    }

    @Test
    fun `remote controls drive the engine`() = runTest {
        val engine = engine()
        start(engine)
        succeed(3)

        emit(PlaybackEvent.PauseRequested)
        assertTrue(engine.state.value.isPaused)
        assertEquals(1, adapter.pauses)

        emit(PlaybackEvent.PlayRequested)
        assertTrue(engine.state.value.isPlaying)
        assertEquals(1, adapter.resumes)

        emit(PlaybackEvent.NextRequested)
        assertEquals(1, engine.state.value.currentIndex)

        emit(PlaybackEvent.PreviousRequested)
        assertEquals(0, engine.state.value.currentIndex)
    }

    @Test
    fun `a jump remembers where it came from and plays the target`() = runTest {
        val engine = engine()
        start(engine)
        succeed(3)

        engine.jumpToSentence(2)

        assertEquals(2, engine.state.value.currentIndex)
        assertEquals(listOf(0), engine.state.value.jumpHistory)
        assertEquals(0, engine.state.value.lastJumpOrigin)
        assertTrue(engine.state.value.canUndoJump)
        assertEquals("sentence_2.mp3", adapter.played.last())
    }

    @Test
    fun `a jump while paused starts playing`() = runTest {
        val engine = engine()
        start(engine)
        succeed(3)
        engine.pause()

        engine.jumpToSentence(1)

        assertTrue(engine.state.value.isPlaying)
        assertEquals("sentence_1.mp3", adapter.played.last())
    }

    @Test
    fun `a jump to the current sentence resumes without adding history`() = runTest {
        val engine = engine()
        start(engine)
        succeed()
        engine.pause()

        engine.jumpToSentence(0)

        assertTrue(engine.state.value.isPlaying)
        assertEquals(1, adapter.resumes)
        assertFalse(engine.state.value.canUndoJump)
    }

    @Test
    fun `undo steps back through stacked jumps without adding entries`() = runTest {
        val engine = engine()
        start(engine)
        engine.jumpToSentence(4)
        engine.jumpToSentence(7)
        engine.jumpToSentence(99)
        assertEquals(listOf(0, 4, 7), engine.state.value.jumpHistory)

        engine.undoLastJump()
        assertEquals(7, engine.state.value.currentIndex)
        assertEquals(listOf(0, 4), engine.state.value.jumpHistory)

        engine.undoLastJump()
        engine.undoLastJump()
        assertEquals(0, engine.state.value.currentIndex)
        assertFalse(engine.state.value.canUndoJump)

        engine.undoLastJump()
        assertEquals(0, engine.state.value.currentIndex)
    }

    @Test
    fun `jump history keeps only the latest entries`() = runTest {
        val engine = engine()
        start(engine)

        repeat(25) { engine.jumpToSentence(if (it % 2 == 0) 5 else 6) }

        val history = engine.state.value.jumpHistory
        assertEquals(StreamingTtsEngine.MAX_JUMP_HISTORY, history.size)
        // The first five of the 25 origins have been dropped.
        assertEquals(5, history.first())
        assertEquals(6, history.last())
    }

    @Test
    fun `next and previous do not add jump history`() = runTest {
        val engine = engine()
        start(engine)

        engine.nextSentence()
        engine.nextSentence()
        engine.previousSentence()

        assertEquals(1, engine.state.value.currentIndex)
        assertTrue(engine.state.value.jumpHistory.isEmpty())
    }

    @Test
    fun `stop and a new session clear the jump history`() = runTest {
        val engine = engine()
        start(engine)
        engine.jumpToSentence(3)
        start(engine)
        assertTrue(engine.state.value.jumpHistory.isEmpty())

        engine.jumpToSentence(3)
        engine.stop()

        assertTrue(engine.state.value.jumpHistory.isEmpty())
    }

    @Test
    fun `restores the saved speed and pitch and keeps them across sessions`() = runTest {
        settings.settingsFlow.update { it.copy(playbackSpeed = 1.5f, playbackPitch = 1.1f) }
        val engine = engine()
        start(engine)
        succeed()
        engine.stop()

        assertEquals(1.5f, engine.state.value.userSpeed, 0f)
        assertEquals(1.1f, engine.state.value.userPitch, 0f)
        assertEquals(1.8f, adapter.speeds.last(), 0.0001f)
        assertEquals(0.99f, adapter.pitches.last(), 0.0001f)
    }

    private fun offlineFiles(count: Int): Map<Int, File> {
        val directory = temporaryFolder.newFolder("offline")
        return (0 until count).associateWith { index ->
            File(directory, "sentence_$index.mp3").apply { writeBytes(byteArrayOf(1)) }
        }
    }

    private fun TestScope.startChapter(
        engine: StreamingTtsEngine,
        count: Int = 3,
        startIndex: Int = 0,
        offline: Map<Int, File> = emptyMap(),
        speed: Float? = null,
    ) {
        engine.startBookChapter(
            "book", "Title", "chapter", "One", 0, 2, sentences.take(count), startIndex, offline, speed,
        )
        runCurrent()
    }

    private fun TestScope.bookEvents(engine: StreamingTtsEngine): MutableList<BookSessionEvent> {
        val events = mutableListOf<BookSessionEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { engine.bookEvents.collect { events += it } }
        return events
    }

    @Test
    fun `a fully offline chapter plays without any request and keeps its files`() = runTest {
        val engine = engine()
        val offline = offlineFiles(3)
        startChapter(engine, offline = offline)

        assertEquals(listOf(0, 1, 2), adapter.queues.single().indices())
        assertEquals(setOf(0, 1, 2), engine.state.value.bufferedIndices)
        assertFalse(engine.state.value.isBuffering)
        emit(PlaybackEvent.TransitionedTo(1))
        emit(PlaybackEvent.TransitionedTo(2))
        complete()
        engine.stop()
        runCurrent()

        assertTrue(client.requests.isEmpty())
        assertTrue(offline.values.all { it.isFile })
    }

    @Test
    fun `a damaged offline file is streamed again but not deleted`() = runTest {
        val engine = engine()
        val offline = offlineFiles(1)
        startChapter(engine, count = 1, offline = offline)

        emit(PlaybackEvent.PlaybackError("bad file"))

        assertTrue(offline.getValue(0).isFile)
        engine.resume()
        runCurrent()
        assertEquals(listOf("Sentence 0."), client.texts)
    }

    @Test
    fun `missing sentences of a chapter are streamed`() = runTest {
        val engine = engine()
        startChapter(engine, offline = offlineFiles(1))

        assertEquals(listOf("sentence_0.mp3"), adapter.played)
        assertEquals(listOf("Sentence 1."), client.texts)
    }

    @Test
    fun `a chapter starts at the requested sentence with its own speed`() = runTest {
        val engine = engine()
        startChapter(engine, startIndex = 2, offline = offlineFiles(3), speed = 1.5f)

        assertEquals(2, engine.state.value.currentIndex)
        assertEquals(listOf(2), adapter.queues.single().indices())
        assertEquals(1.8f, adapter.speeds.last(), 0.0001f)
        assertTrue(engine.state.value.isBookSession)
        assertTrue(engine.state.value.hasNextChapter)
        assertFalse(engine.state.value.hasPreviousChapter)

        // A change of the general speed leaves the book's speed alone, and Live text does not get it.
        settings.settingsFlow.update { it.copy(playbackSpeed = 1.25f) }
        runCurrent()
        assertEquals(1.5f, engine.state.value.userSpeed, 0f)
        start(engine)
        assertEquals(1.25f, engine.state.value.userSpeed, 0f)
        assertFalse(engine.state.value.isBookSession)
    }

    @Test
    fun `reports positions on pause and stop, and the end of a chapter`() = runTest {
        val engine = engine()
        val events = bookEvents(engine)
        startChapter(engine, offline = offlineFiles(3))

        emit(PlaybackEvent.TransitionedTo(1))
        engine.pause()
        runCurrent()
        assertEquals(BookSessionEvent.PositionMilestone("book", "chapter", 1), events.last())

        engine.resume()
        engine.stop()
        runCurrent()
        assertEquals(2, events.size)

        events.clear()
        startChapter(engine, startIndex = 2, offline = emptyMap(), count = 3)
        succeed()
        complete()
        engine.stop()
        runCurrent()

        assertEquals(
            listOf(
                BookSessionEvent.PositionMilestone("book", "chapter", 2),
                BookSessionEvent.ChapterCompleted("book", "chapter", 0),
            ),
            events,
        )
    }

    @Test
    fun `a chapter that was never heard reports no position`() = runTest {
        val engine = engine()
        val events = bookEvents(engine)
        startChapter(engine)

        engine.stop()
        runCurrent()

        assertTrue(events.isEmpty())
    }

    @Test
    fun `a pause by the system is reflected in the state`() = runTest {
        val engine = engine()
        start(engine)
        succeed()

        adapter.events.tryEmit(PlaybackEvent.PausedBySystem)
        runCurrent()

        assertTrue(engine.state.value.isPaused)
        assertFalse(engine.state.value.isPlaying)
    }
}
