package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.RawCaptionCue
import com.kienhoang.dualsubreplay.data.SubtitleMerger
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.SubtitleStore
import com.kienhoang.dualsubreplay.data.SubtitleWord
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EnglishReadingRowsTest {
    @get:Rule val folder = TemporaryFolder()

    private val line =
        "I wanted to walk down to the station before the rain started, " +
            "but the last train had already left and there were no more buses until morning."

    private fun timed(text: String): SubtitleSegment {
        val words = text.split(" ").mapIndexed { i, s -> SubtitleWord(s, i * 350L, i * 350L + 300) }
        return SubtitleSegment(0, 0, words.last().endMs, text, words = words)
    }

    @Test
    fun longSentenceKeepsOneParentAndExactReplayAnchorsAcrossDiskBatches() =
        runBlocking {
            val sentence = timed(line)
            val input = listOf(sentence, SubtitleSegment(1, 12000, 12800, "We waited."))
            val memory = captionDisplaySegments(input, CaptionFormat.WHOLE_SENTENCE, true, english = true)
            assertEquals(3, memory.size)
            assertTrue(memory.first().originalText.endsWith("started,"))
            assertEquals(sentence.words, memory.take(2).flatMap { it.words })
            memory.take(2).forEachIndexed { index, row ->
                assertEquals(line, row.sentence?.text)
                assertEquals(index, row.sentence?.index)
                assertEquals(row.words.first().startMs, row.startMs)
                assertEquals(index.toLong(), row.id)
            }
            val source = SubtitleStore.create(folder.newFolder()) { append -> append(input) }
            val store = prepareCaptionDisplayStore(source, folder.newFolder(), CaptionFormat.WHOLE_SENTENCE, true, 1, english = true)
            assertEquals(memory, store.read(0 until store.size))
            store.close()
            source.close()
        }

    @Test
    fun aLowercaseClosingWordCanFinishAnOpenSentenceAcrossABriefPause() {
        val first = SubtitleSegment(0, 0, 2000, "We need to find")
        val last = SubtitleSegment(1, 3640, 4150, "shelter.")

        fun rows(tail: SubtitleSegment) = captionDisplaySegments(listOf(first, tail), CaptionFormat.SHORT_PHRASES, true, english = true)
        assertEquals("We need to find shelter.", rows(last).single().originalText)
        assertEquals(2, rows(last.copy(originalText = "Stop!")).size)
        assertEquals(2, rows(last.copy(startMs = 5100, endMs = 5400)).size)
        assertEquals(2, captionDisplaySegments(listOf(first, last), CaptionFormat.SHORT_PHRASES, false, english = true).size)
    }

    @Test
    fun partialCuesKeepTheirCaseAndPossessivesStayWithTheirNoun() {
        val cues =
            listOf(
                RawCaptionCue(0, 6000, "We were hoping to", aiPunctuated = true),
                RawCaptionCue(6100, 6350, "find", aiPunctuated = true),
                RawCaptionCue(7990, 9600, "shelter. We did.", aiPunctuated = true),
            )
        val rows = captionDisplaySegments(SubtitleMerger.merge(cues, true), CaptionFormat.SHORT_PHRASES, true, english = true)
        assertEquals("We were hoping to find shelter.", rows.first().originalText)
        val long = timed("We set out early to walk alongside the island's largest colony of sea birds before sunrise.")
        val phrases = englishReadingRows(long, CaptionFormat.SHORT_PHRASES)
        assertTrue(phrases.none { it.originalText.endsWith("'s") })
        assertEquals(long.words, phrases.flatMap { it.words })
    }

    @Test
    fun shortRowsCanRunPastTheTargetToAvoidAnOrphanAndPreferClauseMarks() {
        val sentence = timed("We could see an enormous flock of birds in the trees.")
        val rows = englishReadingRows(sentence, CaptionFormat.SHORT_PHRASES)
        assertEquals(sentence.words, rows.flatMap { it.words })
        assertTrue(rows.none { it.originalText.endsWith(" the") || it.words.size == 1 })
        val pair = timed("When the storm finally passed; we went out to inspect the garden.")
        assertEquals("When the storm finally passed;", englishReadingRows(pair, CaptionFormat.SHORT_PHRASES).first().originalText)
    }
}
