package com.storystream.v2.domain.web

import com.storystream.v2.data.db.WebBookMatchCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebBookUrlMatcherTest {

    private fun book(url: String?, profile: String? = null, id: String = "1") =
        WebBookMatchCandidate(id, "Story $id", url, profile)

    private fun match(page: String, vararg books: WebBookMatchCandidate): String? =
        WebBookUrlMatcher.findMatchingBook(page, books.toList())?.id

    @Test
    fun `matches the next chapter of a series`() {
        assertEquals("1", match("https://site.com/novel/my-story/ch-2", book("https://site.com/novel/my-story/ch-1")))
    }

    @Test
    fun `matches when the chapter number is a directory of its own`() {
        val saved = book("https://www.royalroad.com/fiction/12345/slug/chapter/111/a")

        assertEquals("1", match("https://royalroad.com/fiction/12345/slug/chapter/222/b", saved))
    }

    @Test
    fun `ignores the saved page itself however it is written`() {
        val saved = book("https://www.site.com/novel/my-story/ch-1")

        assertNull(match("https://site.com/novel/my-story/ch-1", saved))
        assertNull(match("http://site.com/novel/my-story/ch-1/#comments", saved))
    }

    @Test
    fun `ignores a different host`() {
        assertNull(match("https://other.com/novel/my-story/ch-2", book("https://site.com/novel/my-story/ch-1")))
    }

    @Test
    fun `ignores an unrelated story on the same site, with or without a profile`() {
        val page = "https://site.com/novel/other-story/ch-1"
        val royal = "https://site.com/fiction/999/other/chapter/1/a"
        val savedRoyal = "https://site.com/fiction/12345/slug/chapter/111/a"

        for (profile in listOf(null, "p")) {
            assertNull(match(page, book("https://site.com/novel/my-story/ch-1", profile)))
            assertNull(match(royal, book(savedRoyal, profile)))
            assertNull(match("https://site.com/read/novel/b/ch-1", book("https://site.com/read/novel/a/ch-1", profile)))
        }
    }

    @Test
    fun `two stories directly under a generic section do not match`() {
        assertNull(match("https://site.com/novel/other-story", book("https://site.com/novel/my-story")))
    }

    @Test
    fun `ignores the story's index page`() {
        val saved = book("https://site.com/fiction/12345/slug/chapter/111/a", profile = "p")

        assertNull(match("https://site.com/fiction/12345/slug", saved))
    }

    @Test
    fun `picks the book sharing the most of the path`() {
        val broad = book("https://site.com/library/alpha/one/chapter/1/x", profile = "p", id = "broad")
        val close = book("https://site.com/library/alpha/two/chapter/1/x", profile = "p", id = "close")

        assertEquals("close", match("https://site.com/library/alpha/two/chapter/2/y", broad, close))
    }

    @Test
    fun `unusable input matches nothing`() {
        assertNull(match("about:blank", book("https://site.com/a/b")))
        assertNull(match("https://site.com/novel/my-story/ch-2", book(null), book("not a url")))
    }
}
