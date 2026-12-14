package com.storystream.v2.domain.text

/**
 * Splits text into the sentences that are synthesized one by one.
 *
 * Paragraphs (separated by blank lines) are split first, so a heading without punctuation stays a
 * sentence of its own, and so are decorative dividers, which are removed. Within a paragraph, line
 * breaks and repeated spaces collapse to one space.
 */
class SentenceSplitter(customAbbreviations: List<String> = emptyList()) {

    private val abbreviations: Set<String> =
        (Abbreviations.known + customAbbreviations).map(::normalize).toSet()

    private val mayEndSentence: Set<String> =
        Abbreviations.mayEndSentence.map(::normalize).toSet() - customAbbreviations.map(::normalize).toSet()

    /** Returns an empty list for blank text. Fragments with nothing to pronounce, like "* * *", are dropped. */
    fun split(text: String): List<String> =
        text.replace("\r\n", "\n")
            .replace('\r', '\n')
            // What is left is a blank line, so the text on either side stays apart.
            .replace(DIVIDER_LINE, "")
            .split(PARAGRAPH_BREAK)
            .map { it.replace(WHITESPACE, " ").trim() }
            .flatMap(::splitParagraph)
            .filter { sentence -> sentence.any(Char::isLetterOrDigit) }

    private fun splitParagraph(text: String): List<String> {
        val sentences = mutableListOf<String>()
        var start = 0
        var i = 0
        while (i < text.length) {
            if (text[i] !in END_PUNCTUATION) {
                i++
                continue
            }
            var end = i + 1
            while (end < text.length && text[end] in END_PUNCTUATION) end++
            val punctuationEnd = end
            end = consumeClosingMarks(text, end)

            val isSinglePeriod = text[i] == '.' && punctuationEnd == i + 1
            val isBoundary = (end == text.length || text[end] == ' ') &&
                !(isSinglePeriod && isNonEndingPeriod(text, start, i, end)) &&
                !continuesInLowercase(text, i, punctuationEnd, end)
            if (isBoundary) {
                sentences += text.substring(start, end).trim()
                start = end
            }
            i = end
        }
        sentences += text.substring(start).trim()
        return sentences.filter { it.isNotEmpty() }
    }

    /** Also pulls in a ']' separated by a space, so `"Hello." ]` stays one sentence. */
    private fun consumeClosingMarks(text: String, index: Int): Int {
        var i = index
        while (i < text.length && text[i] in CLOSING_MARKS) i++
        var next = i
        while (next < text.length && text[next] == ' ') next++
        return if (next < text.length && text[next] == ']') next + 1 else i
    }

    /**
     * An ellipsis, or the `?` or `!` of a quoted line with its dialogue tag ("Wait!" he said),
     * carries on when a lowercase word follows.
     */
    private fun continuesInLowercase(text: String, start: Int, punctuationEnd: Int, end: Int): Boolean {
        if (text.getOrNull(end + 1)?.isLowerCase() != true) return false
        val punctuation = text.substring(start, punctuationEnd)
        return if (punctuation.any { it == '?' || it == '!' }) {
            text.substring(punctuationEnd, end).any { it in CLOSING_QUOTES }
        } else {
            punctuation.length > 1 || punctuation == "…"
        }
    }

    private fun isNonEndingPeriod(text: String, segmentStart: Int, dotIndex: Int, end: Int): Boolean {
        if (isInitial(text, dotIndex)) return true
        val word = wordBefore(text, segmentStart, dotIndex)
        if (word.isEmpty()) return false
        if (word !in abbreviations && word.replace(".", "") !in abbreviations) return false
        return word !in mayEndSentence || !startsCapitalized(text, end)
    }

    private fun startsCapitalized(text: String, from: Int): Boolean {
        var i = from
        while (i < text.length && (text[i] == ' ' || text[i] in OPENING_MARKS)) i++
        return i < text.length && text[i].isUpperCase()
    }

    private fun wordBefore(text: String, segmentStart: Int, dotIndex: Int): String {
        var wordStart = dotIndex
        while (wordStart > segmentStart && text[wordStart - 1] != ' ') wordStart--
        while (wordStart < dotIndex && text[wordStart] in OPENING_MARKS) wordStart++
        return text.substring(wordStart, dotIndex).lowercase()
    }

    /** A single letter before the period, as in "J. K. Rowling". */
    private fun isInitial(text: String, dotIndex: Int): Boolean {
        if (dotIndex == 0 || !text[dotIndex - 1].isLetter()) return false
        return dotIndex == 1 || text[dotIndex - 2] == ' ' || text[dotIndex - 2] in OPENING_MARKS
    }

    private fun normalize(abbreviation: String): String = abbreviation.trim().trimEnd('.').lowercase()

    private companion object {
        /** A line of nothing but ornaments, such as "* * *" or "———". */
        val DIVIDER_LINE = Regex(
            "^[ \\t\\u00A0]*[*~_=#+•·◆◇○●★☆✦✧❖⁂—–-][*~_=#+•·◆◇○●★☆✦✧❖⁂—– \\t\\u00A0-]*$",
            RegexOption.MULTILINE,
        )
        val PARAGRAPH_BREAK = Regex("\r?\n\\s*\r?\n")
        val WHITESPACE = Regex("\\s+")
        const val END_PUNCTUATION = ".?!…"
        const val CLOSING_MARKS = "\"'”’)]"
        const val CLOSING_QUOTES = "\"'”’"
        const val OPENING_MARKS = "\"'“‘(["
    }
}
