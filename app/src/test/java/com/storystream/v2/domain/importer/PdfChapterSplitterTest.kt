package com.storystream.v2.domain.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfChapterSplitterTest {

    private val splitter = PdfChapterSplitter()

    private fun titles(vararg pages: String) = splitter.splitPages(pages.toList(), "Doc").map { it.title }

    private val longText = "The quick brown fox jumps over the lazy dog. ".repeat(150)

    @Test
    fun splitsOnChapterHeadingsAcrossPages() {
        val chapters = splitter.splitPages(
            listOf("Chapter 1\nFirst page.", "Still first.\nChapter 2\nSecond."),
            "Doc",
        )

        assertEquals(
            listOf(
                ImportedChapter("Chapter 1", "First page.\nStill first."),
                ImportedChapter("Chapter 2", "Second."),
            ),
            chapters,
        )
    }

    @Test
    fun recognizesTheOtherHeadingStyles() {
        val headings = listOf(
            "Prologue", "CHAPTER ONE", "Chapter Twenty-One: Home", "Part I", "Act II", "3. The Road", "Epilogue",
        )
        val page = headings.joinToString("\n") { "$it\n${"Words here. ".repeat(20)}" }

        assertEquals(headings, titles(page))
    }

    @Test
    fun textBeforeTheFirstHeadingIsFrontMatter() {
        assertEquals(listOf("Front Matter", "Chapter 1"), titles("A Novel\nby Someone\nChapter 1\nBegin."))
    }

    @Test
    fun ignoresProseAndShortNumberedListItems() {
        val chapters = splitter.splitPages(
            listOf("Chapter 1\nPart I was the hardest.\nchapter in which we wait.\n1. eggs\nand milk"),
            "Doc",
        )

        assertEquals(listOf("Chapter 1"), chapters.map { it.title })
        assertTrue(chapters.single().rawText.contains("1. eggs\nand milk"))
    }

    @Test
    fun triesBareNumbersWhenTheChaptersAreHuge() {
        assertEquals(listOf("1", "2", "3"), titles("1\n$longText\n2\n$longText\n3\n$longText"))
    }

    @Test
    fun usesASingleChapterWithoutHeadings() {
        val chapters = splitter.splitPages(listOf("Just text.", "More text."), "Doc")

        assertEquals(listOf(ImportedChapter("Doc", "Just text.\nMore text.")), chapters)
        assertEquals(listOf("Doc"), titles(longText))
    }

    @Test
    fun blankPagesGiveNoChapters() {
        assertEquals(emptyList<String>(), titles("", "  \n "))
    }
}
