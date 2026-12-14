package com.storystream.v2.domain.cleaning

import com.storystream.v2.domain.cleaning.DiffKind.ADDED
import com.storystream.v2.domain.cleaning.DiffKind.REMOVED
import com.storystream.v2.domain.cleaning.DiffKind.UNCHANGED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextDiffEngineTest {

    /** Each line as text, with removals in [-…] and additions in {+…}. */
    private fun render(before: String, after: String): List<String> =
        TextDiffEngine.diff(before, after).lines.map { line ->
            line.tokens.joinToString("") {
                when (it.kind) {
                    UNCHANGED -> it.text
                    REMOVED -> "[-${it.text}]"
                    ADDED -> "{+${it.text}}"
                }
            }
        }

    @Test
    fun `identical text has no changes`() {
        val result = TextDiffEngine.diff("One.\r\nTwo.", "One.\nTwo.")

        assertEquals(2, result.lines.size)
        assertFalse(result.lines.any { it.hasChanges })
        assertEquals(0, result.removedCount)
        assertEquals(0, result.addedCount)
        assertEquals(0, result.changedLineCount)
    }

    @Test
    fun `a removed line is one removed token`() {
        val result = TextDiffEngine.diff("One.\n12\nTwo.", "One.\nTwo.")

        assertEquals(listOf(DiffToken("12", REMOVED)), result.lines[1].tokens)
        assertEquals(3, result.lines.size)
        assertEquals(1, result.removedCount)
        assertEquals(0, result.addedCount)
        assertEquals(1, result.changedLineCount)
    }

    @Test
    fun `smart quotes change inline`() {
        assertEquals(listOf("[-“]{+\"}Hi[-”]{+\"} he said."), render("“Hi” he said.", "\"Hi\" he said."))
        val result = TextDiffEngine.diff("“Hi” he said.", "\"Hi\" he said.")
        assertEquals(2, result.removedCount)
        assertEquals(2, result.addedCount)
        assertEquals(1, result.changedLineCount)
    }

    @Test
    fun `dashes change inline`() =
        assertEquals(listOf("Wait{+ }—{+ }what"), render("Wait—what", "Wait — what"))

    @Test
    fun `a hyphenated word is rejoined inline`() = assertEquals(
        listOf("It was compre[--↵]hensive."),
        render("It was compre-\nhensive.", "It was comprehensive."),
    )

    @Test
    fun `broken lines are rejoined inline`() =
        assertEquals(listOf("The cat[-↵]{+ }sat down."), render("The cat\nsat down.", "The cat sat down."))

    @Test
    fun `a page number inside a joined line is listed after it`() = assertEquals(
        listOf("The cat[-↵]{+ }sat down.", "[-12]"),
        render("The cat\n12\nsat down.", "The cat sat down."),
    )

    @Test
    fun `an edited word is compared inline`() =
        assertEquals(listOf("The [-cat]{+dog} sat."), render("The cat sat.", "The dog sat."))

    @Test
    fun `unrelated lines are removed and added whole`() =
        assertEquals(listOf("[-Alpha beta]", "{+Gamma delta}"), render("Alpha beta", "Gamma delta"))

    @Test
    fun `trimmed lines show as removed`() = assertEquals(
        listOf("[-Title]", "[-Author]", "Story.", "[-The end]"),
        render("Title\nAuthor\nStory.\nThe end", "Story."),
    )

    @Test
    fun `handles empty inputs`() {
        assertTrue(TextDiffEngine.diff("", "").lines.isEmpty())
        assertEquals(listOf("[-One.]"), render("One.", ""))
        assertEquals(listOf("{+One.}"), render("", "One."))
    }

    @Test
    fun `aligns long texts without the full line comparison`() {
        val paragraphs = (1..600).map { "“Line number $it,” they said." }
        val before = (listOf("Header") + paragraphs).joinToString("\n\n")
        val after = paragraphs.joinToString("\n\n").replace('“', '"').replace('”', '"')

        val result = TextDiffEngine.diff(before, after)

        // The header and the blank line under it are removed; every paragraph pairs with itself.
        assertEquals(2 + 600, result.changedLineCount)
        assertEquals(1201, result.lines.size)
    }
}
