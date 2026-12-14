package com.storystream.v2.domain.cleaning

/**
 * Cleans chapter text for reading aloud. Pure: always run it on the raw text, so that running it
 * again never compounds.
 */
class TextCleaningPipeline {

    fun clean(rawText: String, config: CleaningConfig = CleaningConfig()): String {
        val normalized = rawText.replace("\r\n", "\n").replace('\r', '\n')
        val trimmed = trimLines(normalized, config.trimStartLines, config.trimEndLines)
        val cleaned = CleaningRuleId.entries
            .filter { it in config.enabledRules }
            .fold(trimmed) { text, rule -> apply(rule, text) }
        return PronunciationApplier.apply(cleaned, config.pronunciationRules).trim()
    }

    private fun trimLines(text: String, start: Int, end: Int): String {
        val fromTop = start.coerceAtLeast(0)
        val fromBottom = end.coerceAtLeast(0)
        if (fromTop == 0 && fromBottom == 0) return text
        // A final line break does not count as a line of its own.
        val lines = text.removeSuffix("\n").split('\n')
        if (fromTop.toLong() + fromBottom >= lines.size) return ""
        return lines.subList(fromTop, lines.size - fromBottom).joinToString("\n")
    }

    private fun apply(rule: CleaningRuleId, text: String): String = when (rule) {
        CleaningRuleId.REMOVE_PAGE_NUMBERS -> removePageNumbers(text)
        CleaningRuleId.REMOVE_HYPHENATED_BREAKS -> text.replace(HYPHENATED_BREAK, "$1$2")
        CleaningRuleId.REMOVE_BROKEN_LINE_BREAKS -> text.replace(BROKEN_LINE_BREAK, " ")
        CleaningRuleId.REMOVE_REPEATED_HEADERS -> removeRepeatedHeaders(text)
        CleaningRuleId.NORMALIZE_QUOTES ->
            text.replace(SINGLE_QUOTES, "'").replace(DOUBLE_QUOTES, "\"")
        CleaningRuleId.NORMALIZE_DASHES -> normalizeDashes(text)
        CleaningRuleId.COLLAPSE_WHITESPACE -> collapseWhitespace(text)
        CleaningRuleId.REMOVE_EXCESSIVE_BLANK_LINES -> text.replace(EXCESSIVE_BLANK_LINES, "\n\n")
    }

    /** A number on the first line is more likely a chapter number than a page number. */
    private fun removePageNumbers(text: String): String =
        text.split('\n')
            .filterIndexed { index, line -> index == 0 || !PAGE_NUMBER_LINE.matches(line) }
            .joinToString("\n")

    private fun removeRepeatedHeaders(text: String): String {
        val lines = text.split('\n')
        val repeated = lines
            .map { it.trim() }
            .filter(::canBeHeader)
            .groupingBy { it }
            .eachCount()
            .filterValues { it >= HEADER_MIN_REPEATS }
            .keys
        if (repeated.isEmpty()) return text
        return lines.filterNot { it.trim() in repeated }.joinToString("\n")
    }

    /** Dialogue, exclamations and section markers repeat legitimately, so they are never headers. */
    private fun canBeHeader(line: String): Boolean =
        line.length in 1..HEADER_MAX_LENGTH &&
            line.any(Char::isLetter) &&
            line.first() !in OPENING_QUOTES &&
            line.last() !in SPOKEN_ENDINGS &&
            line.filter(Char::isLetter).lowercase() !in REPEATABLE_LINES

    /**
     * Only takes in the spaces around a dash, never line breaks. Lines without any words, such as
     * a "———" divider, are left alone.
     */
    private fun normalizeDashes(text: String): String =
        text.split('\n').joinToString("\n") { line ->
            if (line.none(Char::isLetterOrDigit)) {
                line
            } else {
                DASH.replace(line) { match ->
                    val before = if (match.range.first == 0) "" else " "
                    val after = if (match.range.last == line.lastIndex) "" else " "
                    "$before—$after"
                }
            }
        }

    private fun collapseWhitespace(text: String): String =
        text.replace(' ', ' ')
            .split('\n')
            .joinToString("\n") { it.replace(SPACE_RUN, " ").trimEnd() }

    private companion object {
        const val HEADER_MAX_LENGTH = 80
        const val HEADER_MIN_REPEATS = 3
        const val OPENING_QUOTES = "\"'“‘„‟‚‛«"
        const val SPOKEN_ENDINGS = ".!?…\"'”’»"

        /** Compared with only the letters of a line, lowercased. */
        val REPEATABLE_LINES = setOf(
            "yes", "no", "what", "why", "ok", "okay", "ding", "boom", "bang", "crash", "click",
            "silence", "later", "meanwhile", "interlude", "end", "theend", "tobecontinued",
        )

        val PAGE_NUMBER_LINE = Regex("""\s*[-—–]?\s*\d{1,5}\s*[-—–]?\s*""")
        val HYPHENATED_BREAK = Regex("""([\p{L}\p{N}_])-\n\s*([a-z])""")
        val BROKEN_LINE_BREAK = Regex("""(?<=[a-z,])[ \t]*\n(?=[a-z])""")
        val SINGLE_QUOTES = Regex("[‘’‚‛]")
        val DOUBLE_QUOTES = Regex("[“”„‟]")
        val DASH = Regex("[ \t ]*[—–]+[ \t ]*")
        val SPACE_RUN = Regex("[ \t]+")
        val EXCESSIVE_BLANK_LINES = Regex("\n{3,}")
    }
}
