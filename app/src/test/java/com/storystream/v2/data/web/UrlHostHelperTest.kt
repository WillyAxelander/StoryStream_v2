package com.storystream.v2.data.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UrlHostHelperTest {

    @Test
    fun hostIsLowercasedAndStripsWww() {
        assertEquals("royalroad.com", UrlHostHelper.extractNormalizedHost("HTTPS://WWW.RoyalRoad.COM/fiction/1"))
        assertEquals("m.example.org", UrlHostHelper.extractNormalizedHost("  http://m.example.org  "))
    }

    @Test
    fun hostLeavesOutPortAndTrailingDot() {
        assertEquals("localhost", UrlHostHelper.extractNormalizedHost("http://localhost:8080/x"))
        assertEquals("example.com", UrlHostHelper.extractNormalizedHost("https://www.example.com.:443/"))
    }

    @Test
    fun hostIsNullForNonWebAddresses() {
        listOf("", "royalroad.com", "ftp://example.com", "about:blank", "javascript:alert(1)", "http://")
            .forEach { assertNull(it, UrlHostHelper.extractNormalizedHost(it)) }
    }

    @Test
    fun resolvesRelativeLinks() {
        val base = "https://example.com/story/chapter-1?x=1"
        assertEquals("https://example.com/story/chapter-2", UrlHostHelper.resolveRelativeUrl(base, "chapter-2"))
        assertEquals("https://example.com/other", UrlHostHelper.resolveRelativeUrl(base, "/other"))
        assertEquals("https://cdn.example.net/a", UrlHostHelper.resolveRelativeUrl(base, "//cdn.example.net/a"))
        assertEquals("https://example.com/story/chapter-1?x=2", UrlHostHelper.resolveRelativeUrl(base, "?x=2"))
        assertEquals("http://another.org/", UrlHostHelper.resolveRelativeUrl(base, "http://another.org"))
    }

    @Test
    fun unusableLinksResolveToNull() {
        val base = "https://example.com/"
        assertNull(UrlHostHelper.resolveRelativeUrl(base, null))
        assertNull(UrlHostHelper.resolveRelativeUrl(base, "  "))
        assertNull(UrlHostHelper.resolveRelativeUrl(base, "javascript:void(0)"))
        assertNull(UrlHostHelper.resolveRelativeUrl(base, "mailto:a@b.com"))
        assertNull(UrlHostHelper.resolveRelativeUrl("not a url", "/next"))
    }

    @Test
    fun blankInputStaysBlank() {
        assertEquals("", UrlHostHelper.normalizeUserInputToUrl("   "))
    }

    @Test
    fun fullUrlsAreKept() {
        assertEquals("https://example.com/a?b=c", normalize(" https://example.com/a?b=c "))
        assertEquals("HTTP://Example.com", normalize("HTTP://Example.com"))
    }

    @Test
    fun bareDomainsGetHttps() {
        assertEquals("https://royalroad.com/fictions", normalize("royalroad.com/fictions"))
        assertEquals("https://www.example.co.uk", normalize("www.example.co.uk"))
        assertEquals("https://nas:8000", normalize("nas:8000"))
    }

    @Test
    fun localhostAndIpAddressesGetHttp() {
        assertEquals("http://localhost:8080", normalize("localhost:8080"))
        assertEquals("http://localhost", normalize("localhost"))
        assertEquals("http://192.168.1.20:8880/docs", normalize("192.168.1.20:8880/docs"))
        assertEquals("http://[::1]:8080", normalize("[::1]:8080"))
    }

    @Test
    fun everythingElseIsSearched() {
        assertEquals(
            "https://duckduckgo.com/?q=best%20web%20serials%20%26%20novels",
            normalize("best web serials & novels"),
        )
        assertEquals("https://duckduckgo.com/?q=dragons", normalize("dragons"))
        assertEquals("https://duckduckgo.com/?q=3.14", normalize("3.14"))
        assertEquals("https://duckduckgo.com/?q=me%40example.com", normalize("me@example.com"))
    }

    private fun normalize(input: String) = UrlHostHelper.normalizeUserInputToUrl(input)
}
