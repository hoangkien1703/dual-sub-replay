package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.AiSubtitlePart
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class NovelReaderTest {
    @Test
    fun safeChapterLinks() {
        val url = "https://example.com/1"
        assertEquals("https://example.com/2", chapterLink(url, "https://example.com/2"))
        for (unsafe in listOf(
            url,
            "https://user@example.com/2",
            "https://example.com:42/",
            "javascript:alert(1)",
            "https://example.net",
            "http://example.com",
        )) {
            assertNull(chapterLink(url, unsafe))
        }
    }

    @Test
    fun longTextAndChapterHeadings() {
        val long = "A".repeat(899) + "🌳" + "moon".repeat(200)
        val book = readNovel("\uFEFFChapter 1\n\n$long\nChapter 2\nSea".byteInputStream(), false)
        assertEquals(listOf(0, 3), book.chapters)
        assertEquals(long, book.rows.subList(1, 3).joinToString(""))
        assertFalse(book.rows.any { it.last().isHighSurrogate() })
        assertEquals("sea", wordAt("The sea.", 5, "en"))
        assertNull(wordAt("The sea.", 7, "en"))
    }

    @Test
    fun epubFollowsSpineAndSkipsActiveContent() {
        val book = readNovel(archive("<html><body><p>Old <em>oak</em></p><script>ignore()</script></body></html>"), true)
        assertEquals(listOf("Old oak", "Lantern"), book.rows)
        assertEquals(listOf(0, 1), book.chapters)
    }

    @Test
    fun rejectsExternalEntitiesAndOversizeText() {
        val entity = """<!DOCTYPE html [<!ENTITY x SYSTEM "file:///etc/hosts">]><html><body><p>&x;</p></body></html>"""
        assertEquals(listOf("Lantern"), readNovel(archive(entity), true).rows)
        assertThrows(IllegalArgumentException::class.java) { readNovel(ByteArray(4 * 1024 * 1024 + 1).inputStream(), false) }
    }

    @Test
    fun olderBooksWithADoctypeAndHtmlCharactersOpen() {
        val page =
            """<?xml version="1.0" encoding="utf-8"?>
            <!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.1//EN" "http://www.w3.org/TR/xhtml11/DTD/xhtml11.dtd">
            <html xmlns="http://www.w3.org/1999/xhtml"><body><p>Caf&eacute;&nbsp;&mdash; it&rsquo;s &amp; &made;oak</p></body></html>"""
        assertEquals(listOf("Caf\u00E9 \u2014 it\u2019s & oak", "Lantern"), readNovel(archive(page), true).rows)
    }

    @Test
    fun aDamagedChapterKeepsTheRestOfTheBook() {
        val book = readNovel(archive("<html><body><p>Before</p><p>Broken <b>here</p></body></html>"), true)
        assertEquals(listOf("Before", "Broken here", "Lantern"), book.rows)
        assertEquals(listOf(0, 2), book.chapters)
    }

    @Test
    fun picturesDoNotCountAgainstTheText() {
        val book = readNovel(archive("<html><body><p>Art</p></body></html>", picture = ByteArray(40 * 1024 * 1024)), true)
        assertEquals(listOf("Art", "Lantern"), book.rows)
    }

    private fun archive(
        first: String,
        picture: ByteArray? = null,
    ): java.io.InputStream {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            fun add(
                path: String,
                text: String,
            ) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
            picture?.let {
                zip.putNextEntry(ZipEntry("OEBPS/map.jpg"))
                zip.write(it)
                zip.closeEntry()
            }
            add("META-INF/container.xml", """<container><rootfile full-path="OEBPS/book.opf"/></container>""")
            add(
                "OEBPS/book.opf",
                """<package><manifest><item id="b" href="b.xhtml"/><item id="a" href="a.xhtml"/></manifest><spine><itemref idref="a"/><itemref idref="b"/></spine></package>""",
            )
            add("OEBPS/b.xhtml", "<html><body><p>Lantern</p></body></html>")
            add("OEBPS/a.xhtml", first)
        }
        return bytes.toByteArray().inputStream()
    }

    @Test
    fun studyTogglesCacheAndManualChoiceWins() =
        runTest {
            var calls = 0
            val actions =
                ExploreActions({ _, _ -> AiSubtitlePart("", emptyList()) }, { _, _, lines ->
                    calls++
                    lines.map { "tr $it" }
                }, {})
            val session = WebBrowserSession(actions, this, "en", "vi") {}
            session.adoptPageLanguage("id")
            session.adoptPageLanguage("en")
            assertEquals("en", session.readerSource)
            session.chooseSourceLanguage("es")
            session.adoptPageLanguage("en")
            val study = NovelStudy(session, NovelOptions())
            assertEquals("es", study.from)
            study.reveal(1)
            assertEquals(NovelMode.TRANSLATED, study.mode(1))
            assertEquals(NovelMode.ORIGINAL, study.mode(2))
            study.translate(listOf("luna", "luna"))
            study.switch(NovelMode.BOTH)
            assertEquals(NovelMode.BOTH, study.mode(1))
            study.translate(listOf("luna"))
            assertEquals("tr luna", study.value("luna"))
            assertEquals(1, calls)
            assertTrue(newWords("cat dog", "en", setOf("cat")).none { it == "cat" })
        }
}
