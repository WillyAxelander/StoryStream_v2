package com.storystream.v2.ui.screens

import android.os.Bundle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.storystream.v2.data.db.BrowserEntryEntity
import com.storystream.v2.data.db.SiteProfileEntity
import com.storystream.v2.data.db.WebBookMatchCandidate
import com.storystream.v2.data.library.BookRepository
import com.storystream.v2.data.web.BrowserHistoryRepository
import com.storystream.v2.data.web.SiteProfileRepository
import com.storystream.v2.data.web.UrlHostHelper
import com.storystream.v2.domain.web.PickedElementInfo
import com.storystream.v2.domain.web.PickerMode
import com.storystream.v2.domain.web.WebBookUrlMatcher
import com.storystream.v2.domain.web.WebBridgeParser
import com.storystream.v2.domain.web.WebExtractionResult
import com.storystream.v2.domain.web.WebScriptLoader
import com.storystream.v2.player.PlaybackState
import com.storystream.v2.player.StreamingTtsEngine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class LiveTabMode {
    BROWSER,
    QUICK_READ,
}

class WebBrowserViewModel(
    private val siteProfileRepository: SiteProfileRepository,
    private val browserHistoryRepository: BrowserHistoryRepository,
    private val bookRepository: BookRepository,
    private val webBridgeParser: WebBridgeParser,
    val webScriptLoader: WebScriptLoader,
    private val streamingTtsEngine: StreamingTtsEngine,
    private val json: Json,
) : ViewModel() {

    val playback: StateFlow<PlaybackState> = streamingTtsEngine.state

    val bookmarks: StateFlow<List<BrowserEntryEntity>> = browserHistoryRepository
        .observeBookmarks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recentPages: StateFlow<List<BrowserEntryEntity>> = browserHistoryRepository
        .observeRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val siteProfiles: StateFlow<List<SiteProfileEntity>> = siteProfileRepository
        .observeProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activeWebBooks: StateFlow<List<BookSummary>> = bookRepository
        .observeActiveWebBooks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var activeTab by mutableStateOf(LiveTabMode.BROWSER)
        private set

    var addressInput by mutableStateOf("")
        private set

    var currentUrl by mutableStateOf("")
        private set

    var pageTitle by mutableStateOf("")
        private set

    var isLoading by mutableStateOf(false)
        private set

    var loadProgress by mutableIntStateOf(0)
        private set

    var canGoBack by mutableStateOf(false)
        private set

    var canGoForward by mutableStateOf(false)
        private set

    var isCurrentPageBookmarked by mutableStateOf(false)
        private set

    var activeSiteProfile by mutableStateOf<SiteProfileEntity?>(null)
        private set

    var pickerMode by mutableStateOf<PickerMode?>(null)
        private set

    var pickedElement by mutableStateOf<PickedElementInfo?>(null)
        private set

    var pickedNextLinkSelector by mutableStateOf<String?>(null)
        private set

    var lastExtraction by mutableStateOf<WebExtractionResult?>(null)
        private set

    /** Tracks the active TTS session launched from the current webpage for in-page highlighting. */
    var browserSessionId by mutableStateOf<String?>(null)
        private set

    /** Saved WebView state (history + scroll position) preserved across tab switches. */
    var webViewState: Bundle? = null

    var statusMessage by mutableStateOf<String?>(null)
        private set

    private var webBookCandidates by mutableStateOf(emptyList<WebBookMatchCandidate>())

    /** Pages whose "new chapter" banner the user closed. */
    private var dismissedMatchUrls by mutableStateOf(emptySet<String>())

    /** The web book the current page looks like a new chapter of. */
    val matchedWebBook: WebBookMatchCandidate? by derivedStateOf {
        if (currentUrl in dismissedMatchUrls) {
            null
        } else {
            WebBookUrlMatcher.findMatchingBook(currentUrl, webBookCandidates)
        }
    }

    /** The page being appended with one tap, to ignore a second tap. */
    var appendingUrl by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch {
            bookRepository.observeWebBookMatchCandidates().collect { webBookCandidates = it }
        }
    }

    fun selectTab(mode: LiveTabMode) {
        activeTab = mode
    }

    fun onAddressInputChange(value: String) {
        addressInput = value
    }

    fun resolveNavigationUrl(rawInput: String): String {
        val url = UrlHostHelper.normalizeUserInputToUrl(rawInput)
        if (url.isNotEmpty()) {
            addressInput = url
            if (currentUrl.isBlank()) {
                currentUrl = url
                isLoading = true
                loadProgress = 10
            }
        }
        return url
    }

    fun onPageStarted(url: String) {
        currentUrl = url
        addressInput = url
        isLoading = true
        loadProgress = 10
        pickerMode = null
        pickedElement = null
        pickedNextLinkSelector = null
        lastExtraction = null
        browserSessionId = null
        appendingUrl = null
        refreshPageMetadata(url)
    }

    fun onPageFinished(url: String, title: String) {
        currentUrl = url
        addressInput = url
        if (title.isNotBlank()) pageTitle = title
        isLoading = false
        loadProgress = 100
        refreshPageMetadata(url)
        viewModelScope.launch {
            browserHistoryRepository.recordVisit(url, title.ifBlank { url })
        }
    }

    fun onTitleReceived(title: String) {
        if (title.isNotBlank()) pageTitle = title
    }

    fun onProgressChanged(progress: Int) {
        loadProgress = progress.coerceIn(0, 100)
        if (progress >= 100) isLoading = false
    }

    fun onNavigationStateChanged(back: Boolean, forward: Boolean) {
        canGoBack = back
        canGoForward = forward
    }

    private fun refreshPageMetadata(url: String) {
        viewModelScope.launch {
            isCurrentPageBookmarked = browserHistoryRepository.isBookmarked(url)
            activeSiteProfile = siteProfileRepository.findForUrl(url)
        }
    }

    fun toggleBookmark() {
        val url = currentUrl
        if (url.isBlank()) return
        viewModelScope.launch {
            val nowBookmarked = browserHistoryRepository.toggleBookmark(url, pageTitle.ifBlank { url })
            isCurrentPageBookmarked = nowBookmarked
            statusMessage = if (nowBookmarked) "Bookmarked page" else "Removed bookmark"
        }
    }

    fun removeHistoryEntry(url: String) {
        viewModelScope.launch {
            browserHistoryRepository.removeEntry(url)
            if (url == currentUrl) isCurrentPageBookmarked = false
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            browserHistoryRepository.clearHistory()
            statusMessage = "Cleared recent browsing history"
        }
    }

    fun deleteSiteProfile(id: String) {
        viewModelScope.launch {
            siteProfileRepository.deleteProfile(id)
            if (activeSiteProfile?.id == id) activeSiteProfile = null
            statusMessage = "Deleted site profile"
        }
    }

    fun enterPicker(mode: PickerMode) {
        pickerMode = mode
        if (mode == PickerMode.CONTENT) {
            pickedElement = null
        }
    }

    fun exitPicker() {
        pickerMode = null
        pickedElement = null
    }

    fun onElementPickedFromJs(rawJson: String) {
        val info = webBridgeParser.parsePickedElement(rawJson, currentUrl.ifBlank { null }) ?: return
        when (info.mode) {
            PickerMode.CONTENT -> {
                pickedElement = info
            }
            PickerMode.NEXT_LINK -> {
                pickedNextLinkSelector = info.selector
                pickerMode = PickerMode.CONTENT
                statusMessage = "Captured Next Chapter link"
            }
        }
    }

    fun saveCurrentSiteProfile(name: String) {
        val url = currentUrl
        val contentSelector = pickedElement?.selector ?: lastExtraction?.selector
        if (url.isBlank() || contentSelector.isNullOrBlank()) {
            statusMessage = "Pick a content container first"
            return
        }
        viewModelScope.launch {
            runCatching {
                siteProfileRepository.saveProfile(
                    url = url,
                    name = name,
                    contentSelector = contentSelector,
                    nextChapterSelector = pickedNextLinkSelector ?: activeSiteProfile?.nextChapterSelector,
                )
            }.onSuccess { saved ->
                activeSiteProfile = saved
                statusMessage = "Saved site profile for ${saved.host}"
            }.onFailure { error ->
                statusMessage = error.message ?: "Could not save site profile"
            }
        }
    }

    fun onExtractionResult(rawJson: String?, startPlayback: Boolean = true) {
        val page = currentUrl
        val parsed = webBridgeParser.parseExtraction(rawJson, page)
        parsed.onSuccess { result ->
            lastExtraction = result
            if (startPlayback) {
                val title = WebBrowserRules.displayTitle(result.title, pageTitle, page)
                streamingTtsEngine.startSession(title, result.text)
                browserSessionId = streamingTtsEngine.state.value.sessionId
                pickerMode = null
                pickedElement = null
            }
        }.onFailure { error ->
            statusMessage = error.message ?: "Could not extract readable text from this page"
        }
    }

    fun onSelectionResult(rawJson: String?, readFromHere: Boolean) {
        val payload = webBridgeParser.parseSelection(rawJson)
        if (payload == null || !payload.hasSelection) {
            statusMessage = "Highlight text on the page first"
            return
        }
        val text = if (readFromHere) {
            payload.fromSelectionText.ifBlank { payload.selectedText }
        } else {
            payload.selectedText
        }.trim()
        if (text.isEmpty()) {
            statusMessage = "Highlight text on the page first"
            return
        }
        val title = WebBrowserRules.displayTitle(payload.title, pageTitle, currentUrl)
        streamingTtsEngine.startSession(title, text)
        browserSessionId = streamingTtsEngine.state.value.sessionId
    }

    fun saveAsNewWebBook(
        bookTitle: String,
        chapterTitle: String,
        onCreated: (String) -> Unit,
    ) {
        val extracted = lastExtraction
        if (extracted == null || extracted.text.isBlank()) {
            statusMessage = "Extract or read the page before saving as a Web Book"
            return
        }
        val cleanBookTitle = bookTitle.trim().ifEmpty {
            WebBrowserRules.displayTitle(extracted.title, pageTitle, currentUrl)
        }
        val cleanChapterTitle = chapterTitle.trim().ifEmpty {
            extracted.title.ifBlank { pageTitle.ifBlank { "Chapter 1" } }
        }
        viewModelScope.launch {
            runCatching {
                bookRepository.createWebBook(
                    title = cleanBookTitle,
                    chapterTitle = cleanChapterTitle,
                    rawText = extracted.text,
                    sourceUrl = currentUrl,
                    siteProfileId = activeSiteProfile?.id,
                )
            }.onSuccess { bookId ->
                statusMessage = "Saved \"$cleanBookTitle\" to Library"
                onCreated(bookId)
            }.onFailure { error ->
                statusMessage = error.message ?: "Could not save Web Book"
            }
        }
    }

    fun appendToExistingWebBook(
        bookId: String,
        bookTitle: String,
        chapterTitle: String,
    ) {
        val extracted = lastExtraction
        if (extracted == null || extracted.text.isBlank()) {
            statusMessage = "Extract or read the page before appending"
            return
        }
        val cleanChapterTitle = chapterTitle.trim().ifEmpty {
            extracted.title.ifBlank { pageTitle.ifBlank { "Next Chapter" } }
        }
        viewModelScope.launch {
            runCatching {
                bookRepository.appendChapterToBook(
                    bookId = bookId,
                    chapterTitle = cleanChapterTitle,
                    rawText = extracted.text,
                    sourceUrl = currentUrl.ifBlank { null },
                )
            }.onSuccess {
                statusMessage = "Added chapter to \"$bookTitle\""
            }.onFailure { error ->
                statusMessage = error.message ?: "Could not append chapter"
            }
        }
    }

    fun dismissMatchedWebBook() {
        dismissedMatchUrls = dismissedMatchUrls + currentUrl
    }

    fun onAutoAppendStarted(pageUrl: String) {
        appendingUrl = pageUrl
    }

    /** Appends what was extracted from [pageUrl] to [book], unless the browser has moved on. */
    fun onAutoAppendResult(rawJson: String?, book: WebBookMatchCandidate, pageUrl: String) {
        if (currentUrl != pageUrl) return
        webBridgeParser.parseExtraction(rawJson, pageUrl).onSuccess { result ->
            lastExtraction = result
            viewModelScope.launch {
                runCatching {
                    bookRepository.appendChapterToBook(
                        bookId = book.id,
                        chapterTitle = result.title.ifBlank { pageTitle },
                        rawText = result.text,
                        sourceUrl = pageUrl,
                    )
                }.onSuccess {
                    // The book's saved page is now this one, which takes the banner away.
                    statusMessage = "Added chapter to ${book.title}"
                }.onFailure { error ->
                    statusMessage = error.message ?: "Could not append chapter"
                    appendingUrl = null
                }
            }
        }.onFailure { error ->
            statusMessage = error.message ?: "Could not extract readable text from this page"
            appendingUrl = null
        }
    }

    fun consumeStatusMessage() {
        statusMessage = null
    }

    fun jsStringLiteral(value: String): String = json.encodeToString(value)

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as StoryStreamApplication).container
                WebBrowserViewModel(
                    siteProfileRepository = container.siteProfileRepository,
                    browserHistoryRepository = container.browserHistoryRepository,
                    bookRepository = container.bookRepository,
                    webBridgeParser = container.webBridgeParser,
                    webScriptLoader = container.webScriptLoader,
                    streamingTtsEngine = container.streamingTtsEngine,
                    json = container.json,
                )
            }
        }
    }
}

object WebBrowserRules {
    fun displayTitle(extractedTitle: String, pageTitle: String, pageUrl: String): String {
        val candidate = extractedTitle.trim().ifEmpty { pageTitle.trim() }
        if (candidate.isNotEmpty()) return candidate
        return UrlHostHelper.extractNormalizedHost(pageUrl) ?: "Web Page"
    }

    fun buildExtractBySelectorJs(
        contentSelectorLiteral: String,
        nextSelectorLiteral: String?,
    ): String {
        val nextArg = nextSelectorLiteral ?: "null"
        return "window.__storystream && window.__storystream.extractBySelector($contentSelectorLiteral, $nextArg)"
    }

    fun buildHighlightJs(sentenceLiteral: String): String =
        "window.__storystream && window.__storystream.highlightSentence($sentenceLiteral)"
}
