package com.storystream.v2.domain.importer

import com.storystream.v2.data.db.SourceType
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URLDecoder
import java.util.zip.ZipInputStream
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import org.jsoup.select.NodeTraversor
import org.jsoup.select.NodeVisitor

/**
 * EPUB, read in spine order. The table of contents only supplies titles: a spine item it does not
 * name is appended to the chapter before it, as in Calibre exports where the TOC points at small
 * heading-only files and the text lives in the files that follow.
 */
class EpubImporter {

    fun parse(inputStream: InputStream, fallbackTitle: String): ImportedBook =
        try {
            parseArchive(readEntries(inputStream), fallbackTitle)
        } catch (e: BookImportException) {
            throw e
        } catch (e: IOException) {
            throw BookImportException("Could not read the EPUB file.", e)
        } catch (e: RuntimeException) {
            throw BookImportException("The EPUB file is damaged.", e)
        }

    private class ManifestItem(val path: String, val mediaType: String, val properties: List<String>) {
        val isNav get() = "nav" in properties
    }

    private class Draft(val title: String) {
        val parts = mutableListOf<String>()
    }

    private fun parseArchive(entries: Map<String, ByteArray>, fallbackTitle: String): ImportedBook {
        val container = parseXml(entries, CONTAINER_PATH)
            ?: throw BookImportException("This is not a valid EPUB file.")
        val opfPath = container.named("rootfile").firstOrNull()?.attr("full-path").orEmpty()
        val opf = parseXml(entries, opfPath) ?: throw BookImportException("The EPUB has no package document.")

        val manifest = opf.named("item").associate { item ->
            item.attr("id") to ManifestItem(
                path = resolve(opfPath, item.attr("href")),
                mediaType = item.attr("media-type"),
                properties = item.attr("properties").split(WHITESPACE),
            )
        }
        val tocTitles = tocTitles(entries, opf, manifest)

        val drafts = mutableListOf<Draft>()
        for (itemRef in opf.named("itemref")) {
            if (itemRef.attr("linear").equals("no", ignoreCase = true)) continue
            val item = manifest[itemRef.attr("idref")] ?: continue
            if (item.isNav) continue
            val bytes = entries[item.path] ?: continue

            val document = parseHtml(bytes)
            val text = plainText(document.body())
            val tocTitle = tocTitles[item.path]
            when {
                tocTitle != null -> drafts += Draft(tocTitle).apply { parts += text }
                drafts.isNotEmpty() -> drafts.last().parts += text
                text.isNotEmpty() -> {
                    val title = document.title().trim().ifEmpty { "Section 1" }
                    drafts += Draft(title).apply { parts += text }
                }
            }
        }

        val chapters = drafts.mapNotNull { draft ->
            val body = draft.parts.filter { it.isNotEmpty() }.joinToString("\n\n")
            val text = removeLeadingTitle(body, draft.title)
            if (text.isEmpty()) null else ImportedChapter(draft.title, text)
        }
        if (chapters.isEmpty()) throw BookImportException("No text was found in the EPUB.")

        val bookTitle = opf.named("title").firstOrNull()?.text()?.trim().orEmpty()
        return ImportedBook(bookTitle.ifEmpty { fallbackTitle }, SourceType.EPUB, chapters)
    }

    /** Content file path to the first title naming it. The EPUB3 nav document wins over the NCX. */
    private fun tocTitles(
        entries: Map<String, ByteArray>,
        opf: Document,
        manifest: Map<String, ManifestItem>,
    ): Map<String, String> {
        val titles = mutableMapOf<String, String>()

        fun add(tocPath: String, href: String, label: String) {
            val title = label.replace(WHITESPACE, " ").trim()
            if (href.isNotEmpty() && title.isNotEmpty()) titles.putIfAbsent(resolve(tocPath, href), title)
        }

        manifest.values.firstOrNull { it.isNav }?.let { nav ->
            val bytes = entries[nav.path] ?: return@let
            val navs = parseHtml(bytes).select("nav")
            // Other nav elements list pages and landmarks, not chapters.
            val toc = navs.firstOrNull { "toc" in it.attr("epub:type").split(WHITESPACE) } ?: navs.firstOrNull()
            toc?.select("a[href]")?.forEach { add(nav.path, it.attr("href"), it.text()) }
        }

        val ncxId = opf.named("spine").firstOrNull()?.attr("toc").orEmpty()
        val ncxPath = manifest[ncxId]?.path
            ?: manifest.values.firstOrNull { it.mediaType == NCX_MEDIA_TYPE }?.path
            ?: entries.keys.firstOrNull { it.endsWith("toc.ncx") }
        if (ncxPath != null) {
            parseXml(entries, ncxPath)?.named("navPoint")?.forEach { point ->
                val label = point.children().firstOrNull { it.localName == "navLabel" }?.text().orEmpty()
                val source = point.children().firstOrNull { it.localName == "content" }?.attr("src").orEmpty()
                add(ncxPath, source, label)
            }
        }
        return titles
    }

    /** Keeps the text of markup, stylesheets and the like; pictures, fonts and media are not needed. */
    private fun readEntries(inputStream: InputStream): Map<String, ByteArray> {
        val entries = mutableMapOf<String, ByteArray>()
        var total = 0L
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        ZipInputStream(inputStream).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || entry.name.substringAfterLast('.').lowercase() in SKIPPED_EXTENSIONS) continue
                val bytes = ByteArrayOutputStream()
                while (true) {
                    val read = zip.read(buffer)
                    if (read < 0) break
                    total += read
                    // Guards against zip bombs.
                    if (total > MAX_UNPACKED_BYTES) throw BookImportException("The EPUB is too large to import.")
                    bytes.write(buffer, 0, read)
                }
                entries[entry.name] = bytes.toByteArray()
            }
        }
        return entries
    }

    private fun parseXml(entries: Map<String, ByteArray>, path: String): Document? =
        entries[path]?.let { Jsoup.parse(it.inputStream(), null, "", Parser.xmlParser()) }

    private fun parseHtml(bytes: ByteArray): Document = Jsoup.parse(bytes.inputStream(), null, "")

    /** Elements with this name, whatever namespace prefix the file uses. */
    private fun Document.named(name: String): List<Element> = allElements.filter { it.localName == name }

    private val Element.localName: String get() = tagName().substringAfter(':')

    /** Turns an href found in the file at [basePath] into a ZIP entry name. */
    private fun resolve(basePath: String, href: String): String {
        // URLDecoder is meant for forms, where "+" is a space. In a path it is a plus.
        val path = URLDecoder.decode(href.substringBefore('#').replace("+", "%2B"), "UTF-8")
        if (path.isEmpty()) return basePath
        val segments = basePath.split('/').dropLast(1).toMutableList()
        for (segment in path.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> segments.removeLastOrNull()
                else -> segments += segment
            }
        }
        return segments.joinToString("/")
    }

    /** Text with a blank line between blocks, so headings and paragraphs stay apart. */
    private fun plainText(body: Element): String {
        val out = StringBuilder()
        NodeTraversor.traverse(
            object : NodeVisitor {
                override fun head(node: Node, depth: Int) {
                    when {
                        node is TextNode -> out.append(node.wholeText.replace(WHITESPACE, " "))
                        node !is Element -> Unit
                        node.normalName() == "br" -> out.append('\n')
                        node.normalName() in BLOCK_TAGS -> out.append("\n\n")
                        node.normalName() in CELL_TAGS -> out.append(' ')
                    }
                }

                override fun tail(node: Node, depth: Int) {
                    if (node is Element && node.normalName() in BLOCK_TAGS) out.append("\n\n")
                }
            },
            body,
        )
        return out.toString()
            .split('\n')
            .joinToString("\n") { it.replace(SPACES, " ").trim() }
            .replace(EXTRA_BLANK_LINES, "\n\n")
            .trim()
    }

    /** Drops a first line that only repeats the chapter title. */
    private fun removeLeadingTitle(text: String, title: String): String {
        val firstLine = text.substringBefore('\n')
        return if (firstLine.equals(title, ignoreCase = true)) text.substringAfter('\n', "").trim() else text
    }

    private companion object {
        const val CONTAINER_PATH = "META-INF/container.xml"
        const val NCX_MEDIA_TYPE = "application/x-dtbncx+xml"
        const val MAX_UNPACKED_BYTES = 100L * 1024 * 1024

        val SKIPPED_EXTENSIONS = setOf(
            "jpg", "jpeg", "png", "gif", "webp", "svg", "ttf", "otf", "woff", "woff2",
            "mp3", "mp4", "m4a", "ogg", "wav", "css", "js",
        )
        val BLOCK_TAGS = setOf(
            "p", "div", "h1", "h2", "h3", "h4", "h5", "h6", "li", "ul", "ol", "dl", "dt", "dd",
            "blockquote", "section", "article", "aside", "header", "footer", "figure", "figcaption",
            "table", "tr", "pre", "hr",
        )
        val CELL_TAGS = setOf("td", "th")

        /** Includes the non-breaking space, which `\s` leaves out. */
        val WHITESPACE = Regex("[\\s ]+")
        val SPACES = Regex(" {2,}")
        val EXTRA_BLANK_LINES = Regex("\n{3,}")
    }
}
