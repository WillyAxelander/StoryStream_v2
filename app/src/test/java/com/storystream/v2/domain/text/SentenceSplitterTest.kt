package com.storystream.v2.domain.text

import org.junit.Assert.assertEquals
import org.junit.Test

class SentenceSplitterTest {
    private val splitter = SentenceSplitter()

    private fun assertSplit(text: String, vararg expected: String) =
        assertEquals(expected.toList(), splitter.split(text))

    @Test
    fun `splits plain prose`() = assertSplit(
        "The sun rose. Birds sang! Was it morning? Yes",
        "The sun rose.", "Birds sang!", "Was it morning?", "Yes",
    )

    @Test
    fun `keeps abbreviations together`() = assertSplit(
        "Mr. Smith met Dr. Jones in the U.S.A. last year. Bring fruit, e.g. apples.",
        "Mr. Smith met Dr. Jones in the U.S.A. last year.", "Bring fruit, e.g. apples.",
    )

    @Test
    fun `keeps decimals and initials together`() = assertSplit(
        "Pi is about 3.14 today. J. K. Rowling wrote it.",
        "Pi is about 3.14 today.", "J. K. Rowling wrote it.",
    )

    @Test
    fun `keeps closing quotes and brackets with their sentence`() {
        assertSplit("\"Hello.\" ] Then he left.", "\"Hello.\" ]", "Then he left.")
        assertSplit(
            "“Run!” (Nobody moved.) Silence.",
            "“Run!”", "(Nobody moved.)", "Silence.",
        )
    }

    @Test
    fun `treats punctuation clusters as one ending`() = assertSplit(
        "Wait... What?! No way… Fine.",
        "Wait...", "What?!", "No way…", "Fine.",
    )

    @Test
    fun `splits paragraphs so headings stay separate`() {
        assertSplit("Chapter 1\n\nThe door opened.", "Chapter 1", "The door opened.")
        assertSplit("Chapter 2\r\n \r\nIt closed.", "Chapter 2", "It closed.")
    }

    @Test
    fun `collapses line breaks and spaces inside a sentence`() =
        assertSplit("  The   door\nopened\r\nslowly.  ", "The door opened slowly.")

    @Test
    fun `keeps a dialogue tag with its quoted line`() {
        assertSplit("\"Wait!\" he whispered.", "\"Wait!\" he whispered.")
        assertSplit("“Really?” she asked. Yes.", "“Really?” she asked.", "Yes.")
        assertSplit("\"Wait!\" He ran.", "\"Wait!\"", "He ran.")
    }

    @Test
    fun `never splits after a title`() = assertSplit(
        "Dr. Harlow met Capt. Reyes and Prof. Lin.",
        "Dr. Harlow met Capt. Reyes and Prof. Lin.",
    )

    @Test
    fun `ends a sentence on other abbreviations before a capital`() {
        assertSplit(
            "She moved to the U.S.A. Tomorrow she starts work.",
            "She moved to the U.S.A.", "Tomorrow she starts work.",
        )
        assertSplit("She is in the U.S.A. today.", "She is in the U.S.A. today.")
        assertSplit("Bags, hats, etc. The rest stayed.", "Bags, hats, etc.", "The rest stayed.")
        assertSplit("We left at 5 p.m. \"Late,\" he said.", "We left at 5 p.m.", "\"Late,\" he said.")
    }

    @Test
    fun `splits on an ellipsis only before a capital`() {
        assertSplit("Wait... what happened?", "Wait... what happened?")
        assertSplit("Wait… what happened?", "Wait… what happened?")
        assertSplit("He vanished... The room fell silent.", "He vanished...", "The room fell silent.")
    }

    @Test
    fun `drops decorative dividers without joining the text around them`() {
        for (divider in listOf("***", "---", "* * *", "~~~", "———")) {
            assertSplit("He left\n$divider\nShe came.", "He left", "She came.")
        }
    }

    @Test
    fun `keeps numbers, currency and versions intact`() = assertSplit(
        "It costs $19.99 for v2.1 today. Pi is 3.14.",
        "It costs $19.99 for v2.1 today.", "Pi is 3.14.",
    )

    @Test
    fun `honours custom abbreviations`() {
        val custom = SentenceSplitter(listOf("Zorb."))
        assertEquals(listOf("Ask Zorb. Kell today."), custom.split("Ask Zorb. Kell today."))
    }

    @Test
    fun `drops blank text and unpronounceable fragments`() {
        assertSplit("")
        assertSplit(" \n\n\t ")
        assertSplit("One.\n\n* * *\n\nTwo.", "One.", "Two.")
    }
}
