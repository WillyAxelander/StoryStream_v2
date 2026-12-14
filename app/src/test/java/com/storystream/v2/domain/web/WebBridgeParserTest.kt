package com.storystream.v2.domain.web

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebBridgeParserTest {
    private val parser = WebBridgeParser(Json { ignoreUnknownKeys = true })
    private val pageUrl = "https://example.com/story/1"

    /** What `evaluateJavascript` hands back when the script returns [json] as a string. */
    private fun doubleEncoded(json: String) = JsonPrimitive(json).toString()

    @Test
    fun unwrapsDoubleEncodedExtractionAndResolvesNextUrl() {
        val payload = """{"ok":true,"title":" Chapter 1 ","text":"One \"two\".\n\nThree.",""" +
            """"nextUrl":"/story/2","selector":"#content","error":null}"""

        val result = parser.parseExtraction(doubleEncoded(payload), pageUrl).getOrThrow()

        assertEquals("Chapter 1", result.title)
        assertEquals("One \"two\".\n\nThree.", result.text)
        assertEquals("https://example.com/story/2", result.nextUrl)
        assertEquals("#content", result.selector)
    }

    @Test
    fun acceptsSingleEncodedExtractionWithoutNextUrl() {
        val result = parser.parseExtraction("""{"ok":true,"text":"Hello.","nextUrl":null}""", pageUrl).getOrThrow()

        assertEquals("Hello.", result.text)
        assertNull(result.nextUrl)
        assertNull(result.selector)
    }

    @Test
    fun nextUrlPointingAtTheSamePageIsDropped() {
        val result = parser.parseExtraction("""{"ok":true,"text":"Hello.","nextUrl":"$pageUrl"}""", pageUrl)

        assertNull(result.getOrThrow().nextUrl)
    }

    @Test
    fun scriptErrorBecomesFailureMessage() {
        val raw = doubleEncoded("""{"ok":false,"text":"","error":"Nothing matches"}""")

        val error = parser.parseExtraction(raw, pageUrl).exceptionOrNull()

        assertTrue(error is WebExtractionException)
        assertEquals("Nothing matches", error?.message)
    }

    @Test
    fun malformedOrMissingResultsAreRejected() {
        val bad = listOf(null, "null", "", "undefined", "{", "[1]", "42", "\"not json\"", "{}", "\"null\"")
        bad.forEach { raw ->
            assertTrue("$raw", parser.parseExtraction(raw, pageUrl).isFailure)
            assertNull("$raw", parser.parsePickedElement(raw))
            assertNull("$raw", parser.parseSelection(raw))
        }
    }

    @Test
    fun wronglyTypedFieldsDoNotThrow() {
        val raw = """{"ok":"yes","text":{"a":1},"title":[],"mode":5,"hasSelection":"?"}"""

        assertTrue(parser.parseExtraction(raw, pageUrl).isFailure)
        assertNull(parser.parsePickedElement(raw))
        assertNull(parser.parseSelection(raw))
    }

    @Test
    fun parsesPickedElement() {
        val raw = """{"mode":"content","selector":"div.chapter","tagName":"div","previewText":"It began",""" +
            """"charCount":120,"wordCount":22,"href":null,"canExpandParent":true}"""

        val info = parser.parsePickedElement(raw, pageUrl)

        assertEquals(
            PickedElementInfo(PickerMode.CONTENT, "div.chapter", "div", "It began", 120, 22, null, true),
            info,
        )
    }

    @Test
    fun parsesPickedNextLinkAndResolvesHref() {
        val raw = """{"mode":"nextLink","selector":"a.next","tagName":"a","href":"2"}"""

        val info = parser.parsePickedElement(raw, pageUrl)

        assertEquals(PickerMode.NEXT_LINK, info?.mode)
        assertEquals("https://example.com/story/2", info?.href)
    }

    @Test
    fun pickedElementNeedsKnownModeAndSelector() {
        assertNull(parser.parsePickedElement("""{"mode":"other","selector":"div"}"""))
        assertNull(parser.parsePickedElement("""{"mode":"content","selector":" "}"""))
    }

    @Test
    fun parsesSelectionPayload() {
        val raw = doubleEncoded(
            """{"ok":true,"hasSelection":true,"selectedText":"the door","fromSelectionText":"the door opened.",""" +
                """"title":"Chapter 3"}""",
        )

        assertEquals(
            WebSelectionPayload(true, "the door", "the door opened.", "Chapter 3"),
            parser.parseSelection(raw),
        )
    }

    @Test
    fun parsesEmptySelection() {
        val raw = """{"ok":true,"hasSelection":false,"selectedText":"","fromSelectionText":"","title":"T"}"""

        assertEquals(WebSelectionPayload(false, "", "", "T"), parser.parseSelection(raw))
    }
}
