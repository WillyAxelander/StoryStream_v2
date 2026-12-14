package com.storystream.v2.domain.importer

/**
 * Finds chapters in PDF text by their heading lines.
 *
 * Headings that name themselves ("Chapter 1", "Prologue") always start a chapter. Numbered lines
 * ("3. The Road") could as easily be a list item, so a short section under one is kept as part of
 * the chapter before it.
 */
class PdfChapterSplitter {

    private class Section(val title: String?, val body: String, val isWeak: Boolean)

    private class Heading(val regex: Regex, val isWeak: Boolean = false)

    /** Returns an empty list if the pages hold no text. */
    fun splitPages(pages: List<String>, fallbackTitle: String): List<ImportedChapter> {
        val lines = pages.flatMap { it.lines() }.map { it.trim() }
        val text = lines.joinToString("\n").trim()
        if (text.isEmpty()) return emptyList()

        var sections = scan(lines, DEFAULT_HEADINGS)
        if (looksUnderSplit(sections)) {
            val looser = scan(lines, FALLBACK_HEADINGS)
            if (looser.size > sections.size) sections = looser
        }

        if (sections.all { it.title == null }) return listOf(ImportedChapter(fallbackTitle, text))
        return sections.map { ImportedChapter(it.title ?: FRONT_MATTER, it.body) }
    }

    private fun looksUnderSplit(sections: List<Section>): Boolean =
        sections.isEmpty() ||
            (sections.size <= FALLBACK_MAX_CHAPTERS &&
                sections.sumOf { it.body.length } / sections.size >= FALLBACK_AVERAGE_LENGTH)

    /** A heading with nothing under it, as in a table of contents, makes no section. */
    private fun scan(lines: List<String>, headings: List<Heading>): List<Section> {
        val sections = mutableListOf<Section>()
        var current: Heading? = null
        var title: String? = null
        val body = StringBuilder()

        fun flush() {
            val text = body.toString().trim()
            body.clear()
            if (text.isEmpty()) return
            val section = Section(title, text, current?.isWeak == true)
            val previous = sections.lastOrNull()
            if (previous != null && section.isWeak && text.length < MIN_WEAK_SECTION_LENGTH) {
                val merged = "${previous.body}\n\n${section.title}\n$text"
                sections[sections.lastIndex] = Section(previous.title, merged, previous.isWeak)
            } else {
                sections += section
            }
        }

        for (line in lines) {
            val heading = if (line.length > MAX_HEADING_LENGTH) {
                null
            } else {
                headings.firstOrNull { it.regex.containsMatchIn(line) }
            }
            if (heading == null) {
                body.appendLine(line)
            } else {
                flush()
                current = heading
                title = line
            }
        }
        flush()
        return sections
    }

    private companion object {
        const val FRONT_MATTER = "Front Matter"
        const val MAX_HEADING_LENGTH = 80
        const val MIN_WEAK_SECTION_LENGTH = 200
        const val FALLBACK_MAX_CHAPTERS = 5
        const val FALLBACK_AVERAGE_LENGTH = 5000

        private const val UNITS = "one|two|three|four|five|six|seven|eight|nine"
        private const val WORD_NUMBER =
            "(?:(?:twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety)(?:[- ](?:$UNITS))?" +
                "|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|$UNITS)"
        private const val NUMBER = "(?:\\d+|[IVXLC]+|$WORD_NUMBER)\\b"

        /**
         * What may follow the number: nothing, punctuation, or a capitalized title. This rejects
         * prose that happens to start a line, such as "Part I was the hardest".
         */
        private const val TITLE_TAIL = "(?=$|\\s*[:.\\-–—|]|\\s+(?-i:[A-Z\"'“‘]))"

        private fun ignoringCase(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

        val DEFAULT_HEADINGS = listOf(
            Heading(ignoringCase("^(?:chapter|part|act|book)\\s+$NUMBER$TITLE_TAIL")),
            Heading(ignoringCase("^(?:prologue|epilogue)(?:$|\\s*[:.\\-–—|])")),
            Heading(Regex("^\\d+\\.\\s+\\S+"), isWeak = true),
        )

        /** Numbers alone on a line. */
        val FALLBACK_HEADINGS = listOf(
            Heading(Regex("^\\d+$"), isWeak = true),
            Heading(Regex("^[IVXLC]+$"), isWeak = true),
        )
    }
}
