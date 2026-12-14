package com.storystream.v2.domain.cleaning

/** A find-and-replace substitution. A null [bookId] applies it to every book. */
data class PronunciationRule(
    /** Empty until the rule is first saved. */
    val id: String = "",
    val bookId: String? = null,
    val pattern: String,
    /** Empty removes the matched text. */
    val replacement: String = "",
    val isRegex: Boolean = false,
    val ignoreCase: Boolean = true,
    /** Only for plain-text rules; a regex says where its own words end. */
    val wholeWord: Boolean = true,
    val isEnabled: Boolean = true,
    val createdAt: Long = 0L,
)
