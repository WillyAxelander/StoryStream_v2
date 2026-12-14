package com.storystream.v2.data

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import com.storystream.v2.data.db.StoryStreamDatabase
import com.storystream.v2.data.generation.AndroidGenerationForegroundController
import com.storystream.v2.data.generation.OfflineGenerationManager
import com.storystream.v2.data.library.BookRepository
import com.storystream.v2.data.pronunciation.PronunciationRepository
import com.storystream.v2.data.settings.DataStoreSettingsRepository
import com.storystream.v2.data.settings.SettingsRepository
import com.storystream.v2.data.storage.BookAudioStorage
import com.storystream.v2.data.storage.LiveCacheManager
import com.storystream.v2.data.tts.KokoroClient
import com.storystream.v2.data.tts.KokoroHttpClient
import com.storystream.v2.data.web.BrowserHistoryRepository
import com.storystream.v2.data.web.SiteProfileRepository
import com.storystream.v2.domain.cleaning.TextCleaningPipeline
import com.storystream.v2.domain.export.AudioExportManager
import com.storystream.v2.domain.importer.BookFileImporter
import com.storystream.v2.domain.importer.EpubImporter
import com.storystream.v2.domain.importer.PdfImporter
import com.storystream.v2.domain.importer.TxtImporter
import com.storystream.v2.domain.text.SentenceSplitter
import com.storystream.v2.domain.web.WebBridgeParser
import com.storystream.v2.domain.web.WebScriptLoader
import com.storystream.v2.overlay.SubtitleOverlayController
import com.storystream.v2.player.BookPlaybackCoordinator
import com.storystream.v2.player.ExoPlayerPlaybackAdapter
import com.storystream.v2.player.StreamingTtsEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

/** App-wide dependencies, created once by the application. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settingsRepository: SettingsRepository = DataStoreSettingsRepository(appContext.settingsDataStore)
    val liveCacheManager = LiveCacheManager(appContext.cacheDir.resolve(LiveCacheManager.DIRECTORY_NAME))
    val okHttpClient = OkHttpClient()
    val json = Json { ignoreUnknownKeys = true }
    val kokoroClient: KokoroClient = KokoroHttpClient(okHttpClient, json)
    val serverStatusMonitor = ServerStatusMonitor(settingsRepository, kokoroClient, applicationScope)
    val sentenceSplitter = SentenceSplitter()
    val textCleaningPipeline = TextCleaningPipeline()
    val playbackAdapter = ExoPlayerPlaybackAdapter(appContext)
    val streamingTtsEngine = StreamingTtsEngine(
        kokoroClient = kokoroClient,
        settingsRepository = settingsRepository,
        liveCacheManager = liveCacheManager,
        playbackAdapter = playbackAdapter,
        sentenceSplitter = sentenceSplitter,
        // The engine is confined to the main thread, where the UI calls it.
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    )

    val database by lazy { StoryStreamDatabase.build(appContext) }
    val bookAudioStorage by lazy {
        BookAudioStorage(appContext.filesDir.resolve(BookAudioStorage.DIRECTORY_NAME))
    }
    val bookRepository by lazy {
        BookRepository(
            database = database,
            audioStorage = bookAudioStorage,
            sentenceSplitter = sentenceSplitter,
            textCleaningPipeline = textCleaningPipeline,
        )
    }
    val foregroundController by lazy { AndroidGenerationForegroundController(appContext) }
    val offlineGenerationManager by lazy {
        OfflineGenerationManager(
            bookStore = bookRepository,
            audioStorage = bookAudioStorage,
            kokoroClient = kokoroClient,
            settingsRepository = settingsRepository,
            sentenceSplitter = sentenceSplitter,
            foregroundController = foregroundController,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        )
    }
    val bookPlaybackCoordinator by lazy {
        BookPlaybackCoordinator(
            bookRepository = bookRepository,
            bookAudioStorage = bookAudioStorage,
            settingsRepository = settingsRepository,
            sentenceSplitter = sentenceSplitter,
            streamingTtsEngine = streamingTtsEngine,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        )
    }
    val subtitleOverlayController = SubtitleOverlayController(appContext)
    val audioExportManager by lazy { AudioExportManager(appContext, bookRepository, bookAudioStorage) }
    val pronunciationRepository by lazy { PronunciationRepository(database.pronunciationRuleDao()) }
    val siteProfileRepository by lazy { SiteProfileRepository(database.siteProfileDao()) }
    val browserHistoryRepository by lazy { BrowserHistoryRepository(database.browserEntryDao()) }
    val webBridgeParser = WebBridgeParser(json)
    val webScriptLoader = WebScriptLoader(appContext)
    val bookFileImporter by lazy {
        BookFileImporter(
            context = appContext,
            bookRepository = bookRepository,
            txtImporter = TxtImporter(),
            epubImporter = EpubImporter(),
            pdfImporter = PdfImporter(appContext),
        )
    }
}
