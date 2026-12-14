package com.storystream.v2.player

import com.storystream.v2.data.db.BookEntity
import com.storystream.v2.data.db.ChapterAudioStatus
import com.storystream.v2.data.db.ChapterEntity
import com.storystream.v2.data.db.ChapterSummary
import com.storystream.v2.data.db.SourceType
import com.storystream.v2.data.settings.AppSettings
import com.storystream.v2.data.settings.SettingsRepository
import com.storystream.v2.data.storage.BookAudioStorage
import com.storystream.v2.data.storage.LiveCacheManager
import com.storystream.v2.data.tts.AudioFormat
import com.storystream.v2.data.tts.HealthCheckResult
import com.storystream.v2.data.tts.KokoroClient
import com.storystream.v2.data.tts.ServerConnectionInfo
import com.storystream.v2.data.tts.SynthesizedAudio
import com.storystream.v2.domain.text.SentenceSplitter
import com.storystream.v2.ui.theme.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class BookPlaybackCoordinatorTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private data class Bookmark(val chapterId: String, val sentence: Int, val isContinuation: Boolean)

    private class FakeStore : BookPlaybackStore {
        var book = BookEntity("book", "Title", SourceType.TXT, createdAt = 0, updatedAt = 0)
        val texts = listOf("a" to "One. Two.", "blank" to " ", "c" to "Three. Four.")
        val bookmarks = mutableListOf<Bookmark>()

        override suspend fun getBook(bookId: String) = book

        override suspend fun getChapter(chapterId: String) = texts.indexOfFirst { it.first == chapterId }
            .takeIf { it >= 0 }
            ?.let { ChapterEntity(chapterId, "book", it, chapterId, texts[it].second, updatedAt = 0) }

        override suspend fun getChapterSummaries(bookId: String) = texts.mapIndexed { index, (id, _) ->
            ChapterSummary(id, bookId, index, id, ChapterAudioStatus.READY, 2, 2, 2, 0)
        }

        override suspend fun saveProtectedBookmark(
            bookId: String,
            chapterId: String,
            sentenceIndex: Int,
            isContinuation: Boolean,
        ) {
            bookmarks += Bookmark(chapterId, sentenceIndex, isContinuation)
        }

        override suspend fun restorePreviousBookmark(bookId: String) = true

        override suspend fun setBookPlaybackSpeed(bookId: String, speed: Float?) {
            book = book.copy(playbackSpeed = speed)
        }
    }

    private class FakeSettings : SettingsRepository {
        override val settingsFlow = MutableStateFlow(AppSettings())

        override suspend fun updateServerUrls(primaryUrl: String, fallbackUrl: String) = Unit
        override suspend fun setThemeMode(mode: ThemeMode) = Unit
        override suspend fun setAutoBookmark(enabled: Boolean) = Unit
        override suspend fun setPlaybackSpeed(speed: Float) = settingsFlow.update { it.copy(playbackSpeed = speed) }
        override suspend fun setPlaybackPitch(pitch: Float) = Unit
        override suspend fun setReaderFontSizeSp(sizeSp: Float) = Unit
    }

    /** Never answers, as when offline. */
    private class OfflineClient : KokoroClient {
        override suspend fun checkHealth(baseUrl: String): HealthCheckResult = error("unused")
        override suspend fun resolveServer(primaryUrl: String, fallbackUrl: String): ServerConnectionInfo =
            error("unused")
        override suspend fun synthesize(text: String, primaryUrl: String, fallbackUrl: String): SynthesizedAudio =
            awaitCancellation()
    }

    private class FakeAdapter : AudioPlaybackAdapter {
        override val events = MutableSharedFlow<PlaybackEvent>(extraBufferCapacity = 16)

        override fun playQueue(initialItems: List<QueuedSentence>, speed: Float, effectivePitch: Float) = Unit
        override fun appendToQueue(item: QueuedSentence) = Unit
        override fun pause() = Unit
        override fun resume() = Unit
        override fun stop() = Unit
        override fun setPlaybackParameters(speed: Float, effectivePitch: Float) = Unit
        override fun release() = Unit
    }

    private val store = FakeStore()
    private val settings = FakeSettings()
    private val adapter = FakeAdapter()
    private lateinit var engine: StreamingTtsEngine

    private fun TestScope.coordinator(): BookPlaybackCoordinator {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val storage = BookAudioStorage(temporaryFolder.newFolder("books"))
        listOf("a", "c").forEach { chapter ->
            repeat(2) {
                storage.saveSentenceAudio("book", chapter, it, SynthesizedAudio(byteArrayOf(1), AudioFormat.MP3, ""))
            }
        }
        engine = StreamingTtsEngine(
            OfflineClient(),
            settings,
            LiveCacheManager(temporaryFolder.newFolder("live")),
            adapter,
            SentenceSplitter(),
            scope,
            dispatcher,
        )
        return BookPlaybackCoordinator(store, storage, settings, SentenceSplitter(), engine, scope, dispatcher)
    }

    private fun TestScope.emit(event: PlaybackEvent) {
        adapter.events.tryEmit(event)
        runCurrent()
    }

    private fun assertAt(chapterId: String, sentence: Int) {
        assertEquals(chapterId, engine.state.value.chapterId)
        assertEquals(sentence, engine.state.value.currentIndex)
    }

    @Test
    fun `resumes a book at its bookmark`() = runTest {
        store.book = store.book.copy(bookmarkChapterId = "c", bookmarkSentenceIndex = 1, playbackSpeed = 1.5f)
        val coordinator = coordinator()

        assertTrue(coordinator.playBook("book"))

        assertAt("c", 1)
        assertEquals(1.5f, engine.state.value.userSpeed, 0f)
        assertEquals(setOf(0, 1), engine.state.value.bufferedIndices)
    }

    @Test
    fun `finishing a chapter moves to the next one with text`() = runTest {
        val coordinator = coordinator()
        coordinator.playChapter("book", "a", 1)

        emit(PlaybackEvent.Completed)

        assertAt("c", 0)
        assertEquals(
            listOf(Bookmark("a", 1, false), Bookmark("c", 0, true)),
            store.bookmarks,
        )
    }

    @Test
    fun `previous on the first sentence goes to the end of the chapter before`() = runTest {
        val coordinator = coordinator()
        coordinator.playChapter("book", "c")

        coordinator.previousSentenceOrChapter()
        runCurrent()
        assertAt("a", 1)

        coordinator.nextChapter()
        runCurrent()
        emit(PlaybackEvent.PreviousRequested)
        assertAt("a", 1)
    }

    @Test
    fun `nothing is bookmarked while auto-bookmark is off`() = runTest {
        settings.settingsFlow.update { it.copy(autoBookmark = false) }
        val coordinator = coordinator()
        coordinator.playChapter("book", "a")

        engine.pause()
        runCurrent()

        assertTrue(store.bookmarks.isEmpty())
    }

    @Test
    fun `speed is saved with the book, or generally for other text`() = runTest {
        val coordinator = coordinator()
        coordinator.playChapter("book", "a")

        coordinator.setSpeedForActiveSession(1.5f)
        runCurrent()
        assertEquals(1.5f, store.book.playbackSpeed)
        assertEquals(1.0f, settings.settingsFlow.value.playbackSpeed, 0f)

        engine.startSession("Live", "Hello.")
        coordinator.setSpeedForActiveSession(2f)
        runCurrent()
        assertEquals(2f, settings.settingsFlow.value.playbackSpeed, 0f)
    }
}
