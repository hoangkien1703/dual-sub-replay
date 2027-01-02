package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** English word parts on the word card (spec docs/specs/2026-12-21-word-parts-on-word-card.md). */
class EnglishWordPartsTest {
    private val affixes =
        readEnglishAffixes(
            (
                "# header\n" +
                    "prefix\tun.not\tun\ta\tchecked\tnot\tkhông\tunhappy\n" +
                    "prefix\tin.not\tin,im,il,ir\ta\tchecked\tnot\tkhông\tinvisible\n" +
                    "suffix\tness\tness\tn\tword\tthe state of being\ttrạng thái\tkindness\n" +
                    "root\tspect\tspect,spic\t*\tword\tlook\tnhìn\tinspect\n" +
                    "broken line\n"
            ).byteInputStream(),
        )
    private val table =
        readEnglishWordParts(
            (
                "# header\n" +
                    "unhappiness\tp:un.not w:happy s:ness\n" +
                    "impossible\tp:in.not:im w:possible\n" +
                    "conspicuous\tr:spect:spic w:ous\n" +
                    "unknown\tp:missing w:known\n" +
                    "alone\tw:alone\n"
            ).byteInputStream(),
            affixes,
        )

    @Test
    fun familiesMatchAlternateSpellingsAndIncludeTheExample() {
        val root =
            table.words
                .getValue("conspicuous")
                .first()
                .affix!!
        assertEquals(listOf("inspect", "conspicuous"), table.family(root))
    }

    @Test
    fun aListedWordShowsItsPartsAsSpelled() {
        val parts = englishWordParts(table, "Unhappiness")!!
        assertEquals(listOf("un-", "happy", "-ness"), parts.map { it.label })
        assertEquals(listOf(WordPartKind.PREFIX, WordPartKind.WORD, WordPartKind.SUFFIX), parts.map { it.kind })
        assertEquals("not", parts[0].meaning("en"))
        assertEquals("không", parts[0].meaning("vi"))
        assertNull(parts[1].meaning("en"))
        assertEquals(listOf("im-", "possible"), englishWordParts(table, "impossible")!!.map { it.label })
        assertEquals("spic", englishWordParts(table, "conspicuous")!!.first().label)
    }

    @Test
    fun anInflectedWordFallsBackToItsDictionaryForm() {
        assertEquals("un-", englishWordParts(table, "unhappinesses", baseForm = "unhappiness")!!.first().label)
        assertNull(englishWordParts(table, "happy"))
    }

    @Test
    fun badLinesAreSkipped() {
        assertEquals(4, affixes.size)
        assertNull(englishWordParts(table, "unknown"))
        assertNull(englishWordParts(table, "alone"))
    }

    @Test
    fun theBundledListIsOurOwnWithBothLanguagesAndEveryPartTheTableNames() {
        val affixFile = File("src/main/learner-data/en-affixes.txt")
        val lines = affixFile.readLines().filter { it.isNotEmpty() && !it.startsWith("#") }
        assertTrue("every line has its eight fields", lines.all { it.split('\t').size == 8 })
        val bundledAffixes = affixFile.inputStream().use(::readEnglishAffixes)
        assertEquals(lines.size, bundledAffixes.size)
        assertTrue(bundledAffixes.size in 150..250)
        bundledAffixes.values.forEach { affix ->
            assertTrue(affix.id, affix.meaningEnglish.isNotBlank() && affix.meaningVietnamese.isNotBlank() && affix.example.isNotBlank())
        }
        val partsFile = File("src/main/learner-data/en-word-parts.txt")
        val listed = partsFile.readLines().count { it.isNotEmpty() && !it.startsWith("#") }
        val bundled = partsFile.inputStream().use { readEnglishWordParts(it, bundledAffixes) }
        assertEquals("every split names parts that are in en-affixes.txt", listed, bundled.words.size)
        assertTrue(bundled.words.size > 3_000)
        assertTrue(partsFile.length() < 400_000)
        assertEquals(listOf("un-", "happy", "-ness"), englishWordParts(bundled, "unhappiness")!!.map { it.label })
        assertEquals(listOf("teach", "-er"), englishWordParts(bundled, "teacher")!!.map { it.label })
    }
}
