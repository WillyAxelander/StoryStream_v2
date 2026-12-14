package com.storystream.v2.domain.importer

import android.content.Context
import com.storystream.v2.data.db.SourceType
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.IOException
import java.io.InputStream

class PdfImporter(context: Context) {
    private val appContext = context.applicationContext
    private val splitter = PdfChapterSplitter()

    private val pdfBox by lazy { PDFBoxResourceLoader.init(appContext) }

    fun parse(inputStream: InputStream, fallbackTitle: String): ImportedBook {
        val chapters = splitter.splitPages(extractPages(inputStream), fallbackTitle)
        if (chapters.isEmpty()) {
            throw BookImportException("The PDF has no extractable text. It may be a scan.")
        }
        return ImportedBook(fallbackTitle, SourceType.PDF, chapters)
    }

    private fun extractPages(inputStream: InputStream): List<String> =
        try {
            pdfBox
            PDDocument.load(inputStream).use { document ->
                val stripper = PDFTextStripper()
                (1..document.numberOfPages).map { page ->
                    stripper.startPage = page
                    stripper.endPage = page
                    stripper.getText(document)
                }
            }
        } catch (e: IOException) {
            throw BookImportException("Could not read the PDF. It may be damaged or password protected.", e)
        } catch (e: RuntimeException) {
            throw BookImportException("Could not read the PDF. It may be damaged.", e)
        }
}
