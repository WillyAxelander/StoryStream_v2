package com.storystream.v2.ui.screens

import com.storystream.v2.data.library.CleanBookResult
import com.storystream.v2.domain.cleaning.CleaningConfig
import com.storystream.v2.domain.cleaning.CleaningRuleId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CleaningStudioRulesTest {

    @Test
    fun `toggling a rule twice restores it`() {
        val off = CleaningConfig().toggleRule(CleaningRuleId.NORMALIZE_QUOTES)

        assertFalse(CleaningRuleId.NORMALIZE_QUOTES in off.enabledRules)
        assertTrue(CleaningRuleId.NORMALIZE_QUOTES in off.toggleRule(CleaningRuleId.NORMALIZE_QUOTES).enabledRules)
    }

    @Test
    fun `trim counts never go below zero`() {
        val config = CleaningConfig().adjustTrimStart(-1).adjustTrimEnd(2).adjustTrimEnd(-5)

        assertEquals(0, config.trimStartLines)
        assertEquals(0, config.trimEndLines)
        assertEquals(1, config.adjustTrimStart(1).trimStartLines)
    }

    @Test
    fun `resetting the rules keeps the trimming`() {
        val reset = CleaningConfig(enabledRules = emptySet(), trimStartLines = 2).withDefaultRules()

        assertEquals(CleaningConfig().enabledRules, reset.enabledRules)
        assertEquals(2, reset.trimStartLines)
    }

    @Test
    fun `reports what applying did`() {
        assertEquals("Cleaned 14 chapters (2 manual edits kept)", applyResultMessage(CleanBookResult(14, 2)))
        assertEquals("Cleaned 1 chapter (1 manual edit kept)", applyResultMessage(CleanBookResult(1, 1)))
        assertEquals("Cleaned 3 chapters", applyResultMessage(CleanBookResult(3, 0)))
    }

    @Test
    fun `reports removed empty chapters`() {
        assertEquals("No empty chapters found", removedEmptyMessage(0))
        assertEquals("Removed 1 empty chapter", removedEmptyMessage(1))
        assertEquals("Removed 4 empty chapters", removedEmptyMessage(4))
    }

    @Test
    fun `summarizes a diff and labels a chapter`() {
        assertEquals("1 line changed · 12 sentences", diffSummary(1, 12))
        assertEquals("0 lines changed · 1 sentence", diffSummary(0, 1))
        assertEquals("Ch. 1 · Prologue", chapterLabel(0, "Prologue"))
    }
}
