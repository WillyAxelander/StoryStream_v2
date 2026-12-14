package com.storystream.v2.domain.importer

import com.storystream.v2.data.db.SourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TxtImporterTest {

    private val importer = TxtImporter()

    @Test
    fun splitsOnHashHeadings() {
        val book = importer.parse("# One\r\nFirst body.\r\n\r\n# Two\r\nSecond body.", "My Book")

        assertEquals("My Book", book.title)
        assertEquals(SourceType.TXT, book.sourceType)
        assertEquals(
            listOf(ImportedChapter("One", "First body."), ImportedChapter("Two", "Second body.")),
            book.chapters,
        )
    }

    @Test
    fun keepsPrefaceAsFrontMatterAndDropsEmptyChapters() {
        val book = importer.parse("A preface.\n# Empty\n\n# Real\nText with # inside.", "Book")

        assertEquals(listOf("Front Matter", "Real"), book.chapters.map { it.title })
        assertEquals("A preface.", book.chapters.first().rawText)
        assertEquals("Text with # inside.", book.chapters.last().rawText)
    }

    @Test
    fun fallsBackToASingleChapter() {
        val book = importer.parse("﻿Just some text.\n#not a heading", "Notes")

        assertEquals(listOf(ImportedChapter("Notes", "Just some text.\n#not a heading")), book.chapters)
    }

    @Test
    fun rejectsBlankInput() {
        assertThrows(BookImportException::class.java) { importer.parse("  \n\n ", "Blank") }
        assertThrows(BookImportException::class.java) { importer.parse("# Only\n# Headings", "Blank") }
    }
}
