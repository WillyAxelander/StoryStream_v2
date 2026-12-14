package com.storystream.v2.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.storystream.v2.R
import com.storystream.v2.data.db.BookEntity
import com.storystream.v2.data.db.ChapterAudioStatus
import com.storystream.v2.data.db.ChapterSummary
import com.storystream.v2.data.generation.GenerationProgress
import com.storystream.v2.data.storage.LiveCacheManager
import com.storystream.v2.ui.components.ConfirmDialog
import com.storystream.v2.ui.components.Pill
import com.storystream.v2.ui.components.RenameDialog

private enum class DetailDialog { RENAME, ARCHIVE, DELETE_BOOK, DELETE_CHAPTER }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookDetailScreen(
    bookId: String,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenCleaningStudio: () -> Unit,
    onEditChapter: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BookDetailViewModel = viewModel(factory = BookDetailViewModel.factory(bookId)),
) {
    val book by viewModel.book.collectAsStateWithLifecycle()
    val chapters by viewModel.chapters.collectAsStateWithLifecycle()
    val generation by viewModel.generationProgress.collectAsStateWithLifecycle()

    var dialog by rememberSaveable { mutableStateOf<DetailDialog?>(null) }
    var chapterToDelete by rememberSaveable { mutableStateOf<String?>(null) }
    // Null while the whole book is being exported.
    var chapterToExport by rememberSaveable { mutableStateOf<String?>(null) }
    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/mpeg"),
    ) { destination ->
        if (destination != null) viewModel.exportAudio(chapterToExport, destination)
    }
    val pickExportFile = { chapterId: String?, title: String ->
        chapterToExport = chapterId
        exportPicker.launch(viewModel.suggestedExportName(title))
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val message = viewModel.snackbarMessage
    LaunchedEffect(message) {
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.onSnackbarShown()
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(book?.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    if (book != null) {
                        BookDetailMenu(
                            onRename = { dialog = DetailDialog.RENAME },
                            onRestoreBookmark = viewModel::restorePreviousBookmark
                                .takeIf { book?.previousBookmarkChapterId != null },
                            onClearFinished = viewModel::clearFinishedChaptersAudio,
                            onRemoveEmpty = viewModel::removeEmptyChapters,
                            onExport = { pickExportFile(null, book?.title.orEmpty()) },
                            canExport = !viewModel.isExporting &&
                                chapters.any { it.audioStatus == ChapterAudioStatus.READY },
                            onArchive = { dialog = DetailDialog.ARCHIVE },
                            onDelete = { dialog = DetailDialog.DELETE_BOOK },
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        val current = book ?: return@Scaffold
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item(key = "header") {
                BookHeaderCard(
                    book = current,
                    chapters = chapters,
                    onListen = { viewModel.playBook(onOpenPlayer) },
                    onGenerateAll = viewModel::generateAll,
                    onClearFinished = viewModel::clearFinishedChaptersAudio,
                    onClean = onOpenCleaningStudio,
                )
            }
            generation.lastError?.let { error ->
                item(key = "generation-error") {
                    GenerationErrorBanner(error, onDismiss = viewModel::dismissGenerationError)
                }
            }
            if (viewModel.isExporting) {
                item(key = "export") { ExportProgressCard() }
            }
            if (generation.isRunning && generation.bookId == bookId) {
                item(key = "generation") {
                    GenerationProgressCard(generation, onStop = viewModel::requestStopGeneration)
                }
            }
            items(chapters, key = { it.id }) { chapter ->
                ChapterRow(
                    chapter = chapter,
                    isBookmarked = chapter.id == current.bookmarkChapterId,
                    onPlay = { viewModel.playChapter(chapter.id, onOpenPlayer) },
                    onEdit = { onEditChapter(chapter.id) },
                    onGenerate = { viewModel.generateChapter(chapter.id) },
                    onDeleteAudio = { viewModel.deleteChapterAudio(chapter.id) },
                    onSplit = { viewModel.openSplit(chapter.id) },
                    onExport = { pickExportFile(chapter.id, "${current.title} - ${chapter.title}") },
                    canExport = !viewModel.isExporting && chapter.audioStatus == ChapterAudioStatus.READY,
                    onDelete = {
                        chapterToDelete = chapter.id
                        dialog = DetailDialog.DELETE_CHAPTER
                    },
                )
            }
        }
    }

    viewModel.splitTarget?.let { target ->
        SplitChapterDialog(
            target = target,
            splitter = viewModel.chapterSplitter,
            onConfirm = viewModel::splitChapter,
            onDismiss = viewModel::closeSplit,
        )
    }

    val current = book ?: return
    val dismiss = { dialog = null }
    when (dialog) {
        DetailDialog.RENAME -> RenameDialog(
            currentTitle = current.title,
            onConfirm = viewModel::renameBook,
            onDismiss = dismiss,
        )
        DetailDialog.ARCHIVE -> ConfirmDialog(
            title = stringResource(R.string.dialog_archive_title),
            body = stringResource(R.string.dialog_archive_body),
            confirmLabel = stringResource(R.string.action_archive),
            onConfirm = { viewModel.archiveBook(onBack) },
            onDismiss = dismiss,
        )
        DetailDialog.DELETE_BOOK -> ConfirmDialog(
            title = stringResource(R.string.dialog_delete_book_title),
            body = stringResource(R.string.dialog_delete_book_body, current.title),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = { viewModel.deleteBook(onBack) },
            onDismiss = dismiss,
        )
        DetailDialog.DELETE_CHAPTER -> chapters.firstOrNull { it.id == chapterToDelete }?.let { chapter ->
            ConfirmDialog(
                title = stringResource(R.string.dialog_delete_chapter_title),
                body = stringResource(R.string.dialog_delete_chapter_body, chapter.title),
                confirmLabel = stringResource(R.string.action_delete),
                onConfirm = { viewModel.deleteChapter(chapter.id) },
                onDismiss = dismiss,
            )
        }
        null -> Unit
    }
}

@Composable
private fun BookDetailMenu(
    onRename: () -> Unit,
    onRestoreBookmark: (() -> Unit)?,
    onClearFinished: () -> Unit,
    onRemoveEmpty: () -> Unit,
    onExport: () -> Unit,
    canExport: Boolean,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val items = listOfNotNull(
        R.string.action_rename to onRename,
        onRestoreBookmark?.let { R.string.book_restore_bookmark to it },
        R.string.book_clear_finished_audio to onClearFinished,
        R.string.book_remove_empty_chapters to onRemoveEmpty,
        R.string.book_export_audio to onExport,
        R.string.action_archive to onArchive,
        R.string.action_delete to onDelete,
    )
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            items.forEach { (label, action) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    enabled = label != R.string.book_export_audio || canExport,
                    onClick = {
                        expanded = false
                        action()
                    },
                )
            }
        }
    }
}

@Composable
private fun BookHeaderCard(
    book: BookEntity,
    chapters: List<ChapterSummary>,
    onListen: () -> Unit,
    onGenerateAll: () -> Unit,
    onClearFinished: () -> Unit,
    onClean: () -> Unit,
) {
    val offline = chapters.count { it.audioStatus == ChapterAudioStatus.READY }
    val audioBytes = chapters.sumOf { it.audioSizeBytes }
    val bookmarked = chapters.firstOrNull { it.id == book.bookmarkChapterId }

    Card(
        modifier = Modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Pill(book.sourceType.name)
            Text(
                text = listOf(
                    pluralStringResource(R.plurals.chapter_count, chapters.size, chapters.size),
                    stringResource(R.string.offline_count, offline),
                ).joinToString(" · "),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.book_audio_size, LiveCacheManager.formatBytes(audioBytes)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (bookmarked != null) {
                Text(
                    text = stringResource(
                        R.string.book_bookmark_summary,
                        bookmarked.orderIndex + 1,
                        book.bookmarkSentenceIndex + 1,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                onClick = onListen,
                enabled = chapters.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(end = ButtonDefaults.IconSpacing)
                        .size(ButtonDefaults.IconSize),
                )
                Text(
                    stringResource(if (bookmarked != null) R.string.book_resume else R.string.book_listen),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onGenerateAll,
                    enabled = chapters.any { it.audioStatus != ChapterAudioStatus.READY },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.book_generate_all))
                }
                OutlinedButton(
                    onClick = onClean,
                    enabled = chapters.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.book_clean_prepare))
                }
            }
            if (hasFinishedAudio(chapters, book.bookmarkChapterId)) {
                OutlinedButton(onClick = onClearFinished, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.book_clear_finished_audio))
                }
            }
        }
    }
}

@Composable
private fun ExportProgressCard() {
    Card(
        modifier = Modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.book_exporting), style = MaterialTheme.typography.titleSmall)
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun GenerationProgressCard(progress: GenerationProgress, onStop: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = progress.currentChapterTitle.ifEmpty { stringResource(R.string.generation_preparing) },
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val position = stringResource(
                R.string.generation_position,
                progress.completedSentences,
                progress.totalSentences,
            )
            val queued = progress.queuedChapterIds.size
            val detail = when {
                progress.isSoftStopRequested -> stringResource(R.string.generation_finishing)
                queued > 0 -> stringResource(R.string.generation_queued, queued)
                else -> null
            }
            Text(
                text = listOfNotNull(position, detail).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            if (progress.totalSentences > 0) {
                LinearProgressIndicator(
                    progress = { progress.completedSentences.toFloat() / progress.totalSentences },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            if (progress.isSoftStopRequested) {
                Button(
                    onClick = onStop,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.error,
                        contentColor = colors.onError,
                    ),
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text(stringResource(R.string.generation_abort))
                }
            } else {
                OutlinedButton(onClick = onStop, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.generation_stop_after_chapter))
                }
            }
        }
    }
}

@Composable
private fun GenerationErrorBanner(message: String, onDismiss: () -> Unit) {
    Surface(
        modifier = Modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.generation_failed, message),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_dismiss)) }
        }
    }
}

@Composable
private fun ChapterRow(
    chapter: ChapterSummary,
    isBookmarked: Boolean,
    onPlay: () -> Unit,
    onEdit: () -> Unit,
    onGenerate: () -> Unit,
    onDeleteAudio: () -> Unit,
    onSplit: () -> Unit,
    onExport: () -> Unit,
    canExport: Boolean,
    onDelete: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onPlay)
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = "${chapter.orderIndex + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = chapter.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = chapterSubtitle(chapter),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AudioStatusPill(chapter.audioStatus)
                    if (chapter.isManuallyEdited) Pill(stringResource(R.string.book_chapter_edited))
                }
            }
            if (isBookmarked) {
                Icon(
                    imageVector = Icons.Rounded.Bookmark,
                    contentDescription = stringResource(R.string.book_bookmarked_chapter),
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            ChapterMenu(
                canGenerate = chapter.audioStatus == ChapterAudioStatus.NONE ||
                    chapter.audioStatus == ChapterAudioStatus.ERROR,
                canDeleteAudio = chapter.hasAudio,
                onPlay = onPlay,
                onEdit = onEdit,
                onGenerate = onGenerate,
                onDeleteAudio = onDeleteAudio,
                onSplit = onSplit,
                onExport = onExport,
                canExport = canExport,
                onDelete = onDelete,
            )
        }
    }
}

@Composable
private fun chapterSubtitle(chapter: ChapterSummary): String = listOfNotNull(
    pluralStringResource(R.plurals.sentence_count, chapter.sentenceCount, chapter.sentenceCount),
    chapter.audioSizeBytes.takeIf { it > 0 }?.let(LiveCacheManager::formatBytes),
).joinToString(" · ")

@Composable
private fun AudioStatusPill(status: ChapterAudioStatus) {
    val colors = MaterialTheme.colorScheme
    val (label, container, content) = when (status) {
        ChapterAudioStatus.NONE ->
            Triple(R.string.audio_status_stream, colors.surfaceContainerHigh, colors.onSurfaceVariant)
        ChapterAudioStatus.QUEUED ->
            Triple(R.string.audio_status_queued, colors.secondaryContainer, colors.onSecondaryContainer)
        ChapterAudioStatus.GENERATING ->
            Triple(R.string.audio_status_generating, colors.tertiaryContainer, colors.onTertiaryContainer)
        ChapterAudioStatus.READY ->
            Triple(R.string.audio_status_offline, colors.primaryContainer, colors.onPrimaryContainer)
        ChapterAudioStatus.ERROR ->
            Triple(R.string.audio_status_error, colors.errorContainer, colors.onErrorContainer)
    }
    Pill(stringResource(label), containerColor = container, contentColor = content)
}

@Composable
private fun ChapterMenu(
    canGenerate: Boolean,
    canDeleteAudio: Boolean,
    onPlay: () -> Unit,
    onEdit: () -> Unit,
    onGenerate: () -> Unit,
    onDeleteAudio: () -> Unit,
    onSplit: () -> Unit,
    onExport: () -> Unit,
    canExport: Boolean,
    onDelete: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val select = { action: () -> Unit ->
        expanded = false
        action()
    }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_play)) },
                onClick = { select(onPlay) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.book_edit_text)) },
                onClick = { select(onEdit) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.book_generate_offline)) },
                enabled = canGenerate,
                onClick = { select(onGenerate) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.book_delete_audio)) },
                enabled = canDeleteAudio,
                onClick = { select(onDeleteAudio) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.book_export_chapter)) },
                enabled = canExport,
                onClick = { select(onExport) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.book_split_chapter)) },
                onClick = { select(onSplit) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.book_delete_chapter)) },
                onClick = { select(onDelete) },
            )
        }
    }
}
