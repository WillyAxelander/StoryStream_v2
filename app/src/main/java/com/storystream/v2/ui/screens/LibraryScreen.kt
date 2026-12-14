package com.storystream.v2.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.storystream.v2.R
import com.storystream.v2.data.db.BookSummary
import com.storystream.v2.data.library.LibrarySortOrder
import com.storystream.v2.data.storage.LiveCacheManager
import com.storystream.v2.ui.components.ConfirmDialog
import com.storystream.v2.ui.components.Pill
import com.storystream.v2.ui.components.RenameDialog

private val SourceFormats = listOf("EPUB", "PDF", "TXT", "WEB")

/** The wildcard comes last so that pickers with odd MIME types still allow the file. */
private val ImportMimeTypes = arrayOf("application/epub+zip", "application/pdf", "text/plain", "*/*")

private const val ARCHIVED_ALPHA = 0.55f

private enum class BookAction { RENAME, ARCHIVE, DELETE }

@Composable
fun LibraryScreen(
    onOpenBook: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory),
) {
    val books by viewModel.books.collectAsStateWithLifecycle()
    val sortOrder by viewModel.sortOrder.collectAsStateWithLifecycle()
    val showArchived by viewModel.showArchived.collectAsStateWithLifecycle()
    val totalAudioBytes by viewModel.totalAudioBytes.collectAsStateWithLifecycle()

    var pendingAction by rememberSaveable { mutableStateOf<BookAction?>(null) }
    var pendingBookId by rememberSaveable { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.onImportUri(uri, onOpenBook)
    }
    val import = { picker.launch(ImportMimeTypes) }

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
        floatingActionButton = {
            // The empty state has its own import button.
            if (!books.isNullOrEmpty() && !viewModel.isImporting) {
                ExtendedFloatingActionButton(
                    onClick = import,
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.library_import)) },
                )
            }
        },
    ) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            FilterRow(
                sortOrder = sortOrder,
                showArchived = showArchived,
                totalAudioBytes = totalAudioBytes,
                onSortOrderChange = viewModel::setSortOrder,
                onShowArchivedChange = viewModel::setShowArchived,
            )
            if (viewModel.isImporting) ImportingBanner()

            val list = books ?: return@Column
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                // The bottom space lets the last card scroll clear of the import button.
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (list.isEmpty()) {
                    item { EmptyLibraryCard(onImport = import, importEnabled = !viewModel.isImporting) }
                }
                items(list, key = { it.id }) { book ->
                    BookCard(
                        book = book,
                        onOpen = { onOpenBook(book.id) },
                        onAction = { action ->
                            pendingBookId = book.id
                            pendingAction = action
                        },
                    )
                }
            }
        }
    }

    val target = books?.firstOrNull { it.id == pendingBookId }
    val dismiss = {
        pendingAction = null
        pendingBookId = null
    }
    if (target != null) {
        when (pendingAction) {
            BookAction.RENAME -> RenameDialog(
                currentTitle = target.title,
                onConfirm = { viewModel.renameBook(target.id, it) },
                onDismiss = dismiss,
            )
            BookAction.ARCHIVE -> ConfirmDialog(
                title = stringResource(R.string.dialog_archive_title),
                body = stringResource(R.string.dialog_archive_body),
                confirmLabel = stringResource(R.string.action_archive),
                onConfirm = { viewModel.archiveBook(target.id) },
                onDismiss = dismiss,
            )
            BookAction.DELETE -> ConfirmDialog(
                title = stringResource(R.string.dialog_delete_book_title),
                body = stringResource(R.string.dialog_delete_book_body, target.title),
                confirmLabel = stringResource(R.string.action_delete),
                onConfirm = { viewModel.deleteBook(target.id) },
                onDismiss = dismiss,
            )
            null -> Unit
        }
    }
}

@Composable
private fun FilterRow(
    sortOrder: LibrarySortOrder,
    showArchived: Boolean,
    totalAudioBytes: Long,
    onSortOrderChange: (LibrarySortOrder) -> Unit,
    onShowArchivedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = sortOrder == LibrarySortOrder.LAST_UPDATED,
            onClick = { onSortOrderChange(LibrarySortOrder.LAST_UPDATED) },
            label = { Text(stringResource(R.string.library_sort_recent)) },
        )
        FilterChip(
            selected = sortOrder == LibrarySortOrder.ALPHABETICAL,
            onClick = { onSortOrderChange(LibrarySortOrder.ALPHABETICAL) },
            label = { Text(stringResource(R.string.library_sort_alphabetical)) },
        )
        FilterChip(
            selected = showArchived,
            onClick = { onShowArchivedChange(!showArchived) },
            label = { Text(stringResource(R.string.library_show_archived)) },
            leadingIcon = if (showArchived) {
                { Icon(Icons.Rounded.Check, contentDescription = null, Modifier.size(18.dp)) }
            } else {
                null
            },
        )
        if (totalAudioBytes > 0) {
            Text(
                text = stringResource(
                    R.string.library_total_audio,
                    LiveCacheManager.formatBytes(totalAudioBytes),
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ImportingBanner() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.library_importing),
            style = MaterialTheme.typography.bodyMedium,
        )
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
private fun BookCard(
    book: BookSummary,
    onOpen: () -> Unit,
    onAction: (BookAction) -> Unit,
) {
    Card(
        modifier = Modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        // Archived books have no chapters to open.
        Row(
            modifier = Modifier
                .clickable(enabled = !book.isArchived, onClick = onOpen)
                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 16.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 8.dp)
                    .alpha(if (book.isArchived) ARCHIVED_ALPHA else 1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(book.sourceType.name)
                    if (book.isArchived) Pill(stringResource(R.string.library_archived_chip))
                }
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = bookSubtitle(book),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!book.isArchived && book.totalChapters > 0) {
                    LinearProgressIndicator(
                        progress = { book.readyChapters.toFloat() / book.totalChapters },
                        modifier = Modifier.fillMaxWidth(),
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        gapSize = 0.dp,
                        drawStopIndicator = {},
                    )
                }
            }
            BookMenu(isArchived = book.isArchived, onAction = onAction)
        }
    }
}

@Composable
private fun bookSubtitle(book: BookSummary): String {
    if (book.isArchived) return stringResource(R.string.library_archived_subtitle)
    return listOfNotNull(
        pluralStringResource(R.plurals.chapter_count, book.totalChapters, book.totalChapters),
        stringResource(R.string.offline_count, book.readyChapters),
        book.totalAudioBytes.takeIf { it > 0 }?.let(LiveCacheManager::formatBytes),
    ).joinToString(" · ")
}

@Composable
private fun BookMenu(isArchived: Boolean, onAction: (BookAction) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val select = { action: BookAction ->
        expanded = false
        onAction(action)
    }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_rename)) },
                onClick = { select(BookAction.RENAME) },
            )
            if (!isArchived) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_archive)) },
                    onClick = { select(BookAction.ARCHIVE) },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_delete)) },
                onClick = { select(BookAction.DELETE) },
            )
        }
    }
}

@Composable
private fun EmptyLibraryCard(onImport: () -> Unit, importEnabled: Boolean) {
    Card(
        modifier = Modifier
            .padding(top = 16.dp)
            .widthIn(max = 480.dp)
            .fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(20.dp)
                        .size(40.dp),
                )
            }
            Text(
                text = stringResource(R.string.library_empty_title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.library_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SourceFormats.forEach { Pill(it) }
            }
            Button(onClick = onImport, enabled = importEnabled) {
                Text(stringResource(R.string.library_import_book))
            }
        }
    }
}
