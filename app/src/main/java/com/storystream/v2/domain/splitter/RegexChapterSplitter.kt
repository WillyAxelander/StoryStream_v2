package com.storystream.v2.domain.splitter

import com.storystream.v2.domain.text.SentenceSplitter
import java.util.regex.PatternSyntaxException

/** One chapter that a split would create. */
data class SplitChapterPreview(
    val title: String,
    val body: String,
    val sentenceCount: Int,
    val previewSnippet: String,
)

/** Splits a chapter's text at its heading lines. */
class RegexChapterSplitter(private val sentenceSplitter: SentenceSplitter) {

    /**
     * Each line that matches [regexPattern] starts a chapter and becomes its title. Parts with
     * nothing to read are left out. Fails, with a message for the user, on a blank or invalid pattern.
     */
    fun previewSplit(
        text: String,
        regexPattern: String,
        ignoreCase: Boolean = true,
    ): Result<List<SplitChapterPreview>> {
        if (regexPattern.isBlank()) return Result.failure(IllegalArgumentException("Enter a pattern"))
        val options = buildSet {
            add(RegexOption.MULTILINE)
            if (ignoreCase) add(RegexOption.IGNORE_CASE)
        }
        val regex = try {
            Regex(regexPattern, options)
        } catch (e: IllegalArgumentException) {
            val reason = (e as? PatternSyntaxException)?.description ?: e.message
            return Result.failure(IllegalArgumentException("Invalid pattern: $reason", e))
        }

        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        // Line by line, so that a \s in the pattern cannot run a heading into its neighbours.
        val headings = lines.indices.filter { lines[it].isNotBlank() && regex.containsMatchIn(lines[it]) }
        if (headings.isEmpty()) return Result.success(listOfNotNull(part(UNSPLIT_TITLE, lines)))

        val frontMatter = part(FRONT_MATTER_TITLE, lines.subList(0, headings.first()))
        val chapters = headings.mapIndexedNotNull { i, line ->
            val end = headings.getOrElse(i + 1) { lines.size }
            part(title(lines[line], number = i + 1), lines.subList(line + 1, end))
        }
        return Result.success(listOfNotNull(frontMatter) + chapters)
    }

    private fun title(heading: String, number: Int): String =
        heading.trim().replaceFirst(MARKDOWN_MARKERS, "").ifEmpty { "Chapter $number" }

    private fun part(title: String, lines: List<String>): SplitChapterPreview? {
        val body = lines.joinToString("\n").trim()
        val sentences = sentenceSplitter.split(body)
        if (sentences.isEmpty()) return null
        return SplitChapterPreview(title, body, sentences.size, snippet(body))
    }

    private fun snippet(body: String): String {
        val start = body.take(SNIPPET_CHARS * 2).replace(WHITESPACE, " ")
        if (start.length <= SNIPPET_CHARS && body.length <= SNIPPET_CHARS * 2) return start
        return start.take(SNIPPET_CHARS).trimEnd() + "…"
    }

    private companion object {
        const val FRONT_MATTER_TITLE = "Front Matter"
        const val UNSPLIT_TITLE = "Whole chapter"
        const val SNIPPET_CHARS = 80
        val MARKDOWN_MARKERS = Regex("""^#+\s*""")
        val WHITESPACE = Regex("""\s+""")
    }
}
