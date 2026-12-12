package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** TV-style live captions as ABC News Live's player drew them on 2026-11-19 (roll-up window, capitals). */
class LiveRollUpCaptionsTest {
    private var revision = 0L

    private fun window(
        text: String,
        rollUp: Boolean = true,
    ) = LiveCaptionSample(text, ++revision, 0, text.isNotBlank(), VIDEO, "en", rollUp)

    private fun RollUpCaptionAssembler.shown(
        text: String,
        nowMs: Long,
    ): String? = transform(window(text), nowMs)?.takeIf { it.present }?.text

    @Test fun otherCaptionsPassThroughUnchanged() {
        val assembler = RollUpCaptionAssembler()
        val sample = window("Hello world", rollUp = false)
        assertSame(sample, assembler.transform(sample, 0))
        assertNull(assembler.transform(null, 0))
    }

    @Test fun rollingWindowsShowLiveWordsImmediatelyAndEmitFinishedSentencesOnce() {
        val assembler = RollUpCaptionAssembler()
        val first = assembler.transform(window("WORLD OVER A DECADE AGO WITH HER"), 0)!!
        assertEquals("World over a decade ago with her", first.text)
        assertEquals(0, first.tentativeStart)
        assertEquals(emptyList<String>(), assembler.drainFinishedSentences())

        val typing = assembler.transform(window("WORLD OVER A DECADE AGO WITH HER INFAMOUS ONE LINERS AND QUICK W"), 400)!!
        assertTrue(typing.text.contains("quick w"))
        assertEquals(emptyList<String>(), assembler.drainFinishedSentences())

        assembler.transform(window("AGO WITH HER INFAMOUS ONE LINERS AND QUICK WIT."), 800)
        assertEquals("Last word may still be typing", emptyList<String>(), assembler.drainFinishedSentences())

        val next = assembler.transform(window("AGO WITH HER INFAMOUS ONE LINERS AND QUICK WIT. SHE"), 1_200)!!
        assertEquals(
            listOf("World over a decade ago with her infamous one liners and quick wit."),
            assembler.drainFinishedSentences(),
        )
        assertEquals("She", next.text)
        assertEquals(0, next.tentativeStart)

        assembler.transform(window("QUICK WIT. SHE SAID I DID IT NICE. >>"), 2_000)
        assertEquals(listOf("She said I did it nice."), assembler.drainFinishedSentences())
    }

    @Test fun aSpeakerMarkEndsTheSentenceBeforeIt() {
        val assembler = RollUpCaptionAssembler()
        assertEquals("How do you rebuild", assembler.shown(">> HOW DO YOU REBUILD", 0))
        assertEquals(emptyList<String>(), assembler.drainFinishedSentences())
        assembler.transform(window(">> HOW DO YOU REBUILD >> I THINK"), 300)
        assertEquals(listOf("How do you rebuild"), assembler.drainFinishedSentences())
    }

    @Test fun aPauseFinishesTheWindowWithoutAFullStop() {
        val assembler = RollUpCaptionAssembler()
        assertEquals("[Music] burden of proof,", assembler.shown("[MUSIC] BURDEN OF PROOF,", 0))
        assertEquals(emptyList<String>(), assembler.drainFinishedSentences())
        assembler.transform(window("[MUSIC] BURDEN OF PROOF,"), ROLL_UP_PAUSE_MS - 1)
        assertEquals(emptyList<String>(), assembler.drainFinishedSentences())
        val paused = assembler.transform(window("[MUSIC] BURDEN OF PROOF,"), ROLL_UP_PAUSE_MS)!!
        assertEquals("[Music] burden of proof,", paused.text)
        assertNull("Finalized after pause", paused.tentativeStart)
        assertEquals(listOf("[Music] burden of proof,"), assembler.drainFinishedSentences())

        assembler.transform(window("BURDEN OF PROOF, DAILY ON ABC NEWS LIVE. WHEREVER"), ROLL_UP_PAUSE_MS + 400)
        assertEquals(listOf("Daily on abc news live."), assembler.drainFinishedSentences())
    }

    @Test fun aLongSentenceIsFinishedBeforeItsFullStop() {
        val assembler = RollUpCaptionAssembler()
        val words = (1..ROLL_UP_MAX_SENTENCE_WORDS + 1).joinToString(" ") { "WORD$it" }
        assembler.transform(window(words), 0)
        val finished = assembler.drainFinishedSentences().single()
        assertTrue(finished.startsWith("Word1 word2"))
        assertFalse("The typing word waits", finished.endsWith("word${ROLL_UP_MAX_SENTENCE_WORDS + 1}"))
    }

    @Test fun aNewVideoOrASeekStartsOver() {
        val assembler = RollUpCaptionAssembler()
        assembler.transform(window("HELLO THERE. NEXT"), 0)
        assertEquals(listOf("Hello there."), assembler.drainFinishedSentences())
        val afterSeek = assembler.transform(window("SOMETHING ELSE"), 100, seek = true)!!
        assertEquals("Something else", afterSeek.text)
        assertEquals(emptyList<String>(), assembler.drainFinishedSentences())
        assembler.transform(window("SOMETHING ELSE. NEXT"), 200)
        assertEquals(listOf("Something else."), assembler.drainFinishedSentences())
        val otherVideo = assembler.transform(window("NOTHING FINISHED").copy(videoId = "zzzzzzzzzzz"), 300)!!
        assertEquals("Nothing finished", otherVideo.text)
        assertEquals(emptyList<String>(), assembler.drainFinishedSentences())
    }

    @Test fun capitalsBecomeSentenceCaseOnlyWhenTheTextIsMostlyCapitals() {
        assertEquals("I think it's fine. Is it?", rollUpSentenceText(">> I THINK IT'S FINE. IS IT?", "en"))
        assertEquals("Mixed Case stays NASA", rollUpSentenceText("Mixed Case stays NASA", "en"))
        assertEquals("Ho visto i ragazzi.", rollUpSentenceText("HO VISTO I RAGAZZI.", "it"))
        assertEquals("日本語のテキスト", rollUpSentenceText("日本語のテキスト", "ja"))
    }

    @Test fun theLiveKeyTakesTheRollingLine() {
        val assembler = RollUpCaptionAssembler()
        val shown = assembler.transform(window("GOOD MORNING. WE"), 0)
        assertEquals("We", liveTranslationKey(shown, VIDEO, "vi")?.text)
        assertEquals("en", liveTranslationKey(shown, VIDEO, "vi")?.language)
        assertEquals(listOf("Good morning."), assembler.drainFinishedSentences())
    }

    private companion object {
        const val VIDEO = "KQhNZQ_Uag8"
    }
}
