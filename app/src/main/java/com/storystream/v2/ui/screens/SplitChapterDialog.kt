package com.storystream.v2.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.storystream.v2.R
import com.storystream.v2.domain.splitter.ChapterSplitPreset
import com.storystream.v2.domain.splitter.RegexChapterSplitter
import com.storystream.v2.domain.splitter.SplitChapterPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitChapterDialog(
    target: SplitTarget,
    splitter: RegexChapterSplitter,
    onConfirm: (List<SplitChapterPreview>) -> Unit,
    onDismiss: () -> Unit,
) {
    var pattern by rememberSaveable(target.chapterId) {
        mutableStateOf(ChapterSplitPreset.CHAPTER_NUMBER.pattern)
    }
    var ignoreCase by rememberSaveable(target.chapterId) { mutableStateOf(true) }

    val input = pattern to ignoreCase
    val computed by produceState<Pair<Pair<String, Boolean>, Result<List<SplitChapterPreview>>>?>(
        initialValue = null,
        target,
        input,
    ) {
        value = input to withContext(Dispatchers.Default) {
            splitter.previewSplit(target.text, input.first, input.second)
        }
    }
    // Never offer to apply a preview of an older pattern.
    val result = computed?.takeIf { it.first == input }?.second
    val parts = result?.getOrNull().orEmpty()
    val error = result?.exceptionOrNull()?.message

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LazyColumn(
                modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Text(stringResource(R.string.split_title), style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = target.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                item {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ChapterSplitPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = pattern == preset.pattern,
                                onClick = { pattern = preset.pattern },
                                label = { Text(stringResource(preset.labelRes)) },
                            )
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        value = pattern,
                        onValueChange = { pattern = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.split_pattern)) },
                        isError = error != null,
                        supportingText = error?.let { { Text(it) } },
                        maxLines = 3,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                        ),
                    )
                }
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = ignoreCase, role = Role.Switch) { ignoreCase = it },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.pronunciation_ignore_case), Modifier.weight(1f))
                        Switch(checked = ignoreCase, onCheckedChange = null)
                    }
                }
                if (result?.isSuccess == true) {
                    item {
                        Text(
                            text = if (parts.size >= 2) {
                                pluralStringResource(R.plurals.split_into, parts.size, parts.size)
                            } else {
                                stringResource(R.string.split_nothing)
                            },
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                    itemsIndexed(parts) { index, part ->
                        Column {
                            Text(
                                text = "${index + 1}. ${part.title} · " + pluralStringResource(
                                    R.plurals.sentence_count,
                                    part.sentenceCount,
                                    part.sentenceCount,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "\"${part.previewSnippet}\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Button(
                onClick = { onConfirm(parts) },
                enabled = parts.size >= 2,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    if (parts.size >= 2) {
                        pluralStringResource(R.plurals.split_confirm, parts.size, parts.size)
                    } else {
                        stringResource(R.string.book_split_chapter)
                    },
                )
            }
        }
    }
}

@get:StringRes
private val ChapterSplitPreset.labelRes: Int
    get() = when (this) {
        ChapterSplitPreset.CHAPTER_NUMBER -> R.string.split_preset_chapter
        ChapterSplitPreset.PART_OR_BOOK -> R.string.split_preset_part
        ChapterSplitPreset.PROLOGUE_CHAPTER_EPILOGUE -> R.string.split_preset_prologue
        ChapterSplitPreset.MARKDOWN_HEADING -> R.string.split_preset_heading
    }
