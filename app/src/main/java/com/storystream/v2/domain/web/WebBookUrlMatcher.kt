package com.storystream.v2.domain.web

import com.storystream.v2.data.db.WebBookMatchCandidate
import com.storystream.v2.data.web.UrlHostHelper
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Recognizes a page as a further chapter of a web book in the library, from the URLs alone. */
object WebBookUrlMatcher {

    /** Path segments that name a section of a site rather than a story. */
    private val GENERIC_SEGMENTS = setOf(
        "novel", "novels", "story", "stories", "book", "books", "read", "reader", "chapter", "chapters",
        "fiction", "fictions", "series", "title", "titles", "work", "works", "webnovel", "webnovels",
        "lightnovel", "light-novel", "manga", "content", "posts", "post", "blog", "category", "tag", "en",
    )

    /** Single letters, one- or two-digit numbers and years say nothing about which story it is. */
    private val GENERIC_PATTERN = Regex("""\p{L}|\d{1,2}|(19|20)\d\d""")

    private val CHAPTER_PATTERN = Regex(
        """\d+|(chapter|chap|ch|volume|vol|book|part|episode|ep|arc)[-_ ]?\d+.*""",
        RegexOption.IGNORE_CASE,
    )

    /** Null if no book matches, or if the page is already the last one saved to a book. */
    fun findMatchingBook(pageUrl: String, webBooks: List<WebBookMatchCandidate>): WebBookMatchCandidate? {
        val page = pageUrl.trim().toHttpUrlOrNull() ?: return null
        val host = UrlHostHelper.extractNormalizedHost(pageUrl) ?: return null
        val pagePath = segments(page)

        var best: WebBookMatchCandidate? = null
        var bestShared = 0
        for (book in webBooks) {
            val sourceUrl = book.lastSourceUrl ?: continue
            val saved = sourceUrl.trim().toHttpUrlOrNull() ?: continue
            if (UrlHostHelper.extractNormalizedHost(sourceUrl) != host) continue
            val savedPath = segments(saved)
            if (savedPath == pagePath && saved.query == page.query) return null

            val shared = pagePath.zip(savedPath).takeWhile { (a, b) -> a == b }.size
            if (shared > bestShared && isSameSeries(pagePath, savedPath, shared, book.siteProfileId != null)) {
                best = book
                bestShared = shared
            }
        }
        return best
    }

    private fun isSameSeries(page: List<String>, saved: List<String>, shared: Int, hasProfile: Boolean): Boolean {
        // A page above the saved one is the story's index, not a chapter.
        if (shared == page.size && page.size < saved.size) return false
        if (page.take(shared).all(::isGeneric)) return false
        // A saved site profile is evidence enough that this is a site with stories on it.
        if (hasProfile) return true

        val siblings = page.size == saved.size && shared >= page.size - 1
        // e.g. /fiction/1/slug/chapter/111/a and .../chapter/222/b
        val laterChapter = shared >= 2 && shared < page.size && shared < saved.size &&
            CHAPTER_PATTERN.matches(page[shared]) && CHAPTER_PATTERN.matches(saved[shared])
        return siblings || laterChapter
    }

    private fun segments(url: HttpUrl): List<String> = url.pathSegments.filter { it.isNotEmpty() }

    private fun isGeneric(segment: String): Boolean =
        segment.lowercase() in GENERIC_SEGMENTS || GENERIC_PATTERN.matches(segment)
}
