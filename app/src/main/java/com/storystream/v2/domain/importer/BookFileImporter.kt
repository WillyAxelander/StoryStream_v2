package com.storystream.v2.domain.importer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.storystream.v2.data.library.BookRepository
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ImportedBookResult(val bookId: String, val title: String, val chapterCount: Int)

/** Imports a file the user picked into the library. */
class BookFileImporter(
    context: Context,
    private val bookRepository: BookRepository,
    private val txtImporter: TxtImporter,
    private val epubImporter: EpubImporter,
    private val pdfImporter: PdfImporter,
) {
    private val contentResolver = context.applicationContext.contentResolver

    private enum class FileType(val extension: String, val mimeType: String) {
        EPUB("epub", "application/epub+zip"),
        PDF("pdf", "application/pdf"),
        TXT("txt", "text/plain"),
    }

    /** @throws BookImportException if the file cannot be read or is not a supported book. */
    suspend fun importFromUri(uri: Uri): ImportedBookResult = withContext(Dispatchers.IO) {
        val book = try {
            parse(uri)
        } catch (e: IOException) {
            throw BookImportException("Could not read the file.", e)
        } catch (e: SecurityException) {
            throw BookImportException("No permission to read the file.", e)
        }
        val bookId = bookRepository.importBook(book)
        ImportedBookResult(bookId, book.title, book.chapters.size)
    }

    private fun parse(uri: Uri): ImportedBook {
        val name = displayName(uri)
        val extension = name.substringAfterLast('.', "").lowercase()
        val type = FileType.entries.firstOrNull { it.extension == extension }
            ?: contentResolver.getType(uri)?.let { mime -> FileType.entries.firstOrNull { it.mimeType == mime } }
            ?: throw BookImportException("Only EPUB, PDF and TXT files can be imported.")
        val title = (if (extension == type.extension) name.substringBeforeLast('.') else name)
            .trim()
            .ifEmpty { "Untitled" }

        val stream = contentResolver.openInputStream(uri) ?: throw BookImportException("Could not open the file.")
        return stream.use { input: InputStream ->
            when (type) {
                FileType.EPUB -> epubImporter.parse(input, title)
                FileType.PDF -> pdfImporter.parse(input, title)
                FileType.TXT -> txtImporter.parse(decodeText(input.readBytes()), title)
            }
        }
    }

    private fun displayName(uri: Uri): String {
        val queried = contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        return queried ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()
    }

    /** UTF-8 or UTF-16 with a byte order mark; anything that is not valid UTF-8 is read as Windows-1252. */
    private fun decodeText(bytes: ByteArray): String {
        val hasUtf16Mark = bytes.size >= 2 &&
            ((bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) ||
                (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()))
        if (hasUtf16Mark) return String(bytes, Charsets.UTF_16)
        return try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1252"))
        }
    }
}
