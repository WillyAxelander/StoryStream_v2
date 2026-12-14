package com.storystream.v2.data.generation

import com.storystream.v2.data.db.BookEntity
import com.storystream.v2.data.db.ChapterAudioStatus
import com.storystream.v2.data.db.ChapterAudioStatus.GENERATING
import com.storystream.v2.data.db.ChapterAudioStatus.NONE
import com.storystream.v2.data.db.ChapterAudioStatus.QUEUED
import com.storystream.v2.data.db.ChapterAudioStatus.READY
import com.storystream.v2.data.db.ChapterEntity
import com.storystream.v2.data.db.SourceType
import com.storystream.v2.data.settings.AppSettings
import com.storystream.v2.data.settings.SettingsRepository
import com.storystream.v2.data.storage.BookAudioStorage
import com.storystream.v2.data.tts.AudioFormat
import com.storystream.v2.data.tts.HealthCheckResult
import com.storystream.v2.data.tts.KokoroClient
import com.storystream.v2.data.tts.ServerConnectionInfo
import com.storystream.v2.data.tts.SynthesizedAudio
import com.storystream.v2.domain.text.SentenceSplitter
import com.storystream.v2.ui.theme.ThemeMode
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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
class OfflineGenerationManagerTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private class FakeStore : GenerationBookStore {
        val statuses = mutableMapOf<String, ChapterAudioStatus>()
        val history = mutableMapOf<String, MutableList<ChapterAudioStatus>>()
        val sizes = mutableMapOf<String, Long>()
        var interruptedResets = 0

        override suspend fun getBook(bookId: String) =
            BookEntity(bookId, "Book $bookId", SourceType.TXT, createdAt = 0, updatedAt = 0)

        override suspend fun getChapter(chapterId: String) = ChapterEntity(
            id = chapterId,
            bookId = "book",
            orderIndex = 0,
            title = "Chapter $chapterId",
            rawText = "Opening of $chapterId here. Closing of $chapterId here.",
            updatedAt = 0,
        )

        override suspend fun updateChapterAudioState(
            chapterId: String,
            status: ChapterAudioStatus,
            audioSentenceCount: Int,
            audioSizeBytes: Long,
        ) {
            statuses[chapterId] = status
            sizes[chapterId] = audioSizeBytes
            val seen = history.getOrPut(chapterId) { mutableListOf() }
            if (seen.lastOrNull() != status) seen += status
        }

        override suspend fun resetInterruptedGeneration() {
            interruptedResets++
        }
    }

    /** Each request stays pending until the test answers it. */
    private class FakeClient : KokoroClient {
        val texts = mutableListOf<String>()
        private var pending: CompletableDeferred<SynthesizedAudio>? = null

        override suspend fun checkHealth(baseUrl: String): HealthCheckResult = error("unused")

        override suspend fun resolveServer(primaryUrl: String, fallbackUrl: String): ServerConnectionInfo =
            error("unused")

        override suspend fun synthesize(text: String, primaryUrl: String, fallbackUrl: String): SynthesizedAudio {
            texts += text
            return CompletableDeferred<SynthesizedAudio>().also { pending = it }.await()
        }

        fun succeed() {
            pending!!.complete(SynthesizedAudio(byteArrayOf(1, 2, 3), AudioFormat.MP3, "url"))
        }

        fun fail() {
            pending!!.completeExceptionally(IOException("server unreachable"))
        }
    }

    private class FakeController : GenerationForegroundController {
        val calls = mutableListOf<String>()
        var softStopping = false

        override fun start(title: String, body: String, completed: Int, total: Int) {
            calls += "start"
        }

        override fun update(title: String, body: String, completed: Int, total: Int, isSoftStopping: Boolean) {
            calls += "update"
            softStopping = isSoftStopping
        }

        override fun stop() {
            calls += "stop"
        }
    }

    private class FakeSettings : SettingsRepository {
        override val settingsFlow = MutableStateFlow(AppSettings(primaryServerUrl = "http://server"))

        override suspend fun updateServerUrls(primaryUrl: String, fallbackUrl: String) = Unit
        override suspend fun setThemeMode(mode: ThemeMode) = Unit
        override suspend fun setAutoBookmark(enabled: Boolean) = Unit
        override suspend fun setPlaybackSpeed(speed: Float) = Unit
        override suspend fun setPlaybackPitch(pitch: Float) = Unit
        override suspend fun setReaderFontSizeSp(sizeSp: Float) = Unit
    }

    private val store = FakeStore()
    private val client = FakeClient()
    private val controller = FakeController()
    private val storage by lazy { BookAudioStorage(temporaryFolder.root) }

    private fun TestScope.manager(): OfflineGenerationManager {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return OfflineGenerationManager(
            bookStore = store,
            audioStorage = storage,
            kokoroClient = client,
            settingsRepository = FakeSettings(),
            sentenceSplitter = SentenceSplitter(),
            foregroundController = controller,
            scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher),
            ioDispatcher = dispatcher,
        )
    }

    private fun TestScope.succeed(count: Int = 1) = repeat(count) {
        client.succeed()
        runCurrent()
    }

    private fun TestScope.enqueue(manager: OfflineGenerationManager, vararg ids: String) {
        manager.enqueueChapters("book", ids.toList())
        runCurrent()
    }

    private fun hasFile(chapterId: String, index: Int) =
        storage.findSentenceFile("book", chapterId, index) != null

    @Test
    fun `generates queued chapters one after another`() = runTest {
        val manager = manager()
        enqueue(manager, "a", "b")

        assertEquals(GENERATING, store.statuses["a"])
        assertEquals(QUEUED, store.statuses["b"])
        assertEquals("a", manager.progress.value.currentChapterId)
        assertEquals(listOf("b"), manager.progress.value.queuedChapterIds)
        assertEquals(1, client.texts.size)

        succeed()
        assertEquals(1, manager.progress.value.completedSentences)
        assertEquals(2, manager.progress.value.totalSentences)
        succeed(3)

        assertEquals(listOf(QUEUED, GENERATING, READY), store.history["a"])
        assertEquals(listOf(QUEUED, GENERATING, READY), store.history["b"])
        assertEquals(6L, store.sizes["b"])
        assertTrue(hasFile("a", 1) && hasFile("b", 1))
        assertFalse(manager.progress.value.isRunning)
        assertEquals("start", controller.calls.first())
        assertTrue("update" in controller.calls)
        assertEquals("stop", controller.calls.last())
        assertEquals(1, store.interruptedResets)
    }

    @Test
    fun `a chapter already queued or generating is not added again`() = runTest {
        val manager = manager()
        enqueue(manager, "a", "b", "b")
        enqueue(manager, "a", "b")

        assertEquals(listOf("b"), manager.progress.value.queuedChapterIds)
        succeed(4)
        assertEquals(4, client.texts.size)
    }

    @Test
    fun `the first stop finishes the current chapter and drops the queue`() = runTest {
        val manager = manager()
        enqueue(manager, "a", "b")

        manager.requestStop()
        runCurrent()

        assertTrue(manager.progress.value.isSoftStopRequested)
        assertTrue(controller.softStopping)
        assertEquals(NONE, store.statuses["b"])
        succeed(2)
        assertEquals(READY, store.statuses["a"])
        assertEquals(2, client.texts.size)
        assertFalse(manager.progress.value.isRunning)
        assertEquals("stop", controller.calls.last())
    }

    @Test
    fun `the second stop aborts and deletes the partial audio`() = runTest {
        val manager = manager()
        enqueue(manager, "a", "b")
        succeed()
        assertTrue(hasFile("a", 0))

        manager.requestStop()
        manager.requestStop()
        assertFalse(manager.progress.value.isRunning)
        assertEquals("stop", controller.calls.last())
        runCurrent()

        assertFalse(storage.chapterDir("book", "a").exists())
        assertEquals(NONE, store.statuses["a"])
        assertEquals(NONE, store.statuses["b"])
        assertEquals(0L, store.sizes["a"])
        assertEquals(2, client.texts.size)
    }

    @Test
    fun `a chapter can be generated again right after aborting`() = runTest {
        val manager = manager()
        enqueue(manager, "a")
        succeed()

        manager.abort()
        enqueue(manager, "a")
        succeed(2)

        assertEquals(READY, store.statuses["a"])
        assertTrue(hasFile("a", 0) && hasFile("a", 1))
    }

    @Test
    fun `existing sentence files are reused`() = runTest {
        storage.saveSentenceAudio("book", "a", 0, SynthesizedAudio(byteArrayOf(1), AudioFormat.MP3, "url"))
        val manager = manager()
        enqueue(manager, "a")

        assertEquals(listOf("Closing of a here."), client.texts)
        succeed()
        assertEquals(READY, store.statuses["a"])
    }

    @Test
    fun `an error discards the chapter and cancels the queue`() = runTest {
        val manager = manager()
        enqueue(manager, "a", "b")
        succeed()

        client.fail()
        runCurrent()

        assertEquals("server unreachable", manager.progress.value.lastError)
        assertFalse(manager.progress.value.isRunning)
        assertFalse(storage.chapterDir("book", "a").exists())
        assertEquals(NONE, store.statuses["a"])
        assertEquals(NONE, store.statuses["b"])
        assertEquals("stop", controller.calls.last())

        manager.clearError()
        assertNull(manager.progress.value.lastError)
    }

    @Test
    fun `cancelling a book leaves the other books queued`() = runTest {
        val manager = manager()
        enqueue(manager, "a")
        manager.enqueueChapters("other", listOf("x"))
        runCurrent()
        succeed()

        val cancelled = manager.cancelBook("book")
        runCurrent()

        assertTrue(cancelled.isCompleted)
        assertFalse(storage.chapterDir("book", "a").exists())
        assertEquals(NONE, store.statuses["a"])
        assertEquals("other", manager.progress.value.bookId)
        succeed(2)
        assertEquals(READY, store.statuses["x"])
        assertNotNull(storage.findSentenceFile("other", "x", 1))
    }
}
