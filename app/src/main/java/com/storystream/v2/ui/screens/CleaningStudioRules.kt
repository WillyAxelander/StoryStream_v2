package com.storystream.v2.ui.screens

import androidx.annotation.StringRes
import com.storystream.v2.R
import com.storystream.v2.data.library.CleanBookResult
import com.storystream.v2.domain.cleaning.CleaningConfig
import com.storystream.v2.domain.cleaning.CleaningRuleId

internal fun CleaningConfig.toggleRule(rule: CleaningRuleId): CleaningConfig =
    copy(enabledRules = if (rule in enabledRules) enabledRules - rule else enabledRules + rule)

internal fun CleaningConfig.adjustTrimStart(delta: Int): CleaningConfig =
    copy(trimStartLines = (trimStartLines + delta).coerceAtLeast(0))

internal fun CleaningConfig.adjustTrimEnd(delta: Int): CleaningConfig =
    copy(trimEndLines = (trimEndLines + delta).coerceAtLeast(0))

/** Turns the rules back to their defaults and leaves the trimming alone. */
internal fun CleaningConfig.withDefaultRules(): CleaningConfig =
    copy(enabledRules = CleaningConfig().enabledRules)

private fun counted(count: Int, noun: String): String = "$count $noun${if (count == 1) "" else "s"}"

internal fun applyResultMessage(result: CleanBookResult): String {
    val cleaned = "Cleaned ${counted(result.updatedChapters, "chapter")}"
    if (result.skippedManualChapters == 0) return cleaned
    return "$cleaned (${counted(result.skippedManualChapters, "manual edit")} kept)"
}

internal fun removedEmptyMessage(count: Int): String =
    if (count == 0) "No empty chapters found" else "Removed ${counted(count, "empty chapter")}"

internal fun diffSummary(changedLines: Int, sentences: Int): String =
    "${counted(changedLines, "line")} changed · ${counted(sentences, "sentence")}"

internal fun chapterLabel(orderIndex: Int, title: String): String = "Ch. ${orderIndex + 1} · $title"

@get:StringRes
internal val CleaningRuleId.titleRes: Int
    get() = when (this) {
        CleaningRuleId.REMOVE_PAGE_NUMBERS -> R.string.rule_page_numbers
        CleaningRuleId.REMOVE_HYPHENATED_BREAKS -> R.string.rule_hyphenated_breaks
        CleaningRuleId.REMOVE_BROKEN_LINE_BREAKS -> R.string.rule_broken_line_breaks
        CleaningRuleId.REMOVE_REPEATED_HEADERS -> R.string.rule_repeated_headers
        CleaningRuleId.NORMALIZE_QUOTES -> R.string.rule_quotes
        CleaningRuleId.NORMALIZE_DASHES -> R.string.rule_dashes
        CleaningRuleId.COLLAPSE_WHITESPACE -> R.string.rule_whitespace
        CleaningRuleId.REMOVE_EXCESSIVE_BLANK_LINES -> R.string.rule_blank_lines
    }

@get:StringRes
internal val CleaningRuleId.subtitleRes: Int
    get() = when (this) {
        CleaningRuleId.REMOVE_PAGE_NUMBERS -> R.string.rule_page_numbers_body
        CleaningRuleId.REMOVE_HYPHENATED_BREAKS -> R.string.rule_hyphenated_breaks_body
        CleaningRuleId.REMOVE_BROKEN_LINE_BREAKS -> R.string.rule_broken_line_breaks_body
        CleaningRuleId.REMOVE_REPEATED_HEADERS -> R.string.rule_repeated_headers_body
        CleaningRuleId.NORMALIZE_QUOTES -> R.string.rule_quotes_body
        CleaningRuleId.NORMALIZE_DASHES -> R.string.rule_dashes_body
        CleaningRuleId.COLLAPSE_WHITESPACE -> R.string.rule_whitespace_body
        CleaningRuleId.REMOVE_EXCESSIVE_BLANK_LINES -> R.string.rule_blank_lines_body
    }
