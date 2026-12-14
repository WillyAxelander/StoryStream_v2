package com.storystream.v2.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class WebBrowserRulesTest {

    @Test
    fun `displayTitle prefers extracted title then page title then host`() {
        assertEquals(
            "Chapter 12",
            WebBrowserRules.displayTitle("Chapter 12", "Site Title", "https://example.com/ch12"),
        )
        assertEquals(
            "Site Title",
            WebBrowserRules.displayTitle("   ", "Site Title", "https://example.com/ch12"),
        )
        assertEquals(
            "example.com",
            WebBrowserRules.displayTitle("", "", "https://www.example.com/ch12"),
        )
        assertEquals(
            "Web Page",
            WebBrowserRules.displayTitle("", "", ""),
        )
    }

    @Test
    fun `buildExtractBySelectorJs passes null when next selector absent`() {
        assertEquals(
            "window.__storystream && window.__storystream.extractBySelector(\"#content\", null)",
            WebBrowserRules.buildExtractBySelectorJs("\"#content\"", null),
        )
        assertEquals(
            "window.__storystream && window.__storystream.extractBySelector(\"#content\", \"a.next\")",
            WebBrowserRules.buildExtractBySelectorJs("\"#content\"", "\"a.next\""),
        )
    }

    @Test
    fun `buildHighlightJs wraps encoded sentence literal`() {
        assertEquals(
            "window.__storystream && window.__storystream.highlightSentence(\"Hello world.\")",
            WebBrowserRules.buildHighlightJs("\"Hello world.\""),
        )
    }
}
