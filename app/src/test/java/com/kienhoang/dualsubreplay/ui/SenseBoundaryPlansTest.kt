package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.EnglishMorphology
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.SubtitleWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SenseBoundaryPlansTest {
    private val words =
        "We can 't drive through the forest today, so we will follow the river home.".split(" ").mapIndexed { i, token ->
            SubtitleWord(token, 700L + i * 600, 1200L + i * 600)
        }
    private val sentence =
        SubtitleSegment(
            12,
            700L,
            words.last().endMs,
            "We can't drive through the forest today, so we will follow the river home.",
            words = words,
        )

    @Test
    fun modelPreservesEveryAnchorAndSplitsOnlyAtRealBoundaries() {
        assertTrue(EnglishMorphology.awaitReady())
        val rows = checkNotNull(plannedSenseRows(sentence, legacyEnglishSenseGroups(sentence)))
        assertTrue(rows.size >= 2)
        assertEquals(rows, englishSenseGroups(sentence))
        assertEquals(words, rows.flatMap { it.words })
        assertEquals(sentence.originalText, rows.joinToString(" ") { it.originalText })
        assertEquals(sentence.startMs, rows.first().startMs)
        assertEquals(sentence.endMs, rows.last().endMs)
        assertTrue(rows.zipWithNext().all { (a, b) -> a.endMs == b.startMs })
        assertTrue(rows.all { row -> row.endMs - row.startMs in 900L..6000L })
        assertTrue(rows.any { row -> "can't" in row.originalText && words[1] in row.words && words[2] in row.words })
        assertEquals(rows, englishSenseGroups(sentence))
    }

    @Test
    fun missingOrOverlappingWordsDoNotGetInventedTimestamps() {
        assertTrue(EnglishMorphology.awaitReady())
        val overlap = words.toMutableList().apply { this[3] = this[3].copy(startMs = this[2].startMs) }
        for (records in listOf(words.dropLast(1), overlap, emptyList())) {
            val incomplete = sentence.copy(words = records)
            val legacy = legacyEnglishSenseGroups(incomplete)
            assertNull(plannedSenseRows(incomplete, legacy))
            assertEquals(legacy, englishSenseGroups(incomplete))
            assertEquals(records, legacy.flatMap { it.words })
        }
    }

    @Test
    fun twoDistinctUniqueCrossRowMatchesAreNeeded() {
        val en = listOf("We need a bicycle", "and a banana.")
        assertTrue(confirmedSenseShift(en, listOf("我们需要香蕉，", "还有自行车。")))
        assertFalse(confirmedSenseShift(en, listOf("我们需要自行车，", "还有香蕉。")))
        assertFalse(confirmedSenseShift(en, listOf("我们需要香蕉，", "还有代步工具。")))
        assertFalse(confirmedSenseShift(listOf("a banana", "a banana"), listOf("香蕉", "又一根香蕉")))
    }

    @Test
    fun longSilenceStaysOutsideReplayAndSameOnsetRecordsStayTogether() {
        assertTrue(EnglishMorphology.awaitReady())
        val records =
            listOf(
                SubtitleWord("We", 0, 300),
                SubtitleWord("turn", 300, 650),
                SubtitleWord("left", 650, 1600),
                SubtitleWord("and", 17000, 17000),
                SubtitleWord("then", 17000, 17000),
                SubtitleWord("wait.", 17000, 24100),
            )
        val original = SubtitleSegment(0, 0, 24100, "We turn left and then wait.", words = records)
        val rows = englishSenseGroups(original)
        assertEquals(listOf(0L to 1600L, 17000L to 24100L), rows.map { it.startMs to it.endMs })
        assertEquals(records, rows.flatMap { it.words })
        assertEquals("and then wait.", rows.last().originalText)
    }

    @Test
    fun aCoordinatedNounListIsNotAnInstrumentFollowedByAnAction() {
        fun split(
            first: String,
            second: String,
        ) = listOf(
            SubtitleSegment(0, 0, first.length.toLong(), first),
            SubtitleSegment(1, first.length.toLong(), 5000, second),
        )
        val legacy = split("They travelled by train with their parents", "and grandparents.")
        val candidate = split("They travelled by train", "with their parents and grandparents.")
        assertFalse(losesProtectedPhrase(legacy, candidate))
    }
}
