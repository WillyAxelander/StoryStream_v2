package com.storystream.v2.domain.importer

import com.storystream.v2.data.db.SourceType
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EpubImporterTest {

    private val importer = EpubImporter()

    private fun zip(files: Map<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            files.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun page(body: String, title: String = "Page") =
        """<?xml version="1.0" encoding="utf-8"?>
        <html xmlns="http://www.w3.org/1999/xhtml"><head><title>$title</title>
        <style>p { color: red; }</style></head><body>$body</body></html>"""

    private val container =
        """<?xml version="1.0"?><container><rootfiles>
        <rootfile full-path="OEBPS/content.opf"/></rootfiles></container>"""

    private fun opf(title: String, manifest: String, spine: String) =
        """<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf">
        <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">$title</metadata>
        <manifest>$manifest</manifest><spine toc="ncx">$spine</spine></package>"""

    private fun item(id: String, href: String, extra: String = "") =
        """<item id="$id" href="$href" media-type="application/xhtml+xml" $extra/>"""

    private fun navPoint(label: String, source: String) =
        """<navPoint><navLabel><text>$label</text></navLabel><content src="$source"/></navPoint>"""

    private fun parse(bytes: ByteArray) = importer.parse(bytes.inputStream(), "file name")

    @Test
    fun readsSpineWithNcxTitlesAndMergesUntitledContinuations() {
        val epub = zip(
            mapOf(
                "mimetype" to "application/epub+zip",
                "META-INF/container.xml" to container,
                "OEBPS/content.opf" to opf(
                    title = "<dc:title>The Real Title</dc:title>",
                    manifest = item("nav", "nav.xhtml", """properties="nav"""") +
                        item("c1", "text/ch%201.xhtml") +
                        item("c1b", "text/ch1_split.xhtml") +
                        item("note", "text/note.xhtml") +
                        item("c2", "text/ch2.xhtml") +
                        """<item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>""",
                    spine = """<itemref idref="nav"/><itemref idref="c1"/><itemref idref="c1b"/>
                        <itemref idref="note" linear="no"/><itemref idref="c2"/>""",
                ),
                "OEBPS/toc.ncx" to """<?xml version="1.0"?><ncx><navMap>
                    ${navPoint("Chapter One", "text/ch%201.xhtml#start")}
                    ${navPoint("Chapter Two", "text/ch2.xhtml")}
                    </navMap></ncx>""",
                "OEBPS/nav.xhtml" to page("""<nav><a href="text/ch2.xhtml">Chapter Two</a></nav>"""),
                "OEBPS/text/ch 1.xhtml" to page("<h1>Chapter One</h1>"),
                "OEBPS/text/ch1_split.xhtml" to page(
                    "<p>It was a <em>dark</em>\n night &amp; cold.</p><div>Second<br/>line.</div>",
                ),
                "OEBPS/text/note.xhtml" to page("<p>Footnote.</p>"),
                "OEBPS/text/ch2.xhtml" to page("<h2>Chapter Two</h2><p>The end.</p>"),
            ),
        )

        val book = parse(epub)

        assertEquals("The Real Title", book.title)
        assertEquals(SourceType.EPUB, book.sourceType)
        assertEquals(
            listOf(
                ImportedChapter("Chapter One", "It was a dark night & cold.\n\nSecond\nline."),
                ImportedChapter("Chapter Two", "The end."),
            ),
            book.chapters,
        )
    }

    @Test
    fun readsTitlesFromTheNavDocumentAndFallsBackToTheFileTitle() {
        val epub = zip(
            mapOf(
                "META-INF/container.xml" to container,
                "OEBPS/content.opf" to opf(
                    title = "",
                    manifest = item("nav", "toc/nav.xhtml", """properties="nav"""") +
                        item("front", "front.xhtml") +
                        item("c1", "c1.xhtml"),
                    spine = """<itemref idref="front"/><itemref idref="c1"/>""",
                ),
                "OEBPS/toc/nav.xhtml" to page(
                    """<nav epub:type="landmarks"><a href="../c1.xhtml">Start of Content</a></nav>
                    <nav epub:type="toc"><a href="../c1.xhtml">Arrival</a></nav>""",
                ),
                "OEBPS/front.xhtml" to page("<p>Dedication.</p>", title = "Dedication Page"),
                "OEBPS/c1.xhtml" to page("<p>Arrival was late.</p>"),
            ),
        )

        val book = parse(epub)

        assertEquals("file name", book.title)
        assertEquals(
            listOf(
                ImportedChapter("Dedication Page", "Dedication."),
                ImportedChapter("Arrival", "Arrival was late."),
            ),
            book.chapters,
        )
    }

    @Test
    fun rejectsCorruptAndEmptyFiles() {
        assertThrows(BookImportException::class.java) { parse("not a zip".toByteArray()) }
        assertThrows(BookImportException::class.java) {
            parse(zip(mapOf("META-INF/container.xml" to container)))
        }
        assertThrows(BookImportException::class.java) {
            parse(
                zip(
                    mapOf(
                        "META-INF/container.xml" to container,
                        "OEBPS/content.opf" to opf("", item("c1", "c1.xhtml"), """<itemref idref="c1"/>"""),
                        "OEBPS/c1.xhtml" to page(""),
                    ),
                ),
            )
        }
    }
}
