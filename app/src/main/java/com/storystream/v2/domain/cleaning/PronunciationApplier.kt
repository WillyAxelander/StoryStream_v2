package com.storystream.v2.domain.cleaning

import java.util.regex.PatternSyntaxException

/** Applies pronunciation rules in order. A rule that cannot run is skipped, never thrown. */
object PronunciationApplier {

    fun apply(text: String, rules: List<PronunciationRule>): String =
        rules.filter { it.isEnabled && it.pattern.isNotBlank() }.fold(text, ::applyRule)

    /** Why a regex rule would be skipped, or null if it can run. */
    fun regexError(pattern: String, replacement: String, ignoreCase: Boolean = true): String? {
        val groups = try {
            compile(PronunciationRule(pattern = pattern, isRegex = true, ignoreCase = ignoreCase))
                .toPattern()
                .matcher("")
                .groupCount()
        } catch (e: IllegalArgumentException) {
            return (e as? PatternSyntaxException)?.description ?: e.message ?: "Invalid pattern"
        }
        return replacementError(replacement, groups)
    }

    private fun applyRule(text: String, rule: PronunciationRule): String =
        try {
            replaceAndTidy(text, rule)
        } catch (_: IllegalArgumentException) {
            text
        } catch (_: IndexOutOfBoundsException) {
            // The replacement names a group the pattern does not have.
            text
        }

    private fun compile(rule: PronunciationRule): Regex {
        val options = buildSet {
            if (rule.ignoreCase) add(RegexOption.IGNORE_CASE)
            // So that ^ and $ in a user's pattern mean the start and end of a line.
            if (rule.isRegex) add(RegexOption.MULTILINE)
        }
        if (rule.isRegex) return Regex(rule.pattern, options)

        var source = Regex.escape(rule.pattern)
        // Lookarounds rather than \b, which treats non-ASCII letters differently between runtimes.
        if (rule.wholeWord && isWordChar(rule.pattern.first())) source = "(?<!$WORD_CHAR)$source"
        if (rule.wholeWord && isWordChar(rule.pattern.last())) source = "$source(?!$WORD_CHAR)"
        return Regex(source, options)
    }

    private fun isWordChar(char: Char): Boolean = char.isLetterOrDigit() || char == '_'

    /**
     * Replaces every match. Where a match was removed or blanked, the spaces around it are tidied;
     * spacing elsewhere and all line breaks are left as they are.
     */
    private fun replaceAndTidy(text: String, rule: PronunciationRule): String {
        val matcher = compile(rule).toPattern().matcher(text)
        val replacement = if (rule.isRegex) rule.replacement else Regex.escapeReplacement(rule.replacement)
        // StringBuffer: the StringBuilder overloads need a much newer Android.
        val out = StringBuffer(text.length)
        val seams = mutableListOf<Int>()
        var lastEnd = 0
        while (matcher.find()) {
            val seam = out.length + (matcher.start() - lastEnd)
            matcher.appendReplacement(out, replacement)
            lastEnd = matcher.end()
            if (out.substring(seam).isBlank()) seams += seam
        }
        matcher.appendTail(out)
        // From the end, so that earlier positions stay valid.
        seams.asReversed().forEach { tidySpaces(out, it) }
        return out.toString()
    }

    private fun tidySpaces(out: StringBuffer, seam: Int) {
        var from = seam.coerceAtMost(out.length)
        var to = from
        while (from > 0 && out[from - 1] in HORIZONTAL_SPACE) from--
        while (to < out.length && out[to] in HORIZONTAL_SPACE) to++
        val atLineEdge = from == 0 || out[from - 1] == '\n' || to == out.length || out[to] == '\n'
        if (atLineEdge) {
            out.delete(from, to)
        } else if (to - from > 1) {
            out.replace(from, to, " ")
        }
    }

    /** Java only reports a bad replacement once something matches, so check it up front. */
    private fun replacementError(replacement: String, groups: Int): String? {
        var i = 0
        while (i < replacement.length) {
            val next = replacement.getOrNull(i + 1)
            when (replacement[i]) {
                '\\' -> {
                    if (next == null) return "Replacement ends with a lone \\"
                    i += 2
                }
                '$' -> {
                    if (next == '{') {
                        i += 2
                    } else if (next != null && next in '0'..'9') {
                        if (next.digitToInt() > groups) return "The pattern has no group $next"
                        i += 2
                    } else {
                        return "Write \\$ for a literal $"
                    }
                }
                else -> i++
            }
        }
        return null
    }

    private const val WORD_CHAR = """[\p{L}\p{M}\p{N}_]"""
    private const val HORIZONTAL_SPACE = " \t"
}
