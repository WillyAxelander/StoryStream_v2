package com.storystream.v2.domain.importer

import com.storystream.v2.data.db.SourceType

/** Plain text, where each line starting with `# ` begins a chapter. */
class TxtImporter {

    fun parse(content: String, fallbackTitle: String): ImportedBook {
        val text = content.removePrefix("﻿").replace("\r\n", "\n").replace('\r', '\n')
        if (text.isBlank()) throw BookImportException("The file is empty.")

        val lines = text.split('\n')
        val headings = lines.indices.filter { lines[it].startsWith(HEADING_PREFIX) }
        val chapters = if (headings.isEmpty()) {
            listOf(ImportedChapter(fallbackTitle, text.trim()))
        } else {
            val preface = ImportedChapter(FRONT_MATTER, body(lines, 0, headings.first()))
            val titled = headings.mapIndexed { i, start ->
                val title = lines[start].removePrefix(HEADING_PREFIX).trim()
                ImportedChapter(
                    title = title.ifEmpty { "Chapter ${i + 1}" },
                    rawText = body(lines, start + 1, headings.getOrElse(i + 1) { lines.size }),
                )
            }
            (listOf(preface) + titled).filter { it.rawText.isNotEmpty() }
        }
        if (chapters.isEmpty()) throw BookImportException("The file has headings but no text.")
        return ImportedBook(fallbackTitle, SourceType.TXT, chapters)
    }

    private fun body(lines: List<String>, from: Int, to: Int): String =
        lines.subList(from, to).joinToString("\n").trim()

    private companion object {
        const val HEADING_PREFIX = "# "
        const val FRONT_MATTER = "Front Matter"
    }
}
