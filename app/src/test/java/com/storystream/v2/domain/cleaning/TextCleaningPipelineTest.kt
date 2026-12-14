package com.storystream.v2.domain.cleaning

import org.junit.Assert.assertEquals
import org.junit.Test

class TextCleaningPipelineTest {
    private val pipeline = TextCleaningPipeline()

    private fun only(rule: CleaningRuleId, text: String) =
        pipeline.clean(text, CleaningConfig(enabledRules = setOf(rule)))

    /** Checks what the rule does, and that nothing else does it when the rule is off. */
    private fun assertRule(rule: CleaningRuleId, input: String, expected: String) {
        assertEquals(expected, only(rule, input))
        val others = CleaningConfig(enabledRules = CleaningRuleId.entries.toSet() - rule)
        assertEquals(input, pipeline.clean(input, others))
    }

    @Test
    fun `all rules are enabled by default`() =
        assertEquals(CleaningRuleId.entries.toSet(), CleaningConfig().enabledRules)

    @Test
    fun `removes page numbers but not a leading chapter number`() {
        assertRule(CleaningRuleId.REMOVE_PAGE_NUMBERS, "7\nText.\n42\nMore.", "7\nText.\nMore.")
        assertEquals(
            "7\nText.\nMore.",
            only(CleaningRuleId.REMOVE_PAGE_NUMBERS, "7\nText.\n 42 \n- 8 -\n— 123 —\nMore."),
        )
    }

    @Test
    fun `rejoins hyphenated words`() = assertRule(
        CleaningRuleId.REMOVE_HYPHENATED_BREAKS,
        "It was compre-\nhensive.",
        "It was comprehensive.",
    )

    @Test
    fun `rejoins lines broken mid-sentence`() {
        assertRule(CleaningRuleId.REMOVE_BROKEN_LINE_BREAKS, "The cat,\nwho sat\non it.", "The cat, who sat on it.")
        assertEquals("a b c d", only(CleaningRuleId.REMOVE_BROKEN_LINE_BREAKS, "a\nb\nc\nd"))
    }

    @Test
    fun `strips repeated headers`() = assertRule(
        CleaningRuleId.REMOVE_REPEATED_HEADERS,
        "The Long Road\nOne.\nThe Long Road\nTwo.\nThe Long Road\nThree.",
        "One.\nTwo.\nThree.",
    )

    @Test
    fun `never strips repeated dialogue, exclamations or section markers`() {
        val lines = listOf(
            "\"I know\"", "'Run'", "“Again”", "‘More’", "No!", "Why?", "Ding", "Interlude", "* * *", "12",
        )
        val text = lines.flatMap { listOf(it, it, it) }.joinToString("\n")
        assertEquals(text, only(CleaningRuleId.REMOVE_REPEATED_HEADERS, text))
    }

    @Test
    fun `keeps lines repeated only twice or longer than a header`() {
        val long = "word ".repeat(17).trim()
        val text = "Twice\n$long\nTwice\n$long\n$long"
        assertEquals(text, only(CleaningRuleId.REMOVE_REPEATED_HEADERS, text))
    }

    @Test
    fun `normalizes curly quotes`() = assertRule(
        CleaningRuleId.NORMALIZE_QUOTES,
        "“Don’t ‘stop’,” „he‟ said‚‛",
        "\"Don't 'stop',\" \"he\" said''",
    )

    @Test
    fun `spaces out dashes`() = assertRule(
        CleaningRuleId.NORMALIZE_DASHES,
        "Wait—what – now——then.",
        "Wait — what — now — then.",
    )

    @Test
    fun `dash normalization keeps line breaks and dividers`() = assertEquals(
        "He said —\n\n———\n\n— Yes.",
        only(CleaningRuleId.NORMALIZE_DASHES, "He said—\n\n———\n\n—Yes."),
    )

    @Test
    fun `collapses whitespace`() = assertRule(
        CleaningRuleId.COLLAPSE_WHITESPACE,
        "One  two\t\tthree.   \nFour.",
        "One two three.\nFour.",
    )

    @Test
    fun `reduces excessive blank lines`() =
        assertRule(CleaningRuleId.REMOVE_EXCESSIVE_BLANK_LINES, "One.\n\n\n\nTwo.", "One.\n\nTwo.")

    @Test
    fun `trims lines from both ends`() {
        fun trim(start: Int, end: Int, text: String = "a.\nb.\nc.\n") =
            pipeline.clean(text, CleaningConfig(emptySet(), start, end))
        assertEquals("b.\nc.", trim(1, 0))
        assertEquals("a.\nb.", trim(0, 1))
        assertEquals("b.", trim(1, 1))
        assertEquals("", trim(2, 1))
        assertEquals("", trim(Int.MAX_VALUE, Int.MAX_VALUE))
        assertEquals("a.\nb.\nc.", trim(-5, -1))
    }

    @Test
    fun `normalizes line endings and trims the result`() =
        assertEquals("One.\nTwo.", pipeline.clean("  \r\nOne.\r\nTwo.\r  "))

    @Test
    fun `cleaning the raw text again gives the same result`() {
        val raw = "Title\n“Com-\npre” — ok\n12\nand then\nmore.\n\n\n\nEnd."
        val config = CleaningConfig(trimStartLines = 1)
        val first = pipeline.clean(raw, config)
        assertEquals("\"Compre\" — ok and then more.\n\nEnd.", first)
        assertEquals(first, pipeline.clean(raw, config))
    }
}
