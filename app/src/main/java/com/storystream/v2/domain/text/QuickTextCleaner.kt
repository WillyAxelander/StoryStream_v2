package com.storystream.v2.domain.text

/** A light tidy-up for pasted text, mainly the hard line breaks of PDF and web copies. */
object QuickTextCleaner {
    private val doubleQuotes = Regex("[“”„‟]")
    private val singleQuotes = Regex("[‘’‚‛]")
    private val unicodeSpaces = Regex("[  -   　]")
    private val spaceRuns = Regex("[ \t]+")

    /** Paragraphs come out as single lines, separated by one blank line. */
    fun clean(raw: String): String {
        val lines = raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(doubleQuotes, "\"")
            .replace(singleQuotes, "'")
            .replace(unicodeSpaces, " ")
            .split('\n')
            .map { it.replace(spaceRuns, " ").trim() }

        val paragraphs = mutableListOf<String>()
        val paragraph = StringBuilder()
        fun endParagraph() {
            if (paragraph.isNotEmpty()) paragraphs += paragraph.toString()
            paragraph.clear()
        }
        for (line in lines) {
            if (line.isEmpty()) endParagraph() else paragraph.appendWrapped(line)
        }
        endParagraph()
        return paragraphs.joinToString("\n\n")
    }

    /** Appends a line that was wrapped from the text already here. */
    private fun StringBuilder.appendWrapped(line: String) {
        val afterHyphen = length >= 2 && this[length - 1] == '-' && this[length - 2].isLetter()
        when {
            isEmpty() -> Unit
            // "wonder-" + "ful" is one word broken in two.
            afterHyphen && line.first().isLowerCase() -> setLength(length - 1)
            // "Jean-" + "Paul" keeps its hyphen.
            afterHyphen && line.first().isLetterOrDigit() -> Unit
            else -> append(' ')
        }
        append(line)
    }
}
