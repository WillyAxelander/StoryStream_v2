package com.storystream.v2.domain.cleaning

/** The toggleable cleaning rules, declared in the order they run. */
enum class CleaningRuleId(val defaultEnabled: Boolean = true) {
    REMOVE_PAGE_NUMBERS,
    REMOVE_HYPHENATED_BREAKS,
    REMOVE_BROKEN_LINE_BREAKS,
    REMOVE_REPEATED_HEADERS,
    NORMALIZE_QUOTES,
    NORMALIZE_DASHES,
    COLLAPSE_WHITESPACE,
    REMOVE_EXCESSIVE_BLANK_LINES,
}

/** Negative trim counts are treated as zero. */
data class CleaningConfig(
    val enabledRules: Set<CleaningRuleId> = CleaningRuleId.entries.filter { it.defaultEnabled }.toSet(),
    val trimStartLines: Int = 0,
    val trimEndLines: Int = 0,
    /** Run after the cleaning rules, in list order. */
    val pronunciationRules: List<PronunciationRule> = emptyList(),
)
