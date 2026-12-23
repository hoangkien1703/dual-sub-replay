package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** Word tables read in place (docs/specs/2026-12-23-lighter-pronunciations.md). */
class SortedLinesTest {
    @Test
    fun aKeyGivesTheRestOfItsLine() {
        val lines = SortedLines("# header\ta\n\n'bout\tbaʊt\na\tə,eɪ\nnovalue\t\nplain\nzoë\tˈzoʊi\t2".toByteArray(), '\t')
        assertEquals(3, lines.size)
        assertEquals("baʊt", lines["'bout"])
        assertEquals("ə,eɪ", lines["a"])
        assertEquals("ˈzoʊi\t2", lines["zoë"])
        listOf("", "novalue", "plain", "zo", "zoëy", "# header", "猫").forEach { assertNull(it, lines[it]) }
    }

    @Test
    fun anEmptyFileHasNoWords() {
        assertNull(SortedLines(ByteArray(0), '\t')["a"])
        assertEquals(0, SortedLines("# only a comment\n".toByteArray(), '\t').size)
    }

    /** The lookup needs the file sorted; this also finds every one of its words. */
    @Test
    fun everyPronunciationInTheBundledFileIsFound() {
        val file = File("src/main/learner-data/en-ipa.txt")
        val table = file.inputStream().use(::readEnglishIpa)
        val lines = file.readLines().filter { it.isNotEmpty() && !it.startsWith("#") }
        assertEquals(lines.size, table.size)
        lines.forEach { line -> assertEquals(line, line.substringAfter('\t'), table[line.substringBefore('\t')]) }
    }
}
