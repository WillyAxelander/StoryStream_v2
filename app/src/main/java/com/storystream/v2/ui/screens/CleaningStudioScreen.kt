package com.storystream.v2.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.storystream.v2.R
import com.storystream.v2.data.db.ChapterSummary
import com.storystream.v2.domain.cleaning.CleaningConfig
import com.storystream.v2.domain.cleaning.CleaningRuleId
import com.storystream.v2.ui.components.DiffFilterChip
import com.storystream.v2.ui.components.InlineDiffView

private val CONTENT_WIDTH = 640.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleaningStudioScreen(
    bookId: String,
    onBack: () -> Unit,
    onOpenPronunciation: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CleaningStudioViewModel = viewModel(factory = CleaningStudioViewModel.factory(bookId)),
) {
    val book by viewModel.book.collectAsStateWithLifecycle()
    val chapters by viewModel.chapters.collectAsStateWithLifecycle()
    val selectedChapterId by viewModel.selectedChapterId.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val preview by viewModel.preview.collectAsStateWithLifecycle()
    val activeRuleCount by viewModel.activeRuleCount.collectAsStateWithLifecycle()

    var rulesExpanded by rememberSaveable { mutableStateOf(false) }
    var pickingChapter by rememberSaveable { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    val message = viewModel.snackbarMessage
    LaunchedEffect(message) {
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.onSnackbarShown()
        }
    }

    val selected = chapters.firstOrNull { it.id == selectedChapterId }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.studio_title), maxLines = 1)
                        book?.let {
                            Text(
                                text = it.title,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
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
                    StudioMenu(
                        enabled = chapters.isNotEmpty() && !viewModel.isApplying,
                        onRemoveEmpty = viewModel::removeEmptyChapters,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            ApplyBar(
                manualCount = chapters.count { it.isManuallyEdited },
                overwrite = viewModel.overwriteManualEdits,
                onOverwriteChange = viewModel::updateOverwriteManualEdits,
                isApplying = viewModel.isApplying,
                enabled = chapters.isNotEmpty(),
                onApply = { viewModel.applyToBook() },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item(key = "sample") {
                SampleChapterCard(
                    chapter = selected,
                    sentenceCount = preview?.previewSentenceCount,
                    onClick = { pickingChapter = true },
                )
            }
            item(key = "trim") {
                TrimCard(
                    config = config,
                    onAdjustStart = viewModel::adjustTrimStart,
                    onAdjustEnd = viewModel::adjustTrimEnd,
                )
            }
            item(key = "rules") {
                RulesCard(
                    config = config,
                    expanded = rulesExpanded,
                    onToggleExpanded = { rulesExpanded = !rulesExpanded },
                    onToggleRule = viewModel::toggleRule,
                    onReset = viewModel::resetRulesToDefaults,
                )
            }
            item(key = "pronunciation") {
                PronunciationCard(activeRuleCount, onClick = onOpenPronunciation)
            }
            item(key = "preview") {
                PreviewCard(
                    preview = preview,
                    changesOnly = viewModel.changesOnly,
                    onToggleChangesOnly = viewModel::toggleChangesOnly,
                )
            }
        }
    }

    if (pickingChapter) {
        ChapterPickerDialog(
            chapters = chapters,
            selectedId = selectedChapterId,
            onSelect = {
                viewModel.selectChapter(it)
                pickingChapter = false
            },
            onDismiss = { pickingChapter = false },
        )
    }
}

@Composable
private fun StudioMenu(enabled: Boolean, onRemoveEmpty: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.book_remove_empty_chapters)) },
                enabled = enabled,
                onClick = {
                    expanded = false
                    onRemoveEmpty()
                },
            )
        }
    }
}

@Composable
private fun StudioCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier
            .widthIn(max = CONTENT_WIDTH)
            .fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        content()
    }
}

@Composable
private fun SampleChapterCard(chapter: ChapterSummary?, sentenceCount: Int?, onClick: () -> Unit) {
    StudioCard {
        Row(
            modifier = Modifier
                .clickable(enabled = chapter != null, onClick = onClick)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.studio_sample_chapter),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = chapter?.let { chapterLabel(it.orderIndex, it.title) }
                        ?: stringResource(R.string.studio_no_chapters),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (chapter != null && sentenceCount != null) {
                    Text(
                        text = stringResource(R.string.studio_sentences_after_cleaning, sentenceCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
        }
    }
}

@Composable
private fun ChapterPickerDialog(
    chapters: List<ChapterSummary>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.studio_sample_chapter)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 400.dp)) {
                items(chapters, key = { it.id }) { chapter ->
                    Text(
                        text = chapterLabel(chapter.orderIndex, chapter.title),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (chapter.id == selectedId) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(chapter.id) }
                            .padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun TrimCard(config: CleaningConfig, onAdjustStart: (Int) -> Unit, onAdjustEnd: (Int) -> Unit) {
    StudioCard {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TrimStepper(
                label = stringResource(R.string.studio_trim_start, config.trimStartLines),
                value = config.trimStartLines,
                onAdjust = onAdjustStart,
                modifier = Modifier.weight(1f),
            )
            TrimStepper(
                label = stringResource(R.string.studio_trim_end, config.trimEndLines),
                value = config.trimEndLines,
                onAdjust = onAdjustEnd,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun TrimStepper(label: String, value: Int, onAdjust: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalIconButton(onClick = { onAdjust(-1) }, enabled = value > 0) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = stringResource(R.string.studio_trim_less, label),
                )
            }
            FilledTonalIconButton(onClick = { onAdjust(1) }) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.studio_trim_more, label),
                )
            }
        }
    }
}

@Composable
private fun RulesCard(
    config: CleaningConfig,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onToggleRule: (CleaningRuleId) -> Unit,
    onReset: () -> Unit,
) {
    StudioCard {
        Column {
            Row(
                modifier = Modifier
                    .clickable(onClick = onToggleExpanded)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.studio_rules_title), style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = stringResource(
                            R.string.studio_rules_enabled,
                            config.enabledRules.size,
                            CleaningRuleId.entries.size,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = stringResource(
                        if (expanded) R.string.studio_rules_collapse else R.string.studio_rules_expand,
                    ),
                )
            }
            if (expanded) {
                CleaningRuleId.entries.forEach { rule ->
                    val enabled = rule in config.enabledRules
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = enabled, role = Role.Switch) { onToggleRule(rule) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(rule.titleRes), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = stringResource(rule.subtitleRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = enabled, onCheckedChange = null)
                    }
                }
                TextButton(
                    onClick = onReset,
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(8.dp),
                ) {
                    Text(stringResource(R.string.player_reset_defaults))
                }
            }
        }
    }
}

@Composable
private fun PronunciationCard(activeRules: Int, onClick: () -> Unit) {
    StudioCard {
        Row(
            modifier = Modifier
                .clickable(onClick = onClick)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.pronunciation_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    text = pluralStringResource(R.plurals.active_rules, activeRules, activeRules),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@Composable
private fun PreviewCard(preview: CleaningPreview?, changesOnly: Boolean, onToggleChangesOnly: () -> Unit) {
    StudioCard {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.studio_preview_title), style = MaterialTheme.typography.titleSmall)
                    if (preview != null) {
                        Text(
                            text = diffSummary(preview.previewDiff.changedLineCount, preview.previewSentenceCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                DiffFilterChip(changesOnly = changesOnly, onToggle = onToggleChangesOnly)
            }
            if (preview != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    InlineDiffView(
                        diff = preview.previewDiff,
                        changesOnly = changesOnly,
                        modifier = Modifier.heightIn(max = 420.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ApplyBar(
    manualCount: Int,
    overwrite: Boolean,
    onOverwriteChange: (Boolean) -> Unit,
    isApplying: Boolean,
    enabled: Boolean,
    onApply: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (manualCount > 0) {
                Row(
                    modifier = Modifier
                        .widthIn(max = CONTENT_WIDTH)
                        .fillMaxWidth()
                        .toggleable(
                            value = overwrite,
                            enabled = !isApplying,
                            role = Role.Checkbox,
                            onValueChange = onOverwriteChange,
                        )
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(checked = overwrite, onCheckedChange = null, enabled = !isApplying)
                    Text(
                        text = stringResource(R.string.studio_overwrite_manual, manualCount),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Button(
                onClick = onApply,
                enabled = enabled && !isApplying,
                modifier = Modifier
                    .widthIn(max = CONTENT_WIDTH)
                    .fillMaxWidth(),
            ) {
                if (isApplying) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(18.dp),
                        strokeWidth = 2.dp,
                    )
                }
                Text(stringResource(R.string.studio_apply))
            }
        }
    }
}
