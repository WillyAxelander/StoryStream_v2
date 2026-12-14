package com.storystream.v2.domain.text

/**
 * Splits text into the sentences that are synthesized one by one.
 *
 * Paragraphs (separated by blank lines) are split first, so a heading without punctuation stays a
 * sentence of its own. Within a paragraph, line breaks and repeated spaces collapse to one space.
 */
class SentenceSplitter(customAbbreviations: List<String> = emptyList()) {

    private val abbreviations: Set<String> =
        (Abbreviations.known + customAbbreviations).map { it.trim().trimEnd('.').lowercase() }.toSet()

    /** Returns an empty list for blank text. Fragments with nothing to pronounce, like "* * *", are dropped. */
    fun split(text: String): List<String> =
        text.split(PARAGRAPH_BREAK)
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
            end = consumeClosingMarks(text, end)

            val isBoundary = (end == text.length || text[end] == ' ') &&
                !(text[i] == '.' && (isAbbreviation(text, start, i) || isInitial(text, i)))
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

    private fun isAbbreviation(text: String, segmentStart: Int, dotIndex: Int): Boolean {
        var wordStart = dotIndex
        while (wordStart > segmentStart && text[wordStart - 1] != ' ') wordStart--
        while (wordStart < dotIndex && text[wordStart] in OPENING_MARKS) wordStart++
        val word = text.substring(wordStart, dotIndex).lowercase()
        if (word.isEmpty()) return false
        return word in abbreviations || word.replace(".", "") in abbreviations
    }

    /** A single letter before the period, as in "J. K. Rowling". */
    private fun isInitial(text: String, dotIndex: Int): Boolean {
        if (dotIndex == 0 || !text[dotIndex - 1].isLetter()) return false
        return dotIndex == 1 || text[dotIndex - 2] == ' ' || text[dotIndex - 2] in OPENING_MARKS
    }

    private companion object {
        val PARAGRAPH_BREAK = Regex("\r?\n\\s*\r?\n")
        val WHITESPACE = Regex("\\s+")
        const val END_PUNCTUATION = ".?!…"
        const val CLOSING_MARKS = "\"'”’)]"
        const val OPENING_MARKS = "\"'“‘(["
    }
}
