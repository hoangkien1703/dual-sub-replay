package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.EnglishMorphology
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.SubtitleWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SensePhraseRegressionTest {
    private fun cue(
        start: Long,
        text: String,
        step: Long,
    ): SubtitleSegment {
        val words = text.split(' ').mapIndexed { i, w -> SubtitleWord(w, start + i * step, start + (i + 1) * step) }
        return SubtitleSegment(start, start, words.last().endMs, text, words = words)
    }

    @Test
    fun openPhrasesCanCrossTheSoftUnitLimitOnlyInEnglishSenseMode() {
        for ((left, right) in listOf("amongst" to "friends", "its" to "nest", "this" to "is")) {
            val first = cue(0, "We were talking about $left", 900)
            val second = cue(4500, "$right in the northern valley", 900)
            val input = listOf(first, second)
            assertEquals(1, sentenceCaptionUnits(input, input, true, true, true).size)
            assertEquals(2, sentenceCaptionUnits(input, input, true, false, true).size)
            assertEquals(2, sentenceCaptionUnits(input, input, true, true, false).size)
            val spaced = listOf(first, cue(8000, second.originalText, 900))
            assertEquals(2, sentenceCaptionUnits(spaced, spaced, true, true, true).size)
        }
    }

    @Test
    fun prepositionKeepsItsObjectAcrossOverlappingCues() {
        assertTrue(EnglishMorphology.awaitReady())
        val first = cue(0, "We had a picnic amongst", 800).copy(endMs = 7000)
        val second = cue(4000, "trees overlooking the river below.", 1000)
        val rows = captionDisplaySegments(listOf(first, second), CaptionFormat.SENSE_GROUPS, true, true)
        assertTrue(rows.any { "amongst trees" in it.originalText })
        assertEquals(first.words + second.words, rows.flatMap { it.words })
    }

    @Test
    fun aBriefSubjectStaysWithTheFinalClauseAtTheSixSecondThreshold() {
        assertTrue(EnglishMorphology.awaitReady())
        val input = cue(0, "clouds oh my goodness this is an eclipse.", 1000)
        val starts = listOf(0L, 1000, 1240, 1560, 2400, 2560, 2640, 7560)
        val ends = starts.drop(1).dropLast(1) + listOf(4920L, 8560L)
        val words = input.words.mapIndexed { i, w -> w.copy(startMs = starts[i], endMs = ends[i]) }
        val sentence = input.copy(words = words, endMs = ends.last())
        val rows = englishSenseGroups(sentence)
        assertEquals("this is an eclipse.", rows.last().originalText)
        assertEquals(2400L, rows.last().startMs)
        assertEquals(8560L, rows.last().endMs)
        assertEquals(sentence.originalText, rows.joinToString(" ") { it.originalText })
        assertEquals(words, rows.flatMap { it.words })
    }
}
