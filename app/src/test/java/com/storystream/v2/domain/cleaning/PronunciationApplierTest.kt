package com.storystream.v2.domain.cleaning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PronunciationApplierTest {

    private fun apply(text: String, vararg rules: PronunciationRule) =
        PronunciationApplier.apply(text, rules.toList())

    @Test
    fun `whole word replacement leaves longer words alone`() {
        val rule = PronunciationRule(pattern = "HP", replacement = "hit points")

        assertEquals("10 hit points at 60 MPH, HPs intact", apply("10 HP at 60 MPH, HPs intact", rule))
    }

    @Test
    fun `without whole word a match inside a word is replaced`() {
        val rule = PronunciationRule(pattern = "PH", replacement = "f", wholeWord = false)

        assertEquals("Mf", apply("MPH", rule))
    }

    @Test
    fun `non-ASCII letters count as part of a word`() {
        val rule = PronunciationRule(pattern = "Ren", replacement = "Wren")

        assertEquals("René met Wren.", apply("René met Ren.", rule))
    }

    @Test
    fun `matching ignores case unless told not to`() {
        val loose = PronunciationRule(pattern = "hp", replacement = "health")
        val exact = loose.copy(ignoreCase = false)

        assertEquals("health health", apply("HP hp", loose))
        assertEquals("HP health", apply("HP hp", exact))
    }

    @Test
    fun `metacharacters in a plain pattern are literal`() {
        val rule = PronunciationRule(pattern = "a.c", replacement = "x")

        assertEquals("abc x", apply("abc a.c", rule))
    }

    @Test
    fun `stripping a tag tidies the spaces it leaves`() {
        val rule = PronunciationRule(pattern = "[System]")

        assertEquals(
            "You gained a level.\nThe alert rang.\nDone",
            apply("[System] You gained a level.\nThe [System] alert rang.\nDone [System]", rule),
        )
    }

    @Test
    fun `adjacent removals leave a single space`() {
        val rule = PronunciationRule(pattern = "[x]")

        assertEquals("a b", apply("a [x] [x] b", rule))
    }

    @Test
    fun `stripping keeps line breaks and spacing away from the match`() {
        val rule = PronunciationRule(pattern = "[x]")

        assertEquals("one  two\n\n\nthree\n\nfour", apply("one  two\n\n[x]\nthree [x]\n\nfour", rule))
    }

    @Test
    fun `regex rules substitute groups and match line by line`() {
        val swap = PronunciationRule(pattern = """Lv\.(\d+)""", replacement = "level $1", isRegex = true)
        val strip = PronunciationRule(pattern = "^System:.*$", isRegex = true)

        assertEquals("level 12", apply("Lv.12", swap))
        assertEquals("Hello\n\nBye", apply("Hello\nSystem: ping\nBye", strip))
    }

    @Test
    fun `a dollar sign in a plain replacement is literal`() {
        val rule = PronunciationRule(pattern = "cash", replacement = """$5 \ $""")

        assertEquals("""$5 \ $""", apply("cash", rule))
    }

    @Test
    fun `rules that cannot run are skipped and the rest still apply`() {
        val badPattern = PronunciationRule(pattern = "([", replacement = "x", isRegex = true)
        val missingGroup = PronunciationRule(pattern = "a", replacement = "$3", isRegex = true)
        val good = PronunciationRule(pattern = "a", replacement = "b")

        assertEquals("b", apply("a", badPattern, missingGroup, good))
    }

    @Test
    fun `disabled and blank rules are skipped`() {
        val disabled = PronunciationRule(pattern = "a", replacement = "b", isEnabled = false)
        val blank = PronunciationRule(pattern = " ", replacement = "_")

        assertEquals("a c", apply("a c", disabled, blank))
    }

    @Test
    fun `rules apply in order`() {
        val first = PronunciationRule(pattern = "a", replacement = "b")
        val second = PronunciationRule(pattern = "b", replacement = "c")

        assertEquals("c", apply("a", first, second))
    }

    @Test
    fun `regex errors are reported before anything matches`() {
        assertNotNull(PronunciationApplier.regexError("([", ""))
        assertNotNull(PronunciationApplier.regexError("a", "$1"))
        assertNotNull(PronunciationApplier.regexError("a", "cost $"))
        assertNotNull(PronunciationApplier.regexError("a", "\\"))
        assertNull(PronunciationApplier.regexError("(a)", "$1 \\$"))
    }

    @Test
    fun `the cleaning pipeline applies rules after its own`() {
        val config = CleaningConfig(
            pronunciationRules = listOf(
                // Only matches once the curly quotes have been straightened.
                PronunciationRule(pattern = "\"HP\"", replacement = "\"health\""),
                PronunciationRule(pattern = "[System]"),
            ),
        )

        assertEquals("\"health\" is low.", TextCleaningPipeline().clean("“HP” is low. [System]", config))
    }
}
