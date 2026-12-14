package com.storystream.v2.data.settings

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Turns a typed server address into the base URL form that gets saved and requested. */
object UrlNormalizer {
    private const val SCHEME_SEPARATOR = "://"

    fun normalize(input: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return ""

        // Another scheme (ftp://, a typo like htp://) is kept so that validation rejects it,
        // instead of being buried behind a second "http://".
        val hasScheme = SCHEME_SEPARATOR in trimmed
        val scheme = if (hasScheme) trimmed.substringBefore(SCHEME_SEPARATOR).lowercase() else "http"
        val address = if (hasScheme) trimmed.substringAfter(SCHEME_SEPARATOR) else trimmed
        return scheme + SCHEME_SEPARATOR + address.trimEnd('/')
    }

    fun isValidHttpUrl(url: String): Boolean = url.toHttpUrlOrNull() != null
}
