package com.storystream.v2.data.web

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** URL handling for the in-app browser and site profiles. */
object UrlHostHelper {
    private const val SEARCH_URL = "https://duckduckgo.com/"

    private val HTTP_SCHEME = Regex("^https?://", RegexOption.IGNORE_CASE)
    private val IPV4 = Regex("""((25[0-5]|2[0-4]\d|1?\d?\d)\.){3}(25[0-5]|2[0-4]\d|1?\d?\d)""")
    private val TOP_LEVEL_DOMAIN = Regex("""\.(\p{L}{2,}|xn--[a-z0-9-]+)\.?$""", RegexOption.IGNORE_CASE)
    private val HOST_WITH_PORT = Regex("""[\p{L}\d-]*\p{L}[\p{L}\d-]*:\d{1,5}""")

    /** The lowercase host of an http(s) URL without a leading "www.", or null if there is none. */
    fun extractNormalizedHost(url: String): String? =
        url.trim().toHttpUrlOrNull()?.host?.removeSuffix(".")?.removePrefix("www.")?.takeIf { it.isNotEmpty() }

    /** Resolves a link found on [baseUrl]. Null if either is unusable or the link is not http(s). */
    fun resolveRelativeUrl(baseUrl: String, href: String?): String? {
        val link = href?.trim()
        if (link.isNullOrEmpty()) return null
        return baseUrl.trim().toHttpUrlOrNull()?.resolve(link)?.toString()
    }

    /** Turns address-bar input into a URL to load: the address itself, or a web search for it. */
    fun normalizeUserInputToUrl(input: String): String {
        val text = input.trim()
        if (text.isEmpty()) return ""
        if (HTTP_SCHEME.containsMatchIn(text) && text.toHttpUrlOrNull() != null) return text
        return asBareAddress(text) ?: searchUrl(text)
    }

    /** Adds the scheme to something like "royalroad.com/fictions"; null if it is not an address. */
    private fun asBareAddress(text: String): String? {
        if (text.any { it.isWhitespace() }) return null
        val authority = text.takeWhile { it != '/' && it != '?' && it != '#' }
        // An "@" here is an email address far more often than it is URL credentials.
        if ('@' in authority) return null
        val host = "https://$text".toHttpUrlOrNull()?.host ?: return null

        val isLocal = host == "localhost" || IPV4.matches(authority.substringBefore(':')) ||
            authority.startsWith("[")
        return when {
            isLocal -> "http://$text"
            TOP_LEVEL_DOMAIN.containsMatchIn(authority.substringBefore(':')) -> "https://$text"
            // A machine name on the local network, such as "nas:8000".
            HOST_WITH_PORT.matches(authority) -> "https://$text"
            else -> null
        }
    }

    private fun searchUrl(query: String): String =
        requireNotNull(SEARCH_URL.toHttpUrlOrNull()).newBuilder()
            .addQueryParameter("q", query)
            .build()
            .let(HttpUrl::toString)
}
