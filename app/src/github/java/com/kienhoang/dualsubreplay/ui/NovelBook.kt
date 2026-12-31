package com.kienhoang.dualsubreplay.ui

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.StringReader
import java.net.URI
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
        var left = 32 * 1024 * 1024
        var textLeft = 10 * 1024 * 1024
        var count = 0
        while (true) {
            val item = zip.nextEntry ?: break
            require(++count <= 4096)
            val bytes = zip.bounded(left.coerceAtMost(8 * 1024 * 1024))
            left -= bytes.size
            if (item.name.substringAfterLast('.').lowercase() !in BOOK_EXTENSIONS) continue
            textLeft -= bytes.size
            require(textLeft >= 0 && bytes.size <= MAX_TEXT)
            files[item.name] = bytes
        }
    }
    return EpubText(files).book()
}

private val BOOK_EXTENSIONS = setOf("xml", "opf", "html", "xhtml", "htm")
private val CHAPTER_HEADING = Regex("""(?i)(chapter|chương|bab|capítulo)\s+\S.{0,140}""")

/** Only parse in-memory UTF-8 XML. Reject DTDs with identifiers, entity declarations and external resources. */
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
            parse(path)
            if (rows.size > start) starts.add(start)
        }
        return NovelBook(rows, starts)
    }

    private fun parse(path: String) {
        val xml =
            files
                .getValue(path)
                .decodeToString(throwOnInvalidSequence = true)
                .removePrefix("\uFEFF")
                .replace("<!DOCTYPE html>", "")
                .replace("&nbsp;", " ")
        require("<!DOCTYPE" !in xml && "<!ENTITY" !in xml)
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
            "item" -> {
                val link = URI(null, null, "/$opf", null).resolve(a.getValue("href"))
                if (link.scheme == null && link.authority == null) manifest[a.getValue("id")] = link.path.removePrefix("/")
            }
            "itemref" -> if (a.getValue("linear") != "no") spine.add(a.getValue("idref"))
            "body" -> body = true
            in breaks -> flush()
        }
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
