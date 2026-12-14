package com.storystream.v2.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.storystream.v2.R
import com.storystream.v2.player.PlaybackState

/** Items in front of the sentences: the input and the sticky controls. */
private const val ITEMS_BEFORE_SENTENCES = 2

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LiveScreen(
    modifier: Modifier = Modifier,
    onOpenSettings: () -> Unit = {},
    onOpenPlayer: () -> Unit = {},
    onOpenBook: (String) -> Unit = {},
    viewModel: LiveViewModel = viewModel(factory = LiveViewModel.Factory),
    browserViewModel: WebBrowserViewModel = viewModel(factory = WebBrowserViewModel.Factory),
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val statusMsg = browserViewModel.statusMessage
    LaunchedEffect(statusMsg) {
        if (statusMsg != null) {
            snackbarHostState.showSnackbar(statusMsg)
            browserViewModel.consumeStatusMessage()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            LiveModeSwitcher(
                selected = browserViewModel.activeTab,
                onSelect = browserViewModel::selectTab,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            )
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // Keep WebBrowserPane mounted so switching to Quick Read preserves the open webpage.
                WebBrowserPane(
                    viewModel = browserViewModel,
                    onOpenPlayer = onOpenPlayer,
                    onOpenBook = onOpenBook,
                    modifier = Modifier.fillMaxSize(),
                )
                if (browserViewModel.activeTab == LiveTabMode.QUICK_READ) {
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        QuickReadPane(
                            viewModel = viewModel,
                            onOpenSettings = onOpenSettings,
                            onOpenPlayer = onOpenPlayer,
                        )
                    }
                }
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 56.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiveModeSwitcher(
    selected: LiveTabMode,
    onSelect: (LiveTabMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = listOf(
        LiveTabMode.BROWSER to stringResource(R.string.live_tab_browser),
        LiveTabMode.QUICK_READ to stringResource(R.string.live_quick_read_title),
    )
    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        options.forEachIndexed { index, (mode, label) ->
            SegmentedButton(
                selected = mode == selected,
                onClick = { onSelect(mode) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) {
                Text(label)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuickReadPane(
    viewModel: LiveViewModel,
    onOpenSettings: () -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val state by viewModel.playback.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var controlsHeight by remember { mutableIntStateOf(0) }

    FollowCurrentSentence(listState, state.sessionId, state.currentIndex, controlsHeight)

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 20.dp),
    ) {
        item(key = "input") { QuickReadInput(viewModel, compact = state.isActive) }
        stickyHeader(key = "controls") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .onSizeChanged { controlsHeight = it.height }
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TransportControls(state, viewModel)
                if (state.isActive) StatusCard(state, onOpenPlayer)
                state.errorMessage?.let { ErrorBanner(it, onOpenSettings) }
            }
        }
        if (state.isActive) {
            itemsIndexed(state.sentences) { index, sentence ->
                SentenceRow(
                    sentence = sentence,
                    isCurrent = index == state.currentIndex,
                    isBuffered = index in state.bufferedIndices,
                    isGenerating = index == state.generatingIndex,
                )
            }
        }
    }
}

/** Scrolls only when the current sentence is out of view, so reading along is not disturbed. */
@Composable
private fun FollowCurrentSentence(
    listState: LazyListState,
    sessionId: String?,
    currentIndex: Int,
    controlsHeight: Int,
) {
    LaunchedEffect(sessionId, currentIndex) {
        // A new session stays at the top; there is nothing to follow yet.
        if (sessionId == null || currentIndex == 0) return@LaunchedEffect
        val target = currentIndex + ITEMS_BEFORE_SENTENCES
        val layout = listState.layoutInfo
        val inView = layout.visibleItemsInfo.any {
            it.index == target &&
                it.offset >= controlsHeight &&
                it.offset + it.size <= layout.viewportEndOffset
        }
        if (!inView) listState.animateScrollToItem(target, -controlsHeight)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickReadInput(viewModel: LiveViewModel, compact: Boolean) {
    val clipboard = LocalClipboardManager.current
    val sample = stringResource(R.string.live_sample_text)
    Column(
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.live_heading),
            style = MaterialTheme.typography.headlineSmall,
        )
        OutlinedTextField(
            value = viewModel.text,
            onValueChange = viewModel::onTextChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.live_quick_read_title)) },
            placeholder = { Text(stringResource(R.string.live_input_placeholder)) },
            minLines = if (compact) 2 else 5,
            maxLines = if (compact) 3 else 10,
        )
        // Wraps on narrow screens or with large system fonts.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    val pasted = clipboard.getText()?.text
                    if (!pasted.isNullOrBlank()) viewModel.onTextChange(pasted)
                },
            ) {
                Icon(Icons.Outlined.ContentPaste, contentDescription = null, Modifier.size(18.dp))
                Text(stringResource(R.string.live_paste), Modifier.padding(start = 8.dp))
            }
            OutlinedButton(onClick = viewModel::onClean, enabled = viewModel.text.isNotBlank()) {
                Icon(Icons.Outlined.CleaningServices, contentDescription = null, Modifier.size(18.dp))
                Text(stringResource(R.string.live_clean), Modifier.padding(start = 8.dp))
            }
            OutlinedButton(onClick = { viewModel.onTextChange(sample) }) {
                Text(stringResource(R.string.live_sample))
            }
        }
    }
}

@Composable
private fun TransportControls(state: PlaybackState, viewModel: LiveViewModel) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = viewModel::previous, enabled = state.isActive && state.currentIndex > 0) {
            Icon(Icons.Filled.SkipPrevious, stringResource(R.string.action_previous_sentence))
        }
        FilledIconButton(
            onClick = viewModel::onPlayPause,
            enabled = state.isActive || viewModel.text.isNotBlank(),
            modifier = Modifier.size(56.dp),
        ) {
            Icon(
                imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = stringResource(
                    if (state.isPlaying) R.string.action_pause else R.string.action_play,
                ),
            )
        }
        IconButton(
            onClick = viewModel::next,
            enabled = state.isActive && state.currentIndex < state.sentences.lastIndex,
        ) {
            Icon(Icons.Filled.SkipNext, stringResource(R.string.action_next_sentence))
        }
        IconButton(onClick = viewModel::stop, enabled = state.isActive) {
            Icon(Icons.Filled.Stop, stringResource(R.string.action_stop))
        }
    }
}

@Composable
private fun StatusCard(state: PlaybackState, onOpenPlayer: () -> Unit) {
    val status = when {
        state.errorMessage != null -> R.string.live_status_error
        state.isFinished -> R.string.live_status_finished
        state.isBuffering -> R.string.live_status_buffering
        state.isPlaying -> R.string.live_status_playing
        state.generatingIndex != null -> R.string.live_status_paused_buffering
        else -> R.string.live_status_paused
    }
    Card(
        onClick = onOpenPlayer,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(
                    text = stringResource(status),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            Text(
                text = stringResource(
                    R.string.live_position,
                    state.currentIndex + 1,
                    state.sentences.size,
                    state.bufferedIndices.size,
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            LinearProgressIndicator(
                progress = { state.progress },
                modifier = Modifier.fillMaxWidth(),
                drawStopIndicator = {},
            )
            TextButton(onClick = onOpenPlayer, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.action_expand_player))
            }
        }
    }
}

@Composable
private fun ErrorBanner(message: String, onOpenSettings: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)) {
            Text(text = message, style = MaterialTheme.typography.bodyMedium, maxLines = 4)
            TextButton(onClick = onOpenSettings, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.live_open_settings))
            }
        }
    }
}

@Composable
private fun SentenceRow(
    sentence: String,
    isCurrent: Boolean,
    isBuffered: Boolean,
    isGenerating: Boolean,
) {
    val description = stringResource(
        when {
            isGenerating -> R.string.live_sentence_generating
            isBuffered -> R.string.live_sentence_buffered
            else -> R.string.live_sentence_pending
        },
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp),
        shape = MaterialTheme.shapes.medium,
        color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .size(10.dp)
                    .semantics { contentDescription = description },
                contentAlignment = Alignment.Center,
            ) {
                if (isGenerating) {
                    CircularProgressIndicator(strokeWidth = 2.dp)
                } else {
                    Box(
                        Modifier
                            .size(8.dp)
                            .background(
                                color = if (isBuffered) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                                shape = CircleShape,
                            ),
                    )
                }
            }
            Text(text = sentence, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
