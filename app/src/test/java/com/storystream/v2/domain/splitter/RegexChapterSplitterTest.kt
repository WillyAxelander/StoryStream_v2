package com.storystream.v2.domain.splitter

import com.storystream.v2.domain.text.SentenceSplitter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RegexChapterSplitterTest {

    private val splitter = RegexChapterSplitter(SentenceSplitter())

    private fun split(text: String, preset: ChapterSplitPreset) =
        splitter.previewSplit(text, preset.pattern).getOrThrow()

    @Test
    fun `chapter headings in digits, abbreviations, numerals and words`() {
        val text = "Chapter 1\n\nOne. Two.\n\nCh. 12 - Night\nThree.\n\nCHAPTER IV\nFour.\nChapter Five\nFive."

        val parts = split(text, ChapterSplitPreset.CHAPTER_NUMBER)

        assertEquals(listOf("Chapter 1", "Ch. 12 - Night", "CHAPTER IV", "Chapter Five"), parts.map { it.title })
        assertEquals("One. Two.", parts.first().body)
        assertEquals(2, parts.first().sentenceCount)
        assertEquals("One. Two.", parts.first().previewSnippet)
    }

    @Test
    fun `part and book headings`() {
        val parts = split("Part 1\nA.\nBOOK II: Return\nB.\nActually not.", ChapterSplitPreset.PART_OR_BOOK)

        assertEquals(listOf("Part 1", "BOOK II: Return"), parts.map { it.title })
        assertEquals("B.\nActually not.", parts.last().body)
    }

    @Test
    fun `prologue and epilogue sit alongside chapters`() {
        val text = "Prologue\nA.\nChapter 2\nB.\nEpilogue\nC."

        val parts = split(text, ChapterSplitPreset.PROLOGUE_CHAPTER_EPILOGUE)

        assertEquals(listOf("Prologue", "Chapter 2", "Epilogue"), parts.map { it.title })
    }

    @Test
    fun `markdown markers are dropped from titles`() {
        val parts = split("# The Door\nA.\n### The Key\nB.\n#hashtag\nC.", ChapterSplitPreset.MARKDOWN_HEADING)

        assertEquals(listOf("The Door", "The Key"), parts.map { it.title })
    }

    @Test
    fun `text before the first heading becomes front matter`() {
        val parts = split("Copyright notice.\n\nChapter 1\nA.", ChapterSplitPreset.CHAPTER_NUMBER)

        assertEquals(listOf("Front Matter", "Chapter 1"), parts.map { it.title })
        assertEquals("Copyright notice.", parts.first().body)
    }

    @Test
    fun `headings with nothing to read are left out`() {
        val parts = split("Chapter 1\n\nChapter 2\n* * *\nChapter 3\nA.", ChapterSplitPreset.CHAPTER_NUMBER)

        assertEquals(listOf("Chapter 3"), parts.map { it.title })
    }

    @Test
    fun `no matching heading leaves a single chapter`() {
        val parts = split("Just some prose.\nMore of it.", ChapterSplitPreset.CHAPTER_NUMBER)

        assertEquals(1, parts.size)
        assertEquals("Just some prose.\nMore of it.", parts.single().body)
    }

    @Test
    fun `case can be made to matter`() {
        val parts = splitter.previewSplit("x\nchapter\nA.", "^Chapter$", ignoreCase = false).getOrThrow()

        assertEquals(1, parts.size)
    }

    @Test
    fun `long snippets are cut short`() {
        val parts = split("Chapter 1\n" + "word ".repeat(100), ChapterSplitPreset.CHAPTER_NUMBER)

        assertTrue(parts.single().previewSnippet.endsWith("…"))
        assertTrue(parts.single().previewSnippet.length <= 81)
    }

    @Test
    fun `an invalid or blank pattern fails with a message`() {
        val invalid = splitter.previewSplit("text", "([")

        assertTrue(invalid.exceptionOrNull()?.message.orEmpty().startsWith("Invalid pattern"))
        assertTrue(splitter.previewSplit("text", "  ").isFailure)
    }
}
