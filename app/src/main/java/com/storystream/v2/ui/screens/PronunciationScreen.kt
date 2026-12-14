package com.storystream.v2.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.storystream.v2.R
import com.storystream.v2.domain.cleaning.PronunciationApplier
import com.storystream.v2.domain.cleaning.PronunciationRule
import com.storystream.v2.ui.components.ConfirmDialog
import com.storystream.v2.ui.components.Pill

private val CONTENT_WIDTH = 640.dp

/** Stands for the rule being added, which has no ID yet. */
private const val NEW_RULE = ""

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PronunciationScreen(
    bookId: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PronunciationViewModel = viewModel(factory = PronunciationViewModel.factory(bookId)),
) {
    val rules by viewModel.rules.collectAsStateWithLifecycle()
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pronunciation_title), maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editingId = NEW_RULE },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.pronunciation_add)) },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
            // Room at the bottom so the button does not cover the last rule.
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (rules?.isEmpty() == true) {
                item(key = "empty") {
                    Text(
                        text = stringResource(R.string.pronunciation_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
            items(rules.orEmpty(), key = { it.id }) { rule ->
                RuleCard(
                    rule = rule,
                    onEdit = { editingId = rule.id },
                    onEnabledChange = { viewModel.setEnabled(rule.id, it) },
                    onDelete = { deletingId = rule.id },
                )
            }
        }
    }

    editingId?.let { id ->
        val existing = rules?.firstOrNull { it.id == id }
        if (id == NEW_RULE || existing != null) {
            RuleDialog(
                existing = existing,
                bookId = viewModel.bookId,
                onSave = {
                    viewModel.save(it)
                    editingId = null
                },
                onDismiss = { editingId = null },
            )
        }
    }

    rules?.firstOrNull { it.id == deletingId }?.let { rule ->
        ConfirmDialog(
            title = stringResource(R.string.pronunciation_delete_title),
            body = ruleSummary(rule),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = { viewModel.delete(rule.id) },
            onDismiss = { deletingId = null },
        )
    }
}

@Composable
private fun ruleSummary(rule: PronunciationRule): String {
    val replacement = rule.replacement.ifEmpty { stringResource(R.string.pronunciation_removes) }
    return "${rule.pattern} → $replacement"
}

@Composable
private fun RuleCard(
    rule: PronunciationRule,
    onEdit: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier
            .widthIn(max = CONTENT_WIDTH)
            .fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onEdit)
                .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = ruleSummary(rule),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(
                        stringResource(
                            if (rule.bookId == null) {
                                R.string.pronunciation_scope_global
                            } else {
                                R.string.pronunciation_scope_book
                            },
                        ),
                    )
                    if (rule.isRegex) Pill(stringResource(R.string.pronunciation_flag_regex))
                    if (!rule.ignoreCase) Pill(stringResource(R.string.pronunciation_flag_exact))
                }
            }
            Switch(checked = rule.isEnabled, onCheckedChange = onEnabledChange)
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.action_delete))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RuleDialog(
    existing: PronunciationRule?,
    bookId: String?,
    onSave: (PronunciationRule) -> Unit,
    onDismiss: () -> Unit,
) {
    var pattern by rememberSaveable { mutableStateOf(existing?.pattern.orEmpty()) }
    var replacement by rememberSaveable { mutableStateOf(existing?.replacement.orEmpty()) }
    // A rule added from a book is for that book unless the user says otherwise.
    var isGlobal by rememberSaveable { mutableStateOf(bookId == null || existing != null && existing.bookId == null) }
    var ignoreCase by rememberSaveable { mutableStateOf(existing?.ignoreCase ?: true) }
    var wholeWord by rememberSaveable { mutableStateOf(existing?.wholeWord ?: true) }
    var isRegex by rememberSaveable { mutableStateOf(existing?.isRegex ?: false) }
    var sample by rememberSaveable { mutableStateOf("") }

    val error = remember(pattern, replacement, isRegex, ignoreCase) {
        if (isRegex && pattern.isNotBlank()) {
            PronunciationApplier.regexError(pattern, replacement, ignoreCase)
        } else {
            null
        }
    }
    val rule = PronunciationRule(
        id = existing?.id ?: NEW_RULE,
        bookId = if (isGlobal) null else bookId,
        pattern = pattern,
        replacement = replacement,
        isRegex = isRegex,
        ignoreCase = ignoreCase,
        wholeWord = wholeWord,
        isEnabled = existing?.isEnabled ?: true,
        createdAt = existing?.createdAt ?: 0L,
    )
    // A plain-text pattern is its own example; a regex needs one typed.
    val tried = sample.ifEmpty { if (isRegex) "" else pattern }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (existing == null) R.string.pronunciation_add else R.string.pronunciation_edit,
                ),
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RuleTextField(
                    value = pattern,
                    onValueChange = { pattern = it },
                    label = stringResource(R.string.pronunciation_find),
                    error = error,
                )
                RuleTextField(
                    value = replacement,
                    onValueChange = { replacement = it },
                    label = stringResource(R.string.pronunciation_replace),
                )
                if (bookId != null) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = isGlobal,
                            onClick = { isGlobal = true },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                        ) {
                            Text(stringResource(R.string.pronunciation_scope_global))
                        }
                        SegmentedButton(
                            selected = !isGlobal,
                            onClick = { isGlobal = false },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                        ) {
                            Text(stringResource(R.string.pronunciation_scope_book))
                        }
                    }
                }
                SwitchRow(stringResource(R.string.pronunciation_ignore_case), ignoreCase) { ignoreCase = it }
                SwitchRow(
                    label = stringResource(R.string.pronunciation_whole_word),
                    checked = wholeWord && !isRegex,
                    enabled = !isRegex,
                ) { wholeWord = it }
                SwitchRow(stringResource(R.string.pronunciation_regex), isRegex) { isRegex = it }
                RuleTextField(
                    value = sample,
                    onValueChange = { sample = it },
                    label = stringResource(R.string.pronunciation_sample),
                )
                Text(
                    text = if (tried.isBlank() || error != null) {
                        stringResource(R.string.pronunciation_preview_hint)
                    } else {
                        stringResource(
                            R.string.pronunciation_preview,
                            PronunciationApplier.apply(tried, listOf(rule.copy(isEnabled = true))),
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(rule) }, enabled = pattern.isNotBlank() && error == null) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun RuleTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    error: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
        ),
    )
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(4.dp))
    }
}
