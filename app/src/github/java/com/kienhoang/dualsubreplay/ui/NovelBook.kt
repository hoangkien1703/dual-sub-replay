package com.kienhoang.dualsubreplay.ui

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.StringReader
import java.net.URI
import java.nio.charset.CharacterCodingException
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

internal data class NovelBook(
    val rows: List<String>,
    val chapters: List<Int> = listOf(0),
    val start: Int = 0,
    val language: String = "",
    val previous: String? = null,
    val next: String? = null,
)

internal fun novelRows(raw: String): List<String> {
    val text = raw.trim()
    val result = mutableListOf<String>()
    var offset = 0
    while (offset < text.length) {
        var end = minOf(text.length, offset + 900)
        if (end < text.length) {
            val space = text.lastIndexOf(' ', end)
            if (space > offset + 400) end = space
            if (text[end - 1].isHighSurrogate()) end--
        }
        text
            .substring(offset, end)
            .trim()
            .takeIf(String::isNotEmpty)
            ?.let(result::add)
        offset = end
    }
    return result
}

private const val MAX_TEXT = 4 * 1024 * 1024

/** Pictures and fonts are unpacked only to step over them, so this bounds time, not memory. */
private const val MAX_SKIPPED = 512L * 1024 * 1024

private fun InputStream.bounded(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) return out.toByteArray()
        require(count > 0 && out.size() + count <= limit)
        out.write(buffer, 0, count)
    }
}

/** Steps over the rest of this ZIP entry and returns what is left of [allowance]. */
private fun InputStream.skipEntry(allowance: Long): Long {
    val buffer = ByteArray(8192)
    var left = allowance
    while (true) {
        val count = read(buffer)
        if (count < 0) return left
        left -= count
        require(count > 0 && left >= 0)
    }
}

internal fun readNovel(
    input: InputStream,
    epub: Boolean,
): NovelBook {
    if (!epub) {
        val rows =
            input
                .bounded(MAX_TEXT)
                .decodeToString(throwOnInvalidSequence = true)
                .removePrefix("\uFEFF")
                .lineSequence()
                .flatMap { novelRows(it) }
                .take(50001)
                .toList()
        require(rows.size <= 50000)
        val starts = rows.indices.filter { rows[it].matches(CHAPTER_HEADING) }
        return NovelBook(rows, (listOf(0) + starts).distinct())
    }
    val files = mutableMapOf<String, ByteArray>()
    ZipInputStream(input).use { zip ->
        var skippable = MAX_SKIPPED
        var textLeft = 10 * 1024 * 1024
        var count = 0
        while (true) {
            val item = zip.nextEntry ?: break
            require(++count <= 4096)
            if (item.name.substringAfterLast('.').lowercase() !in BOOK_EXTENSIONS) {
                skippable = zip.skipEntry(skippable)
                continue
            }
            val bytes = zip.bounded(minOf(textLeft, MAX_TEXT))
            textLeft -= bytes.size
            files[item.name] = bytes
        }
    }
    return EpubText(files).book()
}

private val BOOK_EXTENSIONS = setOf("xml", "opf", "html", "xhtml", "htm")
private val CHAPTER_HEADING = Regex("""(?i)(chapter|chương|bab|capítulo)\s+\S.{0,140}""")

/** Older books name the XHTML 1.1 or NCX DTD here. It is dropped unread; one with declarations of its own (`[`) stays and is refused. */
private val PLAIN_DOCTYPE = Regex("""<!DOCTYPE[^>\[]*>""", RegexOption.IGNORE_CASE)
private val NAMED_ENTITY = Regex("""&([A-Za-z][A-Za-z0-9]{1,31});""")
private val XML_ENTITIES = setOf("amp", "lt", "gt", "quot", "apos")

/** Names for U+00A0 to U+00FF, in order. */
private const val LATIN_ENTITIES =
    "nbsp iexcl cent pound curren yen brvbar sect uml copy ordf laquo not shy reg macr deg plusmn sup2 sup3 acute " +
        "micro para middot cedil sup1 ordm raquo frac14 frac12 frac34 iquest Agrave Aacute Acirc Atilde Auml Aring " +
        "AElig Ccedil Egrave Eacute Ecirc Euml Igrave Iacute Icirc Iuml ETH Ntilde Ograve Oacute Ocirc Otilde Ouml " +
        "times Oslash Ugrave Uacute Ucirc Uuml Yacute THORN szlig agrave aacute acirc atilde auml aring aelig ccedil " +
        "egrave eacute ecirc euml igrave iacute icirc iuml eth ntilde ograve oacute ocirc otilde ouml divide oslash " +
        "ugrave uacute ucirc uuml yacute thorn yuml"
private val TEXT_ENTITIES =
    LATIN_ENTITIES.split(' ').withIndex().associate { (index, name) -> name to (0xA0 + index).toChar().toString() } +
        mapOf(
            "nbsp" to " ",
            "shy" to "",
            "ensp" to " ",
            "emsp" to " ",
            "thinsp" to " ",
            "ndash" to "\u2013",
            "mdash" to "\u2014",
            "lsquo" to "\u2018",
            "rsquo" to "\u2019",
            "sbquo" to "\u201A",
            "ldquo" to "\u201C",
            "rdquo" to "\u201D",
            "bdquo" to "\u201E",
            "lsaquo" to "\u2039",
            "rsaquo" to "\u203A",
            "bull" to "\u2022",
            "hellip" to "\u2026",
            "trade" to "\u2122",
            "euro" to "\u20AC",
            "OElig" to "\u0152",
            "oelig" to "\u0153",
        )

/** XML knows five named characters, but books use HTML's. One we don't know is left out instead of losing the chapter. */
private fun withPlainEntities(xml: String): String =
    NAMED_ENTITY.replace(xml) { match ->
        val name = match.groupValues[1]
        if (name in XML_ENTITIES) match.value else TEXT_ENTITIES[name].orEmpty()
    }

/** Only parse in-memory UTF-8 XML. Refuse entity declarations and external resources. */
private class EpubText(
    val files: Map<String, ByteArray>,
) : DefaultHandler() {
    private var opf = ""
    private val manifest = mutableMapOf<String, String>()
    private val spine = mutableListOf<String>()
    private val rows = mutableListOf<String>()
    private val line = StringBuilder()
    private var body = false
    private var skip = 0
    private val breaks = setOf("p", "br", "div", "h1", "h2", "h3", "h4", "li", "blockquote", "section")
    private val parser = SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser()

    fun book(): NovelBook {
        parse("META-INF/container.xml")
        parse(opf)
        val starts = mutableListOf<Int>()
        for (path in spine.mapNotNull(manifest::get).distinct()) {
            if (path !in files) continue
            val start = rows.size
            chapter(path)
            if (rows.size > start) starts.add(start)
        }
        return NovelBook(rows, starts)
    }

    /** A damaged chapter keeps what came before the damage, and never takes the rest of the book with it. */
    private fun chapter(path: String) {
        body = false
        skip = 0
        line.clear()
        try {
            parse(path)
        } catch (_: SAXException) {
            flush()
        } catch (_: CharacterCodingException) {
            flush()
        }
    }

    private fun parse(path: String) {
        val source =
            files
                .getValue(path)
                .decodeToString(throwOnInvalidSequence = true)
                .removePrefix("\uFEFF")
        val xml = withPlainEntities(PLAIN_DOCTYPE.replaceFirst(source, ""))
        if (xml.contains("<!DOCTYPE", ignoreCase = true) || "<!ENTITY" in xml) throw SAXException("Declarations are not read")
        parser.parse(InputSource(StringReader(xml)), this)
    }

    override fun resolveEntity(
        publicId: String?,
        systemId: String?,
    ): InputSource = error("External resource")

    override fun startElement(
        uri: String,
        localName: String,
        qName: String,
        a: Attributes,
    ) {
        if (skip > 0 || localName in listOf("script", "style", "nav")) {
            skip++
            return
        }
        when (localName) {
            "rootfile" -> if (opf.isEmpty()) opf = a.getValue("full-path")
            "item" -> addFile(a)
            "itemref" -> if (a.getValue("linear") != "no") spine.add(a.getValue("idref"))
            "body" -> body = true
            in breaks -> flush()
        }
    }

    /** One bad address (a stray space or character) must not lose the other files. */
    private fun addFile(a: Attributes) {
        val id = a.getValue("id") ?: return
        val href = a.getValue("href")?.replace(" ", "%20") ?: return
        val link = runCatching { URI(null, null, "/$opf", null).resolve(href) }.getOrNull() ?: return
        if (link.scheme == null && link.authority == null) link.path?.let { manifest[id] = it.removePrefix("/") }
    }

    override fun characters(
        ch: CharArray,
        start: Int,
        length: Int,
    ) {
        if (body && skip == 0) line.append(ch, start, length)
    }

    override fun endElement(
        uri: String,
        localName: String,
        qName: String,
    ) {
        if (skip > 0) {
            skip--
            return
        }
        if (localName in breaks || localName == "body") flush()
        if (localName == "body") body = false
    }

    private fun flush() {
        rows.addAll(novelRows(line.toString()))
        require(rows.size <= 50000)
        line.clear()
    }
}
