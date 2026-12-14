package com.storystream.v2.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.storystream.v2.R
import com.storystream.v2.ui.components.ConfirmDialog
import com.storystream.v2.ui.components.DiffFilterChip
import com.storystream.v2.ui.components.InlineDiffView

private enum class EditorMode(@StringRes val labelRes: Int) {
    EDIT(R.string.editor_mode_edit),
    COMPARE(R.string.editor_mode_compare),
    SENTENCES(R.string.editor_mode_sentences),
}

private enum class EditorDialog { DISCARD, RESET }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterEditorScreen(
    bookId: String,
    chapterId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ChapterEditorViewModel = viewModel(factory = ChapterEditorViewModel.factory(bookId, chapterId)),
) {
    var mode by rememberSaveable { mutableStateOf(EditorMode.EDIT) }
    var dialog by rememberSaveable { mutableStateOf<EditorDialog?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val message = viewModel.snackbarMessage
    LaunchedEffect(message) {
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.onSnackbarShown()
        }
    }

    val leave = {
        if (viewModel.hasUnsavedChanges) dialog = EditorDialog.DISCARD else onBack()
    }
    BackHandler(enabled = viewModel.hasUnsavedChanges) { dialog = EditorDialog.DISCARD }

    val ready = !viewModel.isLoading && !viewModel.isMissing

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(viewModel.chapterTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = leave) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = { viewModel.save() },
                        enabled = ready && viewModel.hasUnsavedChanges && !viewModel.isSaving,
                    ) {
                        Text(stringResource(R.string.action_save))
                    }
                    EditorMenu(
                        canReset = ready && viewModel.canResetToRaw && !viewModel.isSaving,
                        onReset = { dialog = EditorDialog.RESET },
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
        ) {
            if (!ready) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (viewModel.isMissing) {
                        Text(stringResource(R.string.editor_missing))
                    } else {
                        CircularProgressIndicator()
                    }
                }
                return@Column
            }
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                EditorMode.entries.forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = mode == option,
                        onClick = { mode = option },
                        shape = SegmentedButtonDefaults.itemShape(index, EditorMode.entries.size),
                    ) {
                        Text(stringResource(option.labelRes), maxLines = 1)
                    }
                }
            }
            when (mode) {
                EditorMode.EDIT -> EditPane(viewModel)
                EditorMode.COMPARE -> ComparePane(viewModel)
                EditorMode.SENTENCES -> SentencesPane(viewModel)
            }
        }
    }

    when (dialog) {
        EditorDialog.DISCARD -> ConfirmDialog(
            title = stringResource(R.string.editor_discard_title),
            body = stringResource(R.string.editor_discard_body),
            confirmLabel = stringResource(R.string.editor_discard),
            onConfirm = onBack,
            onDismiss = { dialog = null },
        )
        EditorDialog.RESET -> ConfirmDialog(
            title = stringResource(R.string.editor_reset_title),
            body = stringResource(R.string.editor_reset_body),
            confirmLabel = stringResource(R.string.editor_reset),
            onConfirm = viewModel::resetToRaw,
            onDismiss = { dialog = null },
        )
        null -> Unit
    }
}

@Composable
private fun EditorMenu(canReset: Boolean, onReset: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.editor_reset_action)) },
                enabled = canReset,
                onClick = {
                    expanded = false
                    onReset()
                },
            )
        }
    }
}

@Composable
private fun EditPane(viewModel: ChapterEditorViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (viewModel.hasOfflineAudio) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Text(
                    text = stringResource(R.string.editor_offline_audio_note),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
        OutlinedTextField(
            value = viewModel.editedText,
            onValueChange = viewModel::onTextChange,
            readOnly = viewModel.isSaving,
            textStyle = MaterialTheme.typography.bodyLarge,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        )
    }
}

@Composable
private fun ComparePane(viewModel: ChapterEditorViewModel) {
    val diff by viewModel.compareDiff.collectAsStateWithLifecycle()
    var changesOnly by rememberSaveable { mutableStateOf(true) }
    Column(Modifier.fillMaxSize()) {
        DiffFilterChip(
            changesOnly = changesOnly,
            onToggle = { changesOnly = !changesOnly },
            modifier = Modifier
                .align(Alignment.End)
                .padding(horizontal = 16.dp, vertical = 4.dp),
        )
        diff?.let {
            InlineDiffView(
                diff = it,
                changesOnly = changesOnly,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
            )
        }
    }
}

@Composable
private fun SentencesPane(viewModel: ChapterEditorViewModel) {
    val sentences = viewModel.previewSentences.collectAsStateWithLifecycle().value ?: return
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                text = stringResource(R.string.editor_sentence_total, sentences.size),
                style = MaterialTheme.typography.titleSmall,
            )
        }
        itemsIndexed(sentences) { index, sentence ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "#${index + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(sentence, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
