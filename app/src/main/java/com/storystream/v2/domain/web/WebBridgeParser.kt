package com.storystream.v2.domain.web

import com.storystream.v2.data.web.UrlHostHelper
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Reads what `storystream_web.js` sends back. `evaluateJavascript` delivers a returned string as a
 * JSON string literal, so the payload arrives encoded twice; the JavaScript bridge delivers it once.
 * Both are accepted. The page can influence all of it, so nothing here assumes a well-formed value.
 */
class WebBridgeParser(private val json: Json) {

    /** Parses `extractAuto()` or `extractBySelector()`. [pageUrl] resolves the next-chapter link. */
    fun parseExtraction(raw: String?, pageUrl: String): Result<WebExtractionResult> {
        val payload = parseObject(raw)
            ?: return Result.failure(WebExtractionException("The page did not return any content"))
        val text = payload.string("text")?.trim().orEmpty()
        if (payload.boolean("ok") != true || text.isEmpty()) {
            val reason = payload.string("error") ?: "No readable text was found on this page"
            return Result.failure(WebExtractionException(reason))
        }
        return Result.success(
            WebExtractionResult(
                title = payload.string("title")?.trim().orEmpty(),
                text = text,
                // A "next" link back to the same page would loop.
                nextUrl = UrlHostHelper.resolveRelativeUrl(pageUrl, payload.string("nextUrl"))
                    ?.takeUnless { it == UrlHostHelper.resolveRelativeUrl(pageUrl, pageUrl) },
                selector = payload.string("selector")?.takeIf { it.isNotBlank() },
            ),
        )
    }

    /** Parses what `StoryStreamBridge.onElementPicked` receives. Null if it is not usable. */
    fun parsePickedElement(raw: String?, pageUrl: String? = null): PickedElementInfo? {
        val payload = parseObject(raw) ?: return null
        val mode = PickerMode.entries.firstOrNull { it.jsName == payload.string("mode") } ?: return null
        val selector = payload.string("selector")?.takeIf { it.isNotBlank() } ?: return null
        val href = payload.string("href")?.takeIf { it.isNotBlank() }
        return PickedElementInfo(
            mode = mode,
            selector = selector,
            tagName = payload.string("tagName").orEmpty(),
            previewText = payload.string("previewText").orEmpty(),
            charCount = payload.int("charCount") ?: 0,
            wordCount = payload.int("wordCount") ?: 0,
            href = if (pageUrl == null) href else UrlHostHelper.resolveRelativeUrl(pageUrl, href),
            canExpandParent = payload.boolean("canExpandParent") ?: false,
        )
    }

    /** Parses `getSelectionPayload()`. Null if the script failed. */
    fun parseSelection(raw: String?): WebSelectionPayload? {
        val payload = parseObject(raw) ?: return null
        if (payload.boolean("ok") != true) return null
        return WebSelectionPayload(
            hasSelection = payload.boolean("hasSelection") ?: false,
            selectedText = payload.string("selectedText").orEmpty(),
            fromSelectionText = payload.string("fromSelectionText").orEmpty(),
            title = payload.string("title").orEmpty(),
        )
    }

    private fun parseObject(raw: String?): JsonObject? {
        var text = raw ?: return null
        repeat(MAX_ENCODING_DEPTH) {
            val element = try {
                json.parseToJsonElement(text)
            } catch (e: SerializationException) {
                return null
            }
            when {
                element is JsonObject -> return element
                element is JsonPrimitive && element.isString -> text = element.content
                else -> return null
            }
        }
        return null
    }

    private fun JsonObject.primitive(key: String): JsonPrimitive? =
        (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }

    private fun JsonObject.string(key: String): String? = primitive(key)?.takeIf { it.isString }?.content

    private fun JsonObject.boolean(key: String): Boolean? = primitive(key)?.booleanOrNull

    private fun JsonObject.int(key: String): Int? = primitive(key)?.intOrNull

    private companion object {
        const val MAX_ENCODING_DEPTH = 3
    }
}
