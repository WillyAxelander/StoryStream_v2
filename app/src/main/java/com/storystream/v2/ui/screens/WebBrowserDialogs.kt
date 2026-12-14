package com.storystream.v2.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.storystream.v2.R
import com.storystream.v2.data.db.BookSummary
import com.storystream.v2.data.db.BrowserEntryEntity
import com.storystream.v2.data.db.SiteProfileEntity
import com.storystream.v2.data.web.UrlHostHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowserLibrarySheet(
    bookmarks: List<BrowserEntryEntity>,
    recentPages: List<BrowserEntryEntity>,
    siteProfiles: List<SiteProfileEntity>,
    onNavigate: (String) -> Unit,
    onRemoveEntry: (String) -> Unit,
    onClearHistory: () -> Unit,
    onDeleteProfile: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf(
        stringResource(R.string.browser_sheet_bookmarks),
        stringResource(R.string.browser_sheet_recent),
        stringResource(R.string.browser_sheet_profiles),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                tabs.forEachIndexed { index, label ->
                    SegmentedButton(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        shape = SegmentedButtonDefaults.itemShape(index, tabs.size),
                    ) {
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            when (selectedTab) {
                0 -> EntryList(
                    entries = bookmarks,
                    emptyText = stringResource(R.string.browser_bookmarks_empty),
                    isBookmarkList = true,
                    onSelect = { url ->
                        onNavigate(url)
                        onDismiss()
                    },
                    onRemove = onRemoveEntry,
                )
                1 -> {
                    if (recentPages.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = onClearHistory) {
                                Text(stringResource(R.string.browser_clear_history))
                            }
                        }
                    }
                    EntryList(
                        entries = recentPages,
                        emptyText = stringResource(R.string.browser_recent_empty),
                        isBookmarkList = false,
                        onSelect = { url ->
                            onNavigate(url)
                            onDismiss()
                        },
                        onRemove = onRemoveEntry,
                    )
                }
                else -> ProfileList(
                    profiles = siteProfiles,
                    onSelectHost = { host ->
                        onNavigate("https://$host")
                        onDismiss()
                    },
                    onDelete = onDeleteProfile,
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun EntryList(
    entries: List<BrowserEntryEntity>,
    emptyText: String,
    isBookmarkList: Boolean,
    onSelect: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    if (entries.isEmpty()) {
        Text(
            text = emptyText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 24.dp),
        )
        return
    }
    LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
        items(entries, key = { it.url }) { entry ->
            ListItem(
                headlineContent = {
                    Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                supportingContent = {
                    Text(entry.url, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                leadingContent = {
                    Icon(
                        imageVector = if (isBookmarkList || entry.isBookmark) {
                            Icons.Rounded.Bookmark
                        } else {
                            Icons.Outlined.History
                        },
                        contentDescription = null,
                        tint = if (entry.isBookmark) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                },
                trailingContent = {
                    IconButton(onClick = { onRemove(entry.url) }) {
                        Icon(
                            Icons.Outlined.Delete,
                            contentDescription = stringResource(R.string.action_delete),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
                modifier = Modifier.clickable { onSelect(entry.url) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun ProfileList(
    profiles: List<SiteProfileEntity>,
    onSelectHost: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    if (profiles.isEmpty()) {
        Text(
            text = stringResource(R.string.browser_profiles_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 24.dp),
        )
        return
    }
    LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
        items(profiles, key = { it.id }) { profile ->
            ListItem(
                headlineContent = {
                    Text(profile.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                supportingContent = {
                    val details = buildString {
                        append(profile.host)
                        append(" · ")
                        append(profile.contentSelector)
                        if (!profile.nextChapterSelector.isNullOrBlank()) {
                            append(" · Next link saved")
                        }
                    }
                    Text(details, maxLines = 2, overflow = TextOverflow.Ellipsis)
                },
                leadingContent = {
                    Icon(
                        Icons.Outlined.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                trailingContent = {
                    IconButton(onClick = { onDelete(profile.id) }) {
                        Icon(
                            Icons.Outlined.Delete,
                            contentDescription = stringResource(R.string.action_delete),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
                modifier = Modifier.clickable { onSelectHost(profile.host) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
internal fun SaveSiteProfileDialog(
    url: String,
    initialName: String,
    contentSelector: String,
    nextLinkSelector: String?,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val host = UrlHostHelper.extractNormalizedHost(url).orEmpty()
    var name by remember(url, initialName) { mutableStateOf(initialName.ifBlank { host }) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.browser_save_profile_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.browser_save_profile_body, host),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.browser_profile_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.browser_selector_caption, contentSelector),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!nextLinkSelector.isNullOrBlank()) {
                    Text(
                        text = stringResource(R.string.browser_next_selector_caption, nextLinkSelector),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(name)
                onDismiss()
            }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
internal fun SaveWebBookDialog(
    defaultTitle: String,
    defaultChapterTitle: String,
    existingWebBooks: List<BookSummary>,
    onCreateNew: (bookTitle: String, chapterTitle: String) -> Unit,
    onAppendExisting: (bookId: String, bookTitle: String, chapterTitle: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var mode by remember { mutableIntStateOf(0) } // 0 = New Web Book, 1 = Append
    var bookTitle by remember(defaultTitle) { mutableStateOf(defaultTitle) }
    var chapterTitle by remember(defaultChapterTitle) { mutableStateOf(defaultChapterTitle) }
    var selectedBookId by remember(existingWebBooks) { mutableStateOf(existingWebBooks.firstOrNull()?.id) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.browser_save_web_book_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (existingWebBooks.isNotEmpty()) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = mode == 0,
                            onClick = { mode = 0 },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                        ) {
                            Text(stringResource(R.string.browser_web_book_new))
                        }
                        SegmentedButton(
                            selected = mode == 1,
                            onClick = { mode = 1 },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                        ) {
                            Text(stringResource(R.string.browser_web_book_append))
                        }
                    }
                }
                if (mode == 0) {
                    OutlinedTextField(
                        value = bookTitle,
                        onValueChange = { bookTitle = it },
                        label = { Text(stringResource(R.string.browser_book_title_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        existingWebBooks.forEach { book ->
                            val selected = book.id == selectedBookId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedBookId = book.id }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = if (selected) {
                                        Icons.Rounded.Bookmark
                                    } else {
                                        Icons.Outlined.BookmarkBorder
                                    },
                                    contentDescription = null,
                                    tint = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = book.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = chapterTitle,
                    onValueChange = { chapterTitle = it },
                    label = { Text(stringResource(R.string.browser_chapter_title_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (mode == 0) {
                        onCreateNew(bookTitle, chapterTitle)
                    } else {
                        val book = existingWebBooks.firstOrNull { it.id == selectedBookId }
                        if (book != null) {
                            onAppendExisting(book.id, book.title, chapterTitle)
                        }
                    }
                    onDismiss()
                },
                enabled = mode == 0 || selectedBookId != null,
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
internal fun BrowserHomePlaceholder(
    bookmarks: List<BrowserEntryEntity>,
    recentPages: List<BrowserEntryEntity>,
    siteProfiles: List<SiteProfileEntity>,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "intro") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        Icons.Outlined.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.live_browser_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                Text(
                    text = stringResource(R.string.browser_home_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (bookmarks.isNotEmpty()) {
            item(key = "bookmarks_header") {
                Text(
                    text = stringResource(R.string.browser_sheet_bookmarks),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            items(bookmarks.take(8), key = { "bm_${it.url}" }) { entry ->
                ListItem(
                    headlineContent = { Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(entry.url, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingContent = {
                        Icon(
                            Icons.Rounded.Bookmark,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    modifier = Modifier.clickable { onOpenUrl(entry.url) },
                )
            }
        }
        if (recentPages.isNotEmpty()) {
            item(key = "recent_header") {
                Text(
                    text = stringResource(R.string.browser_sheet_recent),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(recentPages.take(8), key = { "rec_${it.url}" }) { entry ->
                ListItem(
                    headlineContent = { Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(entry.url, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingContent = { Icon(Icons.Outlined.History, contentDescription = null) },
                    modifier = Modifier.clickable { onOpenUrl(entry.url) },
                )
            }
        }
        if (siteProfiles.isNotEmpty()) {
            item(key = "profiles_header") {
                Text(
                    text = stringResource(R.string.browser_sheet_profiles),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(siteProfiles.take(6), key = { "prof_${it.id}" }) { profile ->
                ListItem(
                    headlineContent = { Text(profile.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(profile.host, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingContent = { Icon(Icons.Outlined.Tune, contentDescription = null) },
                    modifier = Modifier.clickable { onOpenUrl("https://${profile.host}") },
                )
            }
        }
    }
}
