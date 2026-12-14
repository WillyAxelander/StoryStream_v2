package com.storystream.v2.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.storystream.v2.R
import com.storystream.v2.domain.cleaning.DiffKind
import com.storystream.v2.domain.cleaning.DiffLine
import com.storystream.v2.domain.cleaning.TextDiffResult
import com.storystream.v2.ui.theme.statusColors

/** The lines to show: every line, or only the changed ones. */
internal fun visibleDiffLines(diff: TextDiffResult, changesOnly: Boolean): List<DiffLine> =
    if (changesOnly) diff.lines.filter { it.hasChanges } else diff.lines

/** A removed or added blank line has nothing to highlight, so it is shown as a line break mark. */
internal fun diffLineText(
    line: DiffLine,
    unchanged: SpanStyle,
    removed: SpanStyle,
    added: SpanStyle,
): AnnotatedString = buildAnnotatedString {
    for (token in line.tokens) {
        val style = when (token.kind) {
            DiffKind.UNCHANGED -> unchanged
            DiffKind.REMOVED -> removed
            DiffKind.ADDED -> added
        }
        val text = if (token.text.isEmpty() && token.kind != DiffKind.UNCHANGED) "↵" else token.text
        withStyle(style) { append(text) }
    }
}

/** A scrolling inline diff. Give it a bounded height when it sits inside another scrolling list. */
@Composable
fun InlineDiffView(
    diff: TextDiffResult,
    changesOnly: Boolean,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(12.dp),
) {
    val lines = remember(diff, changesOnly) { visibleDiffLines(diff, changesOnly) }
    if (changesOnly && diff.changedLineCount == 0) {
        Text(
            text = stringResource(R.string.diff_no_changes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = modifier
                .fillMaxWidth()
                .padding(24.dp),
        )
        return
    }

    val colors = MaterialTheme.colorScheme
    val online = MaterialTheme.statusColors.statusOnline
    val unchanged = SpanStyle(color = colors.onSurfaceVariant)
    val removed = SpanStyle(
        color = colors.error,
        background = colors.error.copy(alpha = 0.14f),
        textDecoration = TextDecoration.LineThrough,
    )
    val added = SpanStyle(color = online, background = online.copy(alpha = 0.16f))

    LazyColumn(
        modifier = modifier,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(lines) { line ->
            Text(
                text = diffLineText(line, unchanged, removed, added),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Switches a diff between its changed lines and all lines. */
@Composable
fun DiffFilterChip(changesOnly: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    FilterChip(
        selected = changesOnly,
        onClick = onToggle,
        label = {
            Text(stringResource(if (changesOnly) R.string.diff_changes_only else R.string.diff_all_lines))
        },
        modifier = modifier,
    )
}
