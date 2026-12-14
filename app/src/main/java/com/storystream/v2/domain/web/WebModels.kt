package com.storystream.v2.domain.web

/** Text pulled out of a page. [selector] identifies the container it came from. */
data class WebExtractionResult(
    val title: String,
    val text: String,
    val nextUrl: String?,
    val selector: String?,
)

/** What the in-page picker is choosing; [jsName] is the argument to `startPicker`. */
enum class PickerMode(val jsName: String) {
    CONTENT("content"),
    NEXT_LINK("nextLink"),
}

/** The element the user tapped in picker mode. */
data class PickedElementInfo(
    val mode: PickerMode,
    val selector: String,
    val tagName: String,
    val previewText: String,
    val charCount: Int,
    val wordCount: Int,
    /** Null if the element is not a link. */
    val href: String?,
    val canExpandParent: Boolean,
)

/** The page's highlighted text, and the text from there to the end ("Read from here"). */
data class WebSelectionPayload(
    val hasSelection: Boolean,
    val selectedText: String,
    val fromSelectionText: String,
    val title: String,
)

/** The page script could not extract text; the message says why. */
class WebExtractionException(message: String) : Exception(message)
