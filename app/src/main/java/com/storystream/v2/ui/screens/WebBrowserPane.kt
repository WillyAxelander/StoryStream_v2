package com.storystream.v2.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.storystream.v2.R
import com.storystream.v2.data.db.WebBookMatchCandidate
import com.storystream.v2.domain.web.PickedElementInfo
import com.storystream.v2.domain.web.PickerMode

@Composable
internal fun WebBrowserPane(
    viewModel: WebBrowserViewModel,
    onOpenPlayer: () -> Unit,
    onOpenBook: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val recentPages by viewModel.recentPages.collectAsStateWithLifecycle()
    val siteProfiles by viewModel.siteProfiles.collectAsStateWithLifecycle()
    val webBooks by viewModel.activeWebBooks.collectAsStateWithLifecycle()

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var showLibrarySheet by remember { mutableStateOf(false) }
    var showSaveProfileDialog by remember { mutableStateOf(false) }
    var showSaveWebBookDialog by remember { mutableStateOf(false) }

    val focusManager = LocalFocusManager.current

    fun ensureScriptAndRun(jsCall: String, onResult: ((String?) -> Unit)? = null) {
        val wv = webViewRef ?: return
        val script = viewModel.webScriptLoader.load()
        wv.evaluateJavascript(script) {
            wv.evaluateJavascript(jsCall) { value ->
                onResult?.invoke(value)
            }
        }
    }

    fun navigateTo(raw: String) {
        val target = viewModel.resolveNavigationUrl(raw)
        if (target.isEmpty()) return
        focusManager.clearFocus()
        val existing = webViewRef
        if (existing != null) {
            existing.loadUrl(target)
        }
    }

    /** The whole page, read with the site's saved profile if it has one. */
    fun pageExtractionJs(): String {
        val profile = viewModel.activeSiteProfile
        return if (profile != null) {
            WebBrowserRules.buildExtractBySelectorJs(
                contentSelectorLiteral = viewModel.jsStringLiteral(profile.contentSelector),
                nextSelectorLiteral = profile.nextChapterSelector?.let(viewModel::jsStringLiteral),
            )
        } else {
            "window.__storystream && window.__storystream.extractAuto()"
        }
    }

    fun triggerReadPage() {
        ensureScriptAndRun(pageExtractionJs()) { raw ->
            viewModel.onExtractionResult(raw, startPlayback = true)
        }
    }

    fun triggerAutoAppend(book: WebBookMatchCandidate) {
        if (webViewRef == null) return
        val pageUrl = viewModel.currentUrl
        viewModel.onAutoAppendStarted(pageUrl)
        ensureScriptAndRun(pageExtractionJs()) { raw ->
            viewModel.onAutoAppendResult(raw, book, pageUrl)
        }
    }

    fun triggerReadPickedArea(selector: String) {
        val nextSel = viewModel.pickedNextLinkSelector ?: viewModel.activeSiteProfile?.nextChapterSelector
        val js = WebBrowserRules.buildExtractBySelectorJs(
            contentSelectorLiteral = viewModel.jsStringLiteral(selector),
            nextSelectorLiteral = nextSel?.let(viewModel::jsStringLiteral),
        )
        ensureScriptAndRun("window.__storystream && window.__storystream.stopPicker()")
        ensureScriptAndRun(js) { raw ->
            viewModel.onExtractionResult(raw, startPlayback = true)
        }
    }

    fun triggerSelectionRead(readFromHere: Boolean) {
        ensureScriptAndRun("window.__storystream && window.__storystream.getSelectionPayload()") { raw ->
            viewModel.onSelectionResult(raw, readFromHere = readFromHere)
        }
    }

    // Intercept system back button when WebView can go back.
    BackHandler(enabled = viewModel.canGoBack && viewModel.currentUrl.isNotBlank()) {
        webViewRef?.goBack()
    }

    // Sync in-page sentence highlighting with active browser reading session.
    val isReadingThisPage = viewModel.browserSessionId != null &&
        viewModel.browserSessionId == playback.sessionId &&
        playback.isActive
    LaunchedEffect(isReadingThisPage, playback.currentIndex, playback.currentSentence) {
        if (isReadingThisPage) {
            val sentence = playback.currentSentence
            if (!sentence.isNullOrBlank()) {
                ensureScriptAndRun(WebBrowserRules.buildHighlightJs(viewModel.jsStringLiteral(sentence)))
            }
        } else if (viewModel.currentUrl.isNotBlank()) {
            webViewRef?.evaluateJavascript(
                "window.__storystream && window.__storystream.clearHighlight()",
                null,
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { wv ->
                val bundle = Bundle()
                wv.saveState(bundle)
                viewModel.webViewState = bundle
                wv.destroy()
            }
            webViewRef = null
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        AddressBar(
            addressInput = viewModel.addressInput,
            isLoading = viewModel.isLoading,
            loadProgress = viewModel.loadProgress,
            canGoBack = viewModel.canGoBack,
            canGoForward = viewModel.canGoForward,
            hasLoadedPage = viewModel.currentUrl.isNotBlank(),
            isBookmarked = viewModel.isCurrentPageBookmarked,
            onAddressChange = viewModel::onAddressInputChange,
            onGo = { navigateTo(viewModel.addressInput) },
            onBack = { webViewRef?.goBack() },
            onForward = { webViewRef?.goForward() },
            onReloadOrStop = {
                if (viewModel.isLoading) webViewRef?.stopLoading() else webViewRef?.reload()
            },
            onToggleBookmark = viewModel::toggleBookmark,
            onOpenBookmarks = { showLibrarySheet = true },
        )

        Box(modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            if (viewModel.currentUrl.isBlank()) {
                BrowserHomePlaceholder(
                    bookmarks = bookmarks,
                    recentPages = recentPages,
                    siteProfiles = siteProfiles,
                    onOpenUrl = ::navigateTo,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                val bgColor = MaterialTheme.colorScheme.background.toArgb()
                BrowserWebView(
                    initialUrl = viewModel.currentUrl,
                    savedState = viewModel.webViewState,
                    backgroundColorArgb = bgColor,
                    scriptProvider = { viewModel.webScriptLoader.load() },
                    onWebViewReady = { webViewRef = it },
                    onPageStarted = viewModel::onPageStarted,
                    onPageFinished = viewModel::onPageFinished,
                    onTitleReceived = viewModel::onTitleReceived,
                    onProgressChanged = viewModel::onProgressChanged,
                    onNavigationChanged = viewModel::onNavigationStateChanged,
                    onElementPicked = viewModel::onElementPickedFromJs,
                    modifier = Modifier.fillMaxSize().clipToBounds(),
                )
            }

            // Floating Tap-to-Pick panel
            androidx.compose.animation.AnimatedVisibility(
                visible = viewModel.pickerMode != null,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(12.dp),
            ) {
                PickerControlCard(
                    mode = viewModel.pickerMode ?: PickerMode.CONTENT,
                    picked = viewModel.pickedElement,
                    hasNextLink = !viewModel.pickedNextLinkSelector.isNullOrBlank(),
                    onExpandParent = {
                        ensureScriptAndRun("window.__storystream && window.__storystream.expandPickerSelection()")
                    },
                    onReadPicked = { info -> triggerReadPickedArea(info.selector) },
                    onPickNextLink = {
                        viewModel.enterPicker(PickerMode.NEXT_LINK)
                        ensureScriptAndRun("window.__storystream && window.__storystream.startPicker('nextLink')")
                    },
                    onSaveProfile = { showSaveProfileDialog = true },
                    onCancel = {
                        viewModel.exitPicker()
                        ensureScriptAndRun("window.__storystream && window.__storystream.stopPicker()")
                    },
                )
            }
        }

        val matched = viewModel.matchedWebBook
        if (matched != null && viewModel.pickerMode == null && !viewModel.isLoading) {
            NewChapterBanner(
                bookTitle = matched.title,
                appending = viewModel.appendingUrl == viewModel.currentUrl,
                onAppend = { triggerAutoAppend(matched) },
                onDismiss = viewModel::dismissMatchedWebBook,
            )
        }

        if (viewModel.currentUrl.isNotBlank()) {
            BrowserActionBar(
                hasSavedProfile = viewModel.activeSiteProfile != null,
                pickerActive = viewModel.pickerMode != null,
                nextUrl = viewModel.lastExtraction?.nextUrl,
                canSaveWebBook = viewModel.lastExtraction != null,
                showReaderView = isReadingThisPage,
                onReadPage = ::triggerReadPage,
                onTogglePicker = {
                    if (viewModel.pickerMode != null) {
                        viewModel.exitPicker()
                        ensureScriptAndRun("window.__storystream && window.__storystream.stopPicker()")
                    } else {
                        viewModel.enterPicker(PickerMode.CONTENT)
                        ensureScriptAndRun("window.__storystream && window.__storystream.startPicker('content')")
                    }
                },
                onReadSelection = { triggerSelectionRead(readFromHere = false) },
                onReadFromHere = { triggerSelectionRead(readFromHere = true) },
                onNextPage = { url -> navigateTo(url) },
                onSaveWebBook = { showSaveWebBookDialog = true },
                onOpenReaderView = onOpenPlayer,
            )
        }
    }

    if (showLibrarySheet) {
        BrowserLibrarySheet(
            bookmarks = bookmarks,
            recentPages = recentPages,
            siteProfiles = siteProfiles,
            onNavigate = ::navigateTo,
            onRemoveEntry = viewModel::removeHistoryEntry,
            onClearHistory = viewModel::clearHistory,
            onDeleteProfile = viewModel::deleteSiteProfile,
            onDismiss = { showLibrarySheet = false },
        )
    }

    if (showSaveProfileDialog) {
        val selector = viewModel.pickedElement?.selector ?: viewModel.lastExtraction?.selector.orEmpty()
        SaveSiteProfileDialog(
            url = viewModel.currentUrl,
            initialName = viewModel.activeSiteProfile?.name.orEmpty(),
            contentSelector = selector,
            nextLinkSelector = viewModel.pickedNextLinkSelector ?: viewModel.activeSiteProfile?.nextChapterSelector,
            onSave = viewModel::saveCurrentSiteProfile,
            onDismiss = { showSaveProfileDialog = false },
        )
    }

    if (showSaveWebBookDialog) {
        val extracted = viewModel.lastExtraction
        SaveWebBookDialog(
            defaultTitle = WebBrowserRules.displayTitle(
                extracted?.title.orEmpty(),
                viewModel.pageTitle,
                viewModel.currentUrl,
            ),
            defaultChapterTitle = extracted?.title?.ifBlank { viewModel.pageTitle }.orEmpty(),
            existingWebBooks = webBooks,
            onCreateNew = { bookTitle, chapterTitle ->
                viewModel.saveAsNewWebBook(bookTitle, chapterTitle, onCreated = onOpenBook)
            },
            onAppendExisting = { bookId, bookTitle, chapterTitle ->
                viewModel.appendToExistingWebBook(bookId, bookTitle, chapterTitle)
            },
            onDismiss = { showSaveWebBookDialog = false },
        )
    }
}

@Composable
private fun AddressBar(
    addressInput: String,
    isLoading: Boolean,
    loadProgress: Int,
    canGoBack: Boolean,
    canGoForward: Boolean,
    hasLoadedPage: Boolean,
    isBookmarked: Boolean,
    onAddressChange: (String) -> Unit,
    onGo: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenBookmarks: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            IconButton(onClick = onBack, enabled = canGoBack, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = onForward, enabled = canGoForward, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = stringResource(R.string.browser_forward),
                    modifier = Modifier.size(20.dp),
                )
            }
            OutlinedTextField(
                value = addressInput,
                onValueChange = onAddressChange,
                placeholder = {
                    Text(
                        stringResource(R.string.browser_address_placeholder),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go,
                    autoCorrectEnabled = false,
                ),
                keyboardActions = KeyboardActions(onGo = { onGo() }),
                trailingIcon = {
                    if (hasLoadedPage) {
                        IconButton(onClick = onReloadOrStop, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = if (isLoading) Icons.Outlined.Close else Icons.Outlined.Refresh,
                                contentDescription = stringResource(
                                    if (isLoading) R.string.action_stop else R.string.browser_reload,
                                ),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                },
                modifier = Modifier.weight(1f),
            )
            if (hasLoadedPage) {
                IconButton(onClick = onToggleBookmark, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = if (isBookmarked) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                        contentDescription = stringResource(R.string.browser_bookmark_toggle),
                        tint = if (isBookmarked) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            IconButton(onClick = onOpenBookmarks, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Outlined.Bookmarks,
                    contentDescription = stringResource(R.string.browser_sheet_bookmarks),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (isLoading && loadProgress in 1..99) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                drawStopIndicator = {},
            )
        } else {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun NewChapterBanner(
    bookTitle: String,
    appending: Boolean,
    onAppend: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.browser_new_chapter_for, bookTitle),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onAppend, enabled = !appending) {
                Text(stringResource(R.string.browser_append))
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.action_dismiss),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun BrowserActionBar(
    hasSavedProfile: Boolean,
    pickerActive: Boolean,
    nextUrl: String?,
    canSaveWebBook: Boolean,
    showReaderView: Boolean,
    onReadPage: () -> Unit,
    onTogglePicker: () -> Unit,
    onReadSelection: () -> Unit,
    onReadFromHere: () -> Unit,
    onNextPage: (String) -> Unit,
    onSaveWebBook: () -> Unit,
    onOpenReaderView: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(onClick = onReadPage) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(
                            if (hasSavedProfile) R.string.browser_read_with_profile else R.string.browser_read_page,
                        ),
                    )
                }
                FilterChip(
                    selected = pickerActive,
                    onClick = onTogglePicker,
                    label = { Text(stringResource(R.string.browser_pick_area)) },
                    leadingIcon = {
                        Icon(Icons.Outlined.TouchApp, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                )
                AssistChip(
                    onClick = onReadSelection,
                    label = { Text(stringResource(R.string.browser_read_selection)) },
                    leadingIcon = {
                        Icon(Icons.Outlined.FormatQuote, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                )
                AssistChip(
                    onClick = onReadFromHere,
                    label = { Text(stringResource(R.string.browser_read_from_here)) },
                    leadingIcon = {
                        Icon(Icons.Outlined.SelectAll, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                )
                if (showReaderView) {
                    AssistChip(
                        onClick = onOpenReaderView,
                        label = { Text(stringResource(R.string.browser_reader_view)) },
                        leadingIcon = {
                            Icon(
                                Icons.AutoMirrored.Rounded.MenuBook,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                }
                if (!nextUrl.isNullOrBlank()) {
                    AssistChip(
                        onClick = { onNextPage(nextUrl) },
                        label = { Text(stringResource(R.string.browser_next_page)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                    )
                }
                if (canSaveWebBook) {
                    AssistChip(
                        onClick = onSaveWebBook,
                        label = { Text(stringResource(R.string.browser_add_web_book)) },
                        leadingIcon = {
                            Icon(Icons.Outlined.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PickerControlCard(
    mode: PickerMode,
    picked: PickedElementInfo?,
    hasNextLink: Boolean,
    onExpandParent: () -> Unit,
    onReadPicked: (PickedElementInfo) -> Unit,
    onPickNextLink: () -> Unit,
    onSaveProfile: () -> Unit,
    onCancel: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(
                        if (mode == PickerMode.NEXT_LINK) {
                            R.string.browser_picker_hint_next
                        } else {
                            R.string.browser_picker_hint_content
                        },
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.action_cancel))
                }
            }

            if (picked != null && mode == PickerMode.CONTENT) {
                Text(
                    text = "<${picked.tagName}> · ${picked.wordCount} words" +
                        if (hasNextLink) " · Next link set" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (picked.previewText.isNotBlank()) {
                    Text(
                        text = picked.previewText,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(onClick = { onReadPicked(picked) }) {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.browser_read_area))
                    }
                    if (picked.canExpandParent) {
                        OutlinedButton(onClick = onExpandParent) {
                            Icon(Icons.Rounded.UnfoldMore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.browser_expand_parent))
                        }
                    }
                    OutlinedButton(onClick = onPickNextLink) {
                        Text(stringResource(R.string.browser_pick_next_link))
                    }
                    OutlinedButton(onClick = onSaveProfile) {
                        Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.browser_save_profile))
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BrowserWebView(
    initialUrl: String,
    savedState: Bundle?,
    backgroundColorArgb: Int,
    scriptProvider: () -> String,
    onWebViewReady: (WebView) -> Unit,
    onPageStarted: (String) -> Unit,
    onPageFinished: (String, String) -> Unit,
    onTitleReceived: (String) -> Unit,
    onProgressChanged: (Int) -> Unit,
    onNavigationChanged: (Boolean, Boolean) -> Unit,
    onElementPicked: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            val webView = WebView(context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                setBackgroundColor(backgroundColorArgb)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    useWideViewPort = true
                    loadWithOverviewMode = true
                    builtInZoomControls = true
                    displayZoomControls = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    mediaPlaybackRequiresUserGesture = true
                }
                val cookies = CookieManager.getInstance()
                cookies.setAcceptCookie(true)
                cookies.setAcceptThirdPartyCookies(this, true)

                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun onElementPicked(json: String) {
                            mainHandler.post { onElementPicked(json) }
                        }
                    },
                    BRIDGE_NAME,
                )

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean {
                        val scheme = request?.url?.scheme?.lowercase()
                        return scheme != "http" && scheme != "https"
                    }

                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        if (!url.isNullOrBlank()) onPageStarted(url)
                        if (view != null) onNavigationChanged(view.canGoBack(), view.canGoForward())
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        if (view != null) {
                            onNavigationChanged(view.canGoBack(), view.canGoForward())
                            view.evaluateJavascript(scriptProvider(), null)
                            if (!url.isNullOrBlank()) {
                                onPageFinished(url, view.title.orEmpty())
                            }
                        }
                    }
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        onProgressChanged(newProgress)
                    }

                    override fun onReceivedTitle(view: WebView?, title: String?) {
                        if (!title.isNullOrBlank()) onTitleReceived(title)
                    }
                }

                if (savedState != null && restoreState(savedState) != null) {
                    onNavigationChanged(canGoBack(), canGoForward())
                } else if (initialUrl.isNotBlank()) {
                    loadUrl(initialUrl)
                }
            }
            onWebViewReady(webView)
            FrameLayout(context).apply {
                clipChildren = true
                clipToPadding = true
                addView(webView)
            }
        },
    )
}

private const val BRIDGE_NAME = "StoryStreamBridge"
