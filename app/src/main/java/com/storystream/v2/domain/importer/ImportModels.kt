package com.storystream.v2.domain.importer

import com.storystream.v2.data.db.SourceType

data class ImportedChapter(val title: String, val rawText: String)

data class ImportedBook(val title: String, val sourceType: SourceType, val chapters: List<ImportedChapter>)

/** The message is meant to be shown to the user. */
class BookImportException(message: String, cause: Throwable? = null) : Exception(message, cause)
