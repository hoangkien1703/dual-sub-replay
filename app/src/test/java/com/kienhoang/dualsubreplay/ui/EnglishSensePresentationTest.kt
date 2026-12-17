package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.SubtitleStore
import com.kienhoang.dualsubreplay.data.SubtitleWord
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EnglishSensePresentationTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun senseGroupsKeepParticlesWithTheirVerbAndRespectClauses() {
        val format = storedCaptionFormat("sense_groups")
        assertEquals("sense_groups", format.storageValue)
        val sentence = timed("Here is how we can draw the customers in through the front door before the show begins.")
        val rows = captionDisplaySegments(listOf(sentence), format, true, english = true)
        assertTrue(rows.size > 1)
        assertTrue(rows.any { "draw the customers in" in it.originalText })
        assertEquals(sentence.words, rows.flatMap { it.words })
        val clauses = timed("When the sun comes up, we will try again.")
        assertEquals(listOf("When the sun comes up,", "we will try again."), englishSenseGroups(clauses).map { it.originalText })
    }

    @Test
    fun noFalseAnchorsOrDuplicateStartsInSenseGroups() {
        val sentence = timed("After we finished setting up the tables, we went out for a long walk along the river.")
        val shared = sentence.copy(words = sentence.words.map { it.copy(startMs = 0) })
        assertEquals(listOf(shared), englishSenseGroups(shared))
        val untimed = sentence.copy(words = emptyList())
        assertEquals(listOf(untimed), englishSenseGroups(untimed))
        assertEquals(sentence.words, englishSenseGroups(sentence).flatMap { it.words })
    }

    @Test
    fun repeatedWordsKeepTheirParentWhenReadingOneCueAtATime() =
        runBlocking {
            val input = listOf(timed("When the sun comes up, we will try again."), timed("Try again, try again, try again."))
            val expected = captionDisplaySegments(input, CaptionFormat.SENSE_GROUPS, true, true)
            val source = SubtitleStore.create(folder.newFolder(), input)
            val track = prepareCaptionDisplayStore(source, folder.newFolder(), CaptionFormat.SENSE_GROUPS, true, 1, true)
            assertEquals(expected, track.read(0 until track.size))
            assertTrue(expected.any { it.sentence?.semantic == true })
            source.close()
            track.close()
        }

    @Test
    fun anIndirectObjectDoesNotStrandTheDirectionBeforeASecondPreposition() {
        val text = "We can draw the guests in through this narrow doorway with a sign and welcome them to the annual spring festival."
        val rows = englishSenseGroups(timed(text))
        assertTrue("draw the guests in" in rows.first().originalText)
        assertTrue(rows.last().originalText.startsWith("and welcome"))
    }

    private val line =
        "I wanted to walk down to the station before the rain started, " +
            "but the last train had already left and there were no more buses until morning."

    private fun timed(text: String): SubtitleSegment {
        val words = text.split(" ").mapIndexed { i, s -> SubtitleWord(s, i * 350L, i * 350L + 300) }
        return SubtitleSegment(0, 0, words.last().endMs, text, words = words)
    }

    @Test
    fun cueByCueTracksKeepTheSameRowsEvenWhenTheSourceIsEnglish() {
        val source = listOf(timed(line))
        listOf(CaptionFormat.WHOLE_SENTENCE, CaptionFormat.SHORT_PHRASES).forEach { format ->
            val previous = captionDisplaySegments(source, format, false)
            assertEquals(previous, captionDisplaySegments(source, format, false, english = true))
        }
    }
}
