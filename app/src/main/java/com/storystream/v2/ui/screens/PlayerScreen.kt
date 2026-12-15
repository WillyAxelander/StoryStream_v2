package com.storystream.v2.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowLeft
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowRight
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.storystream.v2.R
import com.storystream.v2.player.PlaybackState
import kotlin.math.roundToInt

@Composable
fun PlayerScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSettings: () -> Unit = {},
    viewModel: PlayerViewModel = viewModel(factory = PlayerViewModel.Factory),
) {
    val state by viewModel.playback.collectAsStateWithLifecycle()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    // False once the listener has scrolled away from the sentence being read.
    var following by rememberSaveable { mutableStateOf(true) }
    val listState = rememberLazyListState()
    val subtitlesVisible by viewModel.subtitlesVisible.collectAsStateWithLifecycle()
    // The settings screen reports no result, so the permission is simply checked on return.
    val overlayPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (viewModel.canShowSubtitles()) viewModel.showSubtitles()
    }

    val view = LocalView.current
    DisposableEffect(view, state.isPlaying) {
        view.keepScreenOn = state.isPlaying
        onDispose { view.keepScreenOn = false }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        PlayerTopBar(
            state = state,
            subtitlesVisible = subtitlesVisible,
            onBack = onBack,
            onToggleSubtitles = {
                when {
                    subtitlesVisible -> viewModel.hideSubtitles()
                    viewModel.canShowSubtitles() -> viewModel.showSubtitles()
                    // Not every device has the settings screen for this.
                    else -> runCatching { overlayPermission.launch(viewModel.subtitlePermissionIntent()) }
                }
            },
            onTune = { showSettings = true },
        )
        if (!state.isActive) {
            IdleMessage(onBack, Modifier.weight(1f))
        } else {
            if (state.isBookSession) {
                ChapterNavigationBar(
                    state = state,
                    onPreviousChapter = {
                        following = true
                        viewModel.previousChapter()
                    },
                    onNextChapter = {
                        following = true
                        viewModel.nextChapter()
                    },
                )
            }
            state.errorMessage?.let { ErrorStrip(it, onOpenSettings) }
            BookView(
                state = state,
                fontSizeSp = viewModel.fontSizeSp,
                listState = listState,
                following = following,
                onFollowingChange = { following = it },
                undoOrigin = viewModel.undoOrigin,
                onJump = {
                    following = true
                    viewModel.jumpToSentence(it)
                },
                onUndo = {
                    following = true
                    viewModel.undoJump()
                },
                onDismissUndo = viewModel::dismissUndo,
                modifier = Modifier.weight(1f),
            )
            TransportDock(
                state = state,
                onPlayPause = viewModel::togglePlayPause,
                onPrevious = {
                    following = true
                    viewModel.previous()
                },
                onNext = {
                    following = true
                    viewModel.next()
                },
                onJump = {
                    following = true
                    viewModel.jumpToSentence(it)
                },
            )
        }
    }

    if (showSettings) {
        PlaybackSettingsSheet(state, viewModel, onDismiss = { showSettings = false })
    }
}

@Composable
private fun PlayerTopBar(
    state: PlaybackState,
    subtitlesVisible: Boolean,
    onBack: () -> Unit,
    onToggleSubtitles: () -> Unit,
    onTune: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.player_collapse))
        }
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (state.isActive) {
                Text(
                    text = if (state.isBookSession) state.chapterTitle else state.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (state.isBookSession) {
                        stringResource(
                            R.string.player_chapter_position,
                            state.bookTitle,
                            state.chapterOrderIndex + 1,
                            state.totalChapters,
                        )
                    } else {
                        subtitleOf(state)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onToggleSubtitles, enabled = state.isActive || subtitlesVisible) {
            Icon(
                imageVector = if (subtitlesVisible) Icons.Filled.Subtitles else Icons.Outlined.Subtitles,
                contentDescription = stringResource(
                    if (subtitlesVisible) R.string.player_subtitles_hide else R.string.player_subtitles_show,
                ),
                tint = if (subtitlesVisible) MaterialTheme.colorScheme.primary else LocalContentColor.current,
            )
        }
        IconButton(onClick = onTune, enabled = state.isActive) {
            Icon(Icons.Outlined.Tune, stringResource(R.string.player_settings_title))
        }
    }
}

@Composable
private fun subtitleOf(state: PlaybackState): String {
    val number = state.currentIndex + 1
    val total = state.sentences.size
    return when {
        state.errorMessage != null -> stringResource(R.string.live_status_error)
        state.isFinished -> stringResource(R.string.live_status_finished)
        state.isBuffering -> stringResource(R.string.live_status_buffering)
        !state.isPlaying -> stringResource(R.string.player_position_paused, number, total)
        else -> stringResource(R.string.player_position_buffered, number, total, state.bufferedIndices.size)
    }
}

@Composable
private fun IdleMessage(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Text(stringResource(R.string.player_idle_title), style = MaterialTheme.typography.headlineSmall)
        Text(
            text = stringResource(R.string.player_idle_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) }
    }
}

@Composable
private fun ErrorStrip(message: String, onOpenSettings: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.live_open_settings)) }
        }
    }
}

@Composable
private fun BookView(
    state: PlaybackState,
    fontSizeSp: Float,
    listState: LazyListState,
    following: Boolean,
    onFollowingChange: (Boolean) -> Unit,
    undoOrigin: Int?,
    onJump: (Int) -> Unit,
    onUndo: () -> Unit,
    onDismissUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var viewportHeight by remember { mutableIntStateOf(0) }
    val currentIndex by rememberUpdatedState(state.currentIndex)
    val currentInView by remember(listState) {
        derivedStateOf {
            val layout = listState.layoutInfo
            layout.visibleItemsInfo.any {
                it.index == currentIndex &&
                    it.offset + it.size > layout.viewportStartOffset &&
                    it.offset < layout.viewportEndOffset
            }
        }
    }
    val setFollowing by rememberUpdatedState(onFollowingChange)

    // A drag stops the following; it starts again if the listener ends up near the current sentence.
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect {
            if (it is DragInteraction.Start) setFollowing(false)
        }
    }
    LaunchedEffect(listState) {
        var wasScrolling = false
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (wasScrolling && !scrolling && currentInView) setFollowing(true)
            wasScrolling = scrolling
        }
    }

    // The first placement is immediate, so that opening the player does not scroll through the text.
    var placed by remember(state.sessionId) { mutableStateOf(false) }
    var returnRequests by remember { mutableIntStateOf(0) }
    val isFollowing by rememberUpdatedState(following)
    // Not keyed on `following`: ending a small scroll near the current sentence must not snap back.
    LaunchedEffect(state.sessionId, state.currentIndex, returnRequests, viewportHeight, fontSizeSp) {
        if (!isFollowing || viewportHeight == 0) return@LaunchedEffect
        val offset = -viewportHeight / 4
        if (placed) {
            listState.animateScrollToItem(state.currentIndex, offset)
        } else {
            listState.scrollToItem(state.currentIndex, offset)
            placed = true
        }
    }

    Column(modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.player_jump_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { viewportHeight = it.height },
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 72.dp),
            ) {
                itemsIndexed(state.sentences) { index, sentence ->
                    BookSentence(
                        sentence = sentence,
                        fontSizeSp = fontSizeSp,
                        isCurrent = index == state.currentIndex,
                        isBuffered = index in state.bufferedIndices,
                        isGenerating = index == state.generatingIndex,
                        onJump = { onJump(index) },
                        index = index,
                    )
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PillVisibility(visible = !following && !currentInView) {
                    ReturnPill(
                        onClick = {
                            onFollowingChange(true)
                            returnRequests++
                        },
                    )
                }
                // Kept while the pill animates out.
                var shownOrigin by remember { mutableIntStateOf(0) }
                if (undoOrigin != null) shownOrigin = undoOrigin
                PillVisibility(visible = undoOrigin != null) {
                    UndoPill(shownOrigin, onUndo, onDismissUndo)
                }
            }
        }
    }
}

@Composable
private fun PillVisibility(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
    ) {
        content()
    }
}

@Composable
private fun ReturnPill(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        shadowElevation = 4.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.MyLocation, contentDescription = null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.player_return_to_current), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun UndoPill(origin: Int, onUndo: () -> Unit, onDismiss: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        shadowElevation = 6.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onUndo) {
                Icon(
                    Icons.AutoMirrored.Rounded.Undo,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.player_undo_jump, origin + 1),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.action_dismiss),
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BookSentence(
    index: Int,
    sentence: String,
    fontSizeSp: Float,
    isCurrent: Boolean,
    isBuffered: Boolean,
    isGenerating: Boolean,
    onJump: () -> Unit,
) {
    val jump by rememberUpdatedState(onJump)
    val jumpLabel = stringResource(R.string.player_jump_action)
    val bufferStatus = stringResource(
        when {
            isGenerating -> R.string.live_sentence_generating
            isBuffered -> R.string.live_sentence_buffered
            else -> R.string.live_sentence_pending
        },
    )
    val accent = MaterialTheme.colorScheme.primary
    val dot = when {
        isGenerating -> MaterialTheme.colorScheme.secondary
        isBuffered -> accent.copy(alpha = 0.7f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            // Single tap jumps immediately; the floating Undo jump pill protects against stray taps.
            .pointerInput(index) { detectTapGestures(onTap = { jump() }) }
            .semantics(mergeDescendants = true) {
                stateDescription = bufferStatus
                customActions = listOf(
                    CustomAccessibilityAction(jumpLabel) {
                        jump()
                        true
                    },
                )
            },
        shape = MaterialTheme.shapes.medium,
        color = if (isCurrent) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
    ) {
        Text(
            text = sentence,
            style = MaterialTheme.typography.bodyLarge,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * LINE_HEIGHT_RATIO).sp,
            color = if (isCurrent) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier
                .drawBehind {
                    if (isCurrent) {
                        drawRoundRect(
                            color = accent,
                            size = Size(4.dp.toPx(), size.height),
                            cornerRadius = CornerRadius(2.dp.toPx()),
                        )
                    }
                    // Level with the middle of the first line of text.
                    val firstLine = (fontSizeSp * LINE_HEIGHT_RATIO).sp.toPx()
                    drawCircle(
                        color = dot,
                        radius = 3.dp.toPx(),
                        center = Offset(14.dp.toPx(), 8.dp.toPx() + firstLine / 2),
                    )
                }
                .padding(start = 26.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        )
    }
}

@Composable
private fun ChapterNavigationBar(
    state: PlaybackState,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onPreviousChapter,
                enabled = state.hasPreviousChapter,
            ) {
                Icon(
                    Icons.Rounded.KeyboardDoubleArrowLeft,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.player_prev_chapter_short))
            }
            Text(
                text = stringResource(
                    R.string.player_chapter_counter,
                    state.chapterOrderIndex + 1,
                    state.totalChapters,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = onNextChapter,
                enabled = state.hasNextChapter,
            ) {
                Text(stringResource(R.string.player_next_chapter_short))
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Rounded.KeyboardDoubleArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun TransportDock(
    state: PlaybackState,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onJump: (Int) -> Unit,
) {
    val lastIndex = state.sentences.lastIndex
    // Set while the slider is being dragged; nothing is requested until it is let go.
    var scrub by remember(state.sessionId) { mutableStateOf<Float?>(null) }
    val shownIndex = scrub?.roundToInt() ?: state.currentIndex

    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val scrubberLabel = stringResource(R.string.player_scrubber)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Slider(
                        value = scrub ?: state.currentIndex.toFloat(),
                        onValueChange = { scrub = it },
                        onValueChangeFinished = {
                            scrub?.let { onJump(it.roundToInt()) }
                            scrub = null
                        },
                        valueRange = 0f..lastIndex.coerceAtLeast(1).toFloat(),
                        enabled = lastIndex > 0,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { contentDescription = scrubberLabel },
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.player_scrub_position, shownIndex + 1, lastIndex + 1),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalIconButton(
                        onClick = onPrevious,
                        enabled = state.currentIndex > 0 || state.hasPreviousChapter,
                        modifier = Modifier.size(60.dp),
                    ) {
                        Icon(
                            Icons.Rounded.SkipPrevious,
                            stringResource(R.string.action_previous_sentence),
                            Modifier.size(36.dp),
                        )
                    }
                    Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
                        if (state.isBuffering) {
                            CircularProgressIndicator(Modifier.size(92.dp), strokeWidth = 3.dp)
                        }
                        FilledIconButton(onClick = onPlayPause, modifier = Modifier.size(78.dp)) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(
                                    if (state.isPlaying) R.string.action_pause else R.string.action_play,
                                ),
                                modifier = Modifier.size(44.dp),
                            )
                        }
                    }
                    FilledTonalIconButton(
                        onClick = onNext,
                        enabled = state.currentIndex < lastIndex,
                        modifier = Modifier.size(60.dp),
                    ) {
                        Icon(
                            Icons.Rounded.SkipNext,
                            stringResource(R.string.action_next_sentence),
                            Modifier.size(36.dp),
                        )
                    }
                }
            }
        }
    }
}

private const val LINE_HEIGHT_RATIO = 1.55f
