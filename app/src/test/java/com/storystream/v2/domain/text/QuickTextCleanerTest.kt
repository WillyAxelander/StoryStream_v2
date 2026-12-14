package com.storystream.v2.domain.text

import org.junit.Assert.assertEquals
import org.junit.Test

class QuickTextCleanerTest {
    private fun assertCleans(expected: String, raw: String) = assertEquals(expected, QuickTextCleaner.clean(raw))

    @Test
    fun `normalizes smart quotes and unicode spaces`() {
        assertCleans("\"It's 'here',\" she said.", "“It’s ‘here’,” she said.")
    }

    @Test
    fun `collapses runs of spaces and tabs and trims lines`() {
        assertCleans("One two three", "  One \t  two  three\t ")
    }

    @Test
    fun `rejoins hyphenated line breaks`() {
        assertCleans("A wonderful day", "A wonder-\nful day")
    }

    @Test
    fun `keeps the hyphen before a capital and leaves dashes alone`() {
        assertCleans("Jean-Paul waited - and waited", "Jean-\nPaul waited -\nand waited")
    }

    @Test
    fun `unwraps soft-wrapped lines with any line ending`() {
        assertCleans("The quick brown fox jumps.", "The quick\r\nbrown fox\rjumps.")
    }

    @Test
    fun `preserves paragraph breaks`() {
        assertCleans("First paragraph.\n\nSecond paragraph.", "First\nparagraph.\n\nSecond\nparagraph.")
    }

    @Test
    fun `collapses several blank lines into one`() {
        assertCleans("One.\n\nTwo.", "\n\nOne.\n\n \n\n\t\nTwo.\n\n\n")
    }

    @Test
    fun `blank input becomes empty`() {
        assertCleans("", " \n\t\r\n ")
    }
}
