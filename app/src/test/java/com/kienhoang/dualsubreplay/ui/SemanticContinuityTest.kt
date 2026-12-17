package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.RawCaptionCue
import com.kienhoang.dualsubreplay.data.SubtitleMerger
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.SubtitleStore
import com.kienhoang.dualsubreplay.data.SubtitleWord
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SemanticContinuityTest {
    @get:Rule val temp = TemporaryFolder()
    private val sense = CaptionFormat.SENSE_GROUPS

    private fun cue(
        start: Long,
        end: Long,
        text: String,
        last: Long = end,
    ): SubtitleSegment {
        val tokens = text.split(" ")
        val step = (last - start) / tokens.size
        val words = tokens.mapIndexed { i, word -> SubtitleWord(word, start + i * step, start + (i + 1) * step) }
        return SubtitleSegment(start, start, end, text, words = words)
    }

    private fun example(span: Long) =
        listOf(
            cue(0, 5500, "I just walked into an", 2380),
            cue(2380, span, "area where we can", 5500),
            cue(5500, span, "watch the sunset"),
        )

    @Test
    fun overlappingCuesKeepAnArticleAndItsNounAcrossTheOldLimit() {
        for (span in listOf(7999L, 8000L, 8001L, 9219L)) {
            val source = example(span)
            val rows = captionDisplaySegments(source, sense, true, true)
            assertTrue("$span $rows", rows.any { "an area" in it.originalText })
            assertTrue(rows.size >= 2)
            assertEquals(source.flatMap { it.words }, rows.flatMap { it.words })
            assertEquals(source.joinToString(" ") { it.originalText }, rows.joinToString(" ") { it.originalText })
            assertTrue(rows.none { it.originalText.endsWith(" can") })
        }
        for (format in CaptionFormat.entries - sense) {
            val rows = captionDisplaySegments(example(9219), format, true, true)
            assertFalse(rows.any { "an area" in it.originalText })
        }
    }

    @Test
    fun characterLimitIsSoftForAttachedNounsOnlyAndTheExtensionIsBounded() {
        for (width in listOf(119, 120, 121, 169)) {
            val right = "island with an old stone bridge"
            val end = " takes us to an"
            val left = "x".repeat(width - end.length - right.length) + end
            val parts = listOf(cue(0, 3500, left), cue(3500, 7000, right))
            val parents = sentenceCaptionUnits(parts, parts, natural = true, english = true, senseGroups = true)
            assertEquals(if (width > 168) 2 else 1, parents.size)
            assertEquals(if (width > 120) 2 else 1, sentenceCaptionUnits(parts, parts, true, true).size)
        }
    }

    @Test
    fun longPausesSentenceEndsAndIndependentClausesStaySeparate() {
        for (left in listOf("This was the end.", "We watched the fire", "We finished at noon!")) {
            val rows = listOf(cue(0, 4700, left), cue(4700, 9900, "we left in the morning"))
            assertEquals(2, captionDisplaySegments(rows, sense, true, true).size)
        }
        val gap = listOf(cue(0, 3000, "We saw an"), cue(4400, 9200, "empty field ahead"))
        assertEquals(2, captionDisplaySegments(gap, sense, true, true).size)
    }

    @Test
    fun theSameBoundaryIsChosenAtEveryBatchSize() =
        runBlocking {
            val input =
                List(255) { cue(it * 1000L, it * 1000L + 1000, "We stopped.") } +
                    example(9219).map { cue(it.startMs + 255000, it.endMs + 255000, it.originalText, it.words.last().endMs + 255000) }
            val expected = captionDisplaySegments(input, sense, true, true)
            val source = SubtitleStore.create(temp.newFolder(), input)
            for (size in listOf(1, 256)) {
                val store = prepareCaptionDisplayStore(source, temp.newFolder(), sense, true, size, true)
                assertEquals(expected, store.read(0 until store.size))
                store.close()
            }
            source.close()
        }

    @Test
    fun capitalizingTheFirstRepeatedWordKeepsItsOriginalTimeEvenAfterStorage() =
        runBlocking {
            val text = "this this is a test."
            val times = listOf(10L, 120, 415, 505, 735, 2800)
            val words = text.split(' ').mapIndexed { i, word -> SubtitleWord(word, times[i], times[i + 1]) }
            val source = SubtitleMerger.merge(listOf(RawCaptionCue(0, 2850, text, words)), enhancedNaturalFlow = true)
            val raw = SubtitleStore.create(temp.newFolder(), source)
            for (format in CaptionFormat.entries) {
                val shown = captionDisplaySegments(source, format, true, true)
                val display = prepareCaptionDisplayStore(raw, temp.newFolder(), format, true, 1, true)
                assertEquals(shown, display.read(0 until display.size))
                assertEquals(if (format == sense) words else source.single().words, shown.flatMap { it.words })
                assertEquals("This this is a test.", shown.joinToString(" ") { it.originalText })
                display.close()
            }
            raw.close()
        }

    @Test
    fun aFleetingIntroDoesNotForceASplitBeforeAName() {
        val text = "I've taken advice from the local Rangers on what I might find up here."
        val parent = cue(0, 6300, text)
        val times = listOf(0L, 120, 560, 960, 1080, 1200, 1560, 2360, 3140, 3720, 4030, 4590, 5310, 5890, 6300)
        val timed = parent.copy(words = parent.words.mapIndexed { i, word -> word.copy(startMs = times[i], endMs = times[i + 1]) })
        val rows = englishSenseGroups(timed)
        assertTrue(rows.any { "the local Rangers" in it.originalText })
        assertEquals(timed.words, rows.flatMap { it.words })
    }

    @Test
    fun comparativePairsStayWithTheirOwnClause() {
        val rows = englishSenseGroups(cue(0, 7600, "The more time we spend outside the more I appreciate the forest."))
        assertTrue(rows.any { it.originalText.startsWith("the more I appreciate") })
    }

    @Test
    fun objectPronounsStayWithTheVerbAndAListIntroCanBeBrief() {
        val text = "The next procedure will give you one more chance to improve."
        val rows = englishSenseGroups(cue(0, 3450, text))
        assertTrue(rows.any { "give you" in it.originalText })
        val fast = "Over the years, I have met a lot of people who love this movie."
        val spoken = englishSenseGroups(cue(0, 3100, fast))
        assertTrue(spoken.any { "a lot of" in it.originalText })
    }

    @Test
    fun aShortExplanationCanRemainOneReplay() {
        val text = "um and uh by vessels I mean some sort of little boats."
        assertEquals(1, englishSenseGroups(cue(0, 6500, text)).size)
    }

    @Test
    fun aDegreeModifierStaysWithTheVerbAfterAnAuxiliary() {
        val rows = englishSenseGroups(cue(0, 6500, "We are safe but I am so looking forward to going back home."))
        assertFalse(rows.any { it.originalText.endsWith(" am") })
    }

    @Test
    fun aShortInstrumentPhraseAndAReallyShortIntroStayWithTheAction() {
        for (text in listOf("I opened the door with a spare key.", "Well, we came home before noon.")) {
            assertEquals(1, englishSenseGroups(cue(0, 3050, text)).size)
        }
    }
}
